"""Two-way calendar sync with a CalDAV server, such as Nextcloud Calendar.

Appointments live only in the calendar server. TUDU fetches them on demand,
caches them in memory for a short while, and writes changes straight back.
Every write sends the ETag it last saw, so a change made elsewhere in the
meantime is never silently overwritten.
"""

from __future__ import annotations

import asyncio
import time
import uuid
from dataclasses import dataclass
from datetime import date, datetime, time as dtime, timedelta, timezone
from urllib.parse import quote, urljoin, urlsplit
from zoneinfo import ZoneInfo, ZoneInfoNotFoundError
from xml.etree import ElementTree as ET

import httpx
import icalendar
import recurring_ical_events

NS = {
    "d": "DAV:",
    "c": "urn:ietf:params:xml:ns:caldav",
    "a": "http://apple.com/ns/ical/",
}

PROPFIND_PRINCIPAL = """<?xml version="1.0" encoding="utf-8"?>
<d:propfind xmlns:d="DAV:"><d:prop><d:current-user-principal/></d:prop></d:propfind>"""

PROPFIND_HOME = """<?xml version="1.0" encoding="utf-8"?>
<d:propfind xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
  <d:prop><c:calendar-home-set/></d:prop>
</d:propfind>"""

PROPFIND_CALENDARS = """<?xml version="1.0" encoding="utf-8"?>
<d:propfind xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav" xmlns:a="http://apple.com/ns/ical/">
  <d:prop>
    <d:resourcetype/>
    <d:displayname/>
    <a:calendar-color/>
    <c:supported-calendar-component-set/>
    <d:current-user-privilege-set/>
  </d:prop>
</d:propfind>"""

REPORT_EVENTS = """<?xml version="1.0" encoding="utf-8"?>
<c:calendar-query xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
  <d:prop><d:getetag/><c:calendar-data/></d:prop>
  <c:filter>
    <c:comp-filter name="VCALENDAR">
      <c:comp-filter name="VEVENT">
        <c:time-range start="{start}" end="{end}"/>
      </c:comp-filter>
    </c:comp-filter>
  </c:filter>
</c:calendar-query>"""

DEFAULT_COLOR = "#0082c9"  # Nextcloud blue


class CalendarError(Exception):
    """Something went wrong talking to the calendar server. The message is shown to the user."""


@dataclass
class Calendar:
    name: str
    url: str
    color: str
    writable: bool = True


def _multistatus(text: str) -> list[ET.Element]:
    try:
        root = ET.fromstring(text)
    except ET.ParseError as e:
        raise CalendarError("The calendar server sent a reply TUDU could not read.") from e
    return root.findall("d:response", NS)


def _href(resp: ET.Element, prop: str) -> str | None:
    el = resp.find(f"d:propstat/d:prop/{prop}/d:href", NS)
    return el.text.strip() if el is not None and el.text else None


def _color(value: str | None) -> str:
    # Nextcloud stores colours as #RRGGBB or #RRGGBBAA.
    if value and value.startswith("#") and len(value) >= 7:
        return value[:7].lower()
    return DEFAULT_COLOR


class CalDAVClient:
    def __init__(
        self,
        url: str,
        username: str,
        password: str,
        only: list[str] | None = None,
        transport: httpx.AsyncBaseTransport | None = None,
    ) -> None:
        self.url = url.rstrip("/") + "/"
        self.only = {n.casefold() for n in (only or [])}
        self._client_args = dict(
            auth=(username, password),
            timeout=20,
            follow_redirects=True,
            transport=transport,
            headers={"User-Agent": "TUDU"},
        )
        self._calendars: list[Calendar] | None = None
        self._calendars_at = 0.0
        self._events: dict[tuple[date, date], tuple[float, list[dict]]] = {}

    # ---------- HTTP ----------

    async def _dav(
        self,
        client: httpx.AsyncClient,
        method: str,
        url: str,
        body: str | None = None,
        depth: str | None = None,
        headers: dict[str, str] | None = None,
    ) -> httpx.Response:
        h = dict(headers or {})
        if depth is not None:
            h["Depth"] = depth
        if body is not None:
            h.setdefault("Content-Type", "application/xml; charset=utf-8")
        try:
            r = await client.request(method, url, content=body.encode() if body is not None else None, headers=h)
        except httpx.HTTPError as e:
            raise CalendarError(f"Could not reach the calendar server ({e.__class__.__name__}).") from e
        if r.status_code == 401:
            raise CalendarError("The calendar server refused the login. Check the user name and app password.")
        return r

    # ---------- Discovery ----------

    async def _home(self, client: httpx.AsyncClient) -> str:
        """Find the calendar home (the folder that holds all calendars)."""
        parts = urlsplit(self.url)
        root = f"{parts.scheme}://{parts.netloc}/"
        # The configured address first, then the places Nextcloud and most servers use.
        candidates = [self.url, urljoin(root, "remote.php/dav/"), urljoin(root, ".well-known/caldav")]
        if "/" + parts.path.strip("/") != "/":
            candidates.insert(1, urljoin(self.url, "remote.php/dav/"))
        for start in dict.fromkeys(candidates):
            r = await self._dav(client, "PROPFIND", start, PROPFIND_PRINCIPAL, "0")
            if r.status_code != 207:
                continue
            for resp in _multistatus(r.text):
                principal = _href(resp, "d:current-user-principal")
                if not principal:
                    continue
                principal_url = urljoin(str(r.url), principal)
                r2 = await self._dav(client, "PROPFIND", principal_url, PROPFIND_HOME, "0")
                for resp2 in _multistatus(r2.text) if r2.status_code == 207 else []:
                    home = _href(resp2, "c:calendar-home-set")
                    if home:
                        return urljoin(str(r2.url), home)
        raise CalendarError(
            "Could not find any calendars at that address. Use your Nextcloud address, "
            "for example https://cloud.example.com"
        )

    async def calendars(self, client: httpx.AsyncClient | None = None) -> list[Calendar]:
        if self._calendars is not None and time.monotonic() - self._calendars_at < 600:
            return self._calendars
        async with self._maybe_client(client) as c:
            home = await self._home(c)
            r = await self._dav(c, "PROPFIND", home, PROPFIND_CALENDARS, "1")
            if r.status_code != 207:
                raise CalendarError(f"The calendar server answered {r.status_code} when listing calendars.")
            found = []
            for resp in _multistatus(r.text):
                href = resp.findtext("d:href", namespaces=NS)
                prop = resp.find("d:propstat/d:prop", NS)
                if not href or prop is None or prop.find("d:resourcetype/c:calendar", NS) is None:
                    continue
                comps = [e.get("name") for e in prop.findall("c:supported-calendar-component-set/c:comp", NS)]
                if comps and "VEVENT" not in comps:
                    continue  # a task list, not a calendar
                name = (prop.findtext("d:displayname", namespaces=NS) or "").strip() or href.rstrip("/").split("/")[-1]
                if self.only and name.casefold() not in self.only:
                    continue
                privs = prop.find("d:current-user-privilege-set", NS)
                writable = privs is None or any(
                    privs.find(f"d:privilege/d:{p}", NS) is not None for p in ("all", "write", "write-content")
                )
                found.append(
                    Calendar(
                        name=name,
                        url=urljoin(str(r.url), href),
                        color=_color(prop.findtext("a:calendar-color", namespaces=NS)),
                        writable=writable,
                    )
                )
        self._calendars, self._calendars_at = found, time.monotonic()
        return found

    def _maybe_client(self, client: httpx.AsyncClient | None):
        if client is not None:
            return _Borrowed(client)
        return httpx.AsyncClient(**self._client_args)

    # ---------- Events ----------

    async def events(self, start: date, end: date) -> list[dict]:
        """Appointments from start up to and including end, with repeats expanded."""
        key = (start, end)
        hit = self._events.get(key)
        if hit and time.monotonic() - hit[0] < 120:
            return hit[1]
        async with httpx.AsyncClient(**self._client_args) as client:
            cals = await self.calendars(client)
            lists = await asyncio.gather(*(self._calendar_events(client, cal, start, end) for cal in cals))
        events = sorted((e for lst in lists for e in lst), key=lambda e: (e["start"][:10], not e["all_day"], e["start"]))
        if len(self._events) > 50:
            self._events.clear()
        self._events[key] = (time.monotonic(), events)
        return events

    async def _calendar_events(self, client: httpx.AsyncClient, cal: Calendar, start: date, end: date) -> list[dict]:
        # Ask a day either side so time zones far from UTC still get everything.
        lo = datetime.combine(start - timedelta(days=1), dtime(), timezone.utc)
        hi = datetime.combine(end + timedelta(days=2), dtime(), timezone.utc)
        fmt = "%Y%m%dT%H%M%SZ"
        body = REPORT_EVENTS.format(start=lo.strftime(fmt), end=hi.strftime(fmt))
        r = await self._dav(client, "REPORT", cal.url, body, "1")
        if r.status_code != 207:
            raise CalendarError(f'The calendar server answered {r.status_code} for "{cal.name}".')
        out: list[dict] = []
        for resp in _multistatus(r.text):
            data = resp.findtext("d:propstat/d:prop/c:calendar-data", namespaces=NS)
            href = resp.findtext("d:href", namespaces=NS)
            if data and href:
                etag = resp.findtext("d:propstat/d:prop/d:getetag", namespaces=NS) or ""
                out.extend(parse_events(data, cal, start, end, urljoin(str(r.url), href), etag))
        return out


    # ---------- Changes ----------

    def _forget_events(self) -> None:
        self._events.clear()

    async def _own(self, client: httpx.AsyncClient, url: str) -> None:
        """Only touch addresses inside the user's own calendars."""
        cals = await self.calendars(client)
        if not any(url.startswith(c.url) for c in cals):
            raise CalendarError("That appointment is not in one of your calendars.")

    async def create(self, calendar_url: str, data: "EventInput") -> None:
        async with httpx.AsyncClient(**self._client_args) as client:
            await self._create(client, calendar_url, data)
        self._forget_events()

    async def _create(self, client: httpx.AsyncClient, calendar_url: str, data: "EventInput") -> str:
        await self._own(client, calendar_url)
        uid = str(uuid.uuid4())
        cal = icalendar.Calendar()
        cal.add("prodid", "-//TUDU//EN")
        cal.add("version", "2.0")
        ev = icalendar.Event()
        ev.add("uid", uid)
        ev.add("dtstamp", datetime.now(timezone.utc))
        ev.add("created", datetime.now(timezone.utc))
        _apply(ev, data, None)
        cal.add_component(ev)
        _add_timezones(cal)
        url = calendar_url.rstrip("/") + "/" + quote(uid) + ".ics"
        r = await self._dav(
            client, "PUT", url, cal.to_ical().decode(),
            headers={"Content-Type": "text/calendar; charset=utf-8", "If-None-Match": "*"},
        )
        _check_write(r)
        return url

    async def _load(self, client: httpx.AsyncClient, href: str) -> tuple[icalendar.Calendar, str]:
        await self._own(client, href)
        r = await self._dav(client, "GET", href)
        if r.status_code == 404:
            raise CalendarError("That appointment no longer exists. It may have been deleted in Nextcloud.")
        if r.status_code != 200:
            raise CalendarError(f"The calendar server answered {r.status_code} when opening the appointment.")
        return icalendar.Calendar.from_ical(r.text), r.headers.get("ETag", "")

    async def _save(self, client: httpx.AsyncClient, href: str, cal: icalendar.Calendar, etag: str) -> None:
        _add_timezones(cal)
        headers = {"Content-Type": "text/calendar; charset=utf-8"}
        if etag:
            headers["If-Match"] = etag
        r = await self._dav(client, "PUT", href, cal.to_ical().decode(), headers=headers)
        _check_write(r)

    async def _calendar_of(self, client: httpx.AsyncClient, url: str) -> Calendar:
        """The calendar an address belongs to (the longest matching one)."""
        cals = await self.calendars(client)
        matches = [c for c in cals if url.startswith(c.url)]
        if not matches:
            raise CalendarError("That appointment is not in one of your calendars.")
        return max(matches, key=lambda c: len(c.url))

    async def update(
        self,
        href: str,
        etag: str,
        data: "EventInput",
        occurrence: str | None = None,
        only_this: bool = False,
        calendar_url: str | None = None,
    ) -> None:
        """Change an appointment. For a repeating one, change the whole series unless only_this is set.

        With calendar_url set to another calendar, the appointment is moved there too.
        """
        async with httpx.AsyncClient(**self._client_args) as client:
            source = await self._calendar_of(client, href)
            target = None
            if calendar_url and calendar_url.rstrip("/") != source.url.rstrip("/"):
                target = await self._calendar_of(client, calendar_url)
                if target.url.rstrip("/") != calendar_url.rstrip("/"):
                    raise CalendarError("That calendar was not found. Reload and try again.")
                if not target.writable:
                    raise CalendarError(f'You are not allowed to add appointments to "{target.name}".')
            cal, current = await self._load(client, href)
            if etag and current and etag != current:
                raise CalendarError("This appointment was changed somewhere else. Reload and try again.")
            master = _master(cal)
            if master is None:
                raise CalendarError("TUDU could not read that appointment.")
            if target is not None and occurrence and only_this:
                # Moving one repeat: it becomes its own appointment in the other calendar,
                # and is skipped in the series it came from.
                new_href = await self._create(client, target.url, data)
                try:
                    _skip(cal, master, occurrence)
                    await self._save(client, href, cal, etag or current)
                except CalendarError:
                    # Don't leave the appointment in both calendars.
                    await self._dav(client, "DELETE", new_href)
                    raise
                self._forget_events()
                return
            if occurrence and only_this:
                changed = _override(cal, master, occurrence)
                _apply(changed, data, None)
            elif occurrence:
                # Moving one repeat moves the whole series by the same amount.
                shift = _parse_dt(data.start, data.all_day, data.timezone) - _parse_dt(occurrence, data.all_day, data.timezone, master)
                _apply(master, data, shift)
            else:
                _apply(master, data, None)
            _touch(master)
            if target is None:
                await self._save(client, href, cal, etag or current)
            else:
                await self._move(client, href, etag or current, cal, target)
        self._forget_events()

    async def _move(
        self, client: httpx.AsyncClient, href: str, etag: str, cal: icalendar.Calendar, target: Calendar
    ) -> None:
        """Put a whole appointment (with all its repeats and exceptions) in another calendar, then remove the old one."""
        _add_timezones(cal)
        body = cal.to_ical().decode()
        name = href.rstrip("/").split("/")[-1] or (quote(str(uuid.uuid4())) + ".ics")
        new_href = target.url.rstrip("/") + "/" + name
        headers = {"Content-Type": "text/calendar; charset=utf-8", "If-None-Match": "*"}
        r = await self._dav(client, "PUT", new_href, body, headers=headers)
        if r.status_code == 412:  # a file with that name is already there
            new_href = target.url.rstrip("/") + "/" + quote(str(uuid.uuid4())) + ".ics"
            r = await self._dav(client, "PUT", new_href, body, headers=headers)
        _check_write(r)
        r = await self._dav(client, "DELETE", href, headers={"If-Match": etag} if etag else {})
        if r.status_code not in (200, 204, 404):
            # Could not remove the original (changed elsewhere, or read-only): undo the copy.
            await self._dav(client, "DELETE", new_href)
            if r.status_code == 403:
                raise CalendarError("TUDU can't remove the appointment from its calendar (it may be shared read-only), so it was not moved.")
            _check_write(r)

    async def delete(self, href: str, etag: str, occurrence: str | None = None, only_this: bool = False) -> None:
        async with httpx.AsyncClient(**self._client_args) as client:
            if occurrence and only_this:
                cal, current = await self._load(client, href)
                master = _master(cal)
                if master is None:
                    raise CalendarError("TUDU could not read that appointment.")
                _skip(cal, master, occurrence)
                await self._save(client, href, cal, etag or current)
            else:
                await self._own(client, href)
                headers = {"If-Match": etag} if etag else {}
                r = await self._dav(client, "DELETE", href, headers=headers)
                if r.status_code not in (200, 204, 404):
                    _check_write(r)
        self._forget_events()


@dataclass
class EventInput:
    title: str
    start: str  # "YYYY-MM-DD" for all-day, otherwise an ISO date-time
    end: str  # exclusive for all-day appointments
    all_day: bool = False
    location: str = ""
    description: str = ""
    timezone: str | None = None  # the browser's time zone, e.g. "Europe/Copenhagen"


def _zone(name: str | None):
    if not name:
        return None
    try:
        return ZoneInfo(name)
    except (ZoneInfoNotFoundError, ValueError):
        return None


def _parse_dt(value: str, all_day: bool | None, tz: str | None, like: icalendar.Event | None = None):
    """Read a date or date-time sent by the app (or an occurrence id) into a Python value."""
    if all_day is None and like is not None:
        all_day = not isinstance(like["DTSTART"].dt, datetime)
    if all_day:
        return date.fromisoformat(value[:10])
    dt = datetime.fromisoformat(value)
    zone = _zone(tz)
    if dt.tzinfo is None:
        return dt.replace(tzinfo=zone or timezone.utc)
    # A bare offset like +01:00 is not a time zone calendar apps understand,
    # so store the time in the person's named zone, or else in UTC.
    return dt.astimezone(zone or timezone.utc)


def _in_zone_of(value: datetime, original) -> datetime:
    """Keep the appointment's own time zone (as Nextcloud set it) when changing its time."""
    tz = getattr(original, "tzinfo", None)
    if isinstance(original, datetime) and tz is not None:
        return value.astimezone(tz)
    return value


def _apply(ev: icalendar.Event, data: EventInput, shift: timedelta | None) -> None:
    for key, value in (("summary", data.title.strip() or "(no title)"), ("location", data.location.strip()), ("description", data.description.strip())):
        ev.pop(key.upper(), None)
        if value:
            ev.add(key, value)
    new_start = _parse_dt(data.start, data.all_day, data.timezone)
    new_end = _parse_dt(data.end, data.all_day, data.timezone)
    if new_end <= new_start and not data.all_day:
        raise CalendarError("The appointment must end after it starts.")
    if data.all_day and new_end <= new_start:
        new_end = new_start + timedelta(days=1)
    old_start = ev["DTSTART"].dt if "DTSTART" in ev else None
    if shift is not None and old_start is not None:
        # A repeating series: keep its first date, move it by the same amount, take the new length.
        if data.all_day:
            new_start = (old_start if not isinstance(old_start, datetime) else old_start.date()) + timedelta(days=shift.days)
        else:
            base = old_start if isinstance(old_start, datetime) else datetime.combine(old_start, dtime(), new_start.tzinfo)
            new_start = base + shift
        new_end = new_start + (_parse_dt(data.end, data.all_day, data.timezone) - _parse_dt(data.start, data.all_day, data.timezone))
    if not data.all_day:
        if old_start is not None:
            new_start, new_end = _in_zone_of(new_start, old_start), _in_zone_of(new_end, old_start)
    for key in ("DTSTART", "DTEND", "DURATION"):
        ev.pop(key, None)
    ev.add("dtstart", new_start)
    ev.add("dtend", new_end)


def _touch(ev: icalendar.Event) -> None:
    now = datetime.now(timezone.utc)
    for key in ("DTSTAMP", "LAST-MODIFIED"):
        ev.pop(key, None)
    ev.add("dtstamp", now)
    ev.add("last-modified", now)
    seq = int(ev.get("SEQUENCE", 0))
    ev.pop("SEQUENCE", None)
    ev.add("sequence", seq + 1)


def _master(cal: icalendar.Calendar) -> icalendar.Event | None:
    events = cal.walk("VEVENT")
    for ev in events:
        if ev.get("RECURRENCE-ID") is None:
            return ev
    return events[0] if events else None


def _skip(cal: icalendar.Calendar, master: icalendar.Event, occurrence: str) -> None:
    """Leave one repeat out of a series."""
    when = _in_zone_of(_parse_dt(occurrence, None, None, master), master["DTSTART"].dt)
    for comp in list(cal.subcomponents):
        rid = comp.get("RECURRENCE-ID")
        if comp.name == "VEVENT" and rid is not None and _same(rid.dt, when):
            cal.subcomponents.remove(comp)
    master.add("exdate", when)
    _touch(master)


def _same(a, b) -> bool:
    if isinstance(a, datetime) and isinstance(b, datetime):
        if (a.tzinfo is None) != (b.tzinfo is None):
            return a.replace(tzinfo=None) == b.replace(tzinfo=None)
    return a == b


def _override(cal: icalendar.Calendar, master: icalendar.Event, occurrence: str) -> icalendar.Event:
    """The copy of one repeat that holds its own changes, made if it does not exist yet."""
    when = _parse_dt(occurrence, None, None, master)
    for comp in cal.walk("VEVENT"):
        rid = comp.get("RECURRENCE-ID")
        if rid is not None and _same(rid.dt, when):
            _touch(comp)
            return comp
    ev = icalendar.Event()
    for key, value in master.property_items(recursive=False):
        if key in ("BEGIN", "END", "RRULE", "RDATE", "EXDATE", "DTSTART", "DTEND", "DURATION", "SEQUENCE"):
            continue
        ev.add(key, value, encode=False)
    if isinstance(master["DTSTART"].dt, datetime) and isinstance(when, datetime):
        when = when.astimezone(master["DTSTART"].dt.tzinfo) if master["DTSTART"].dt.tzinfo else when
    ev.add("recurrence-id", when)
    ev.add("sequence", int(master.get("SEQUENCE", 0)))
    cal.add_component(ev)
    _touch(ev)
    return ev


def _add_timezones(cal: icalendar.Calendar) -> None:
    try:
        cal.add_missing_timezones()
    except Exception:
        pass  # servers accept appointments without VTIMEZONE; it only helps other apps


def _check_write(r: httpx.Response) -> None:
    if r.status_code == 412:
        raise CalendarError("This appointment was changed somewhere else. Reload and try again.")
    if r.status_code == 403:
        raise CalendarError("You are not allowed to change this calendar (it may be shared read-only).")
    if r.status_code not in (200, 201, 204):
        raise CalendarError(f"The calendar server answered {r.status_code} when saving.")


class _Borrowed:
    """Lets a caller's open client be used in an `async with` without closing it."""

    def __init__(self, client: httpx.AsyncClient) -> None:
        self.client = client

    async def __aenter__(self) -> httpx.AsyncClient:
        return self.client

    async def __aexit__(self, *exc) -> None:
        return None


def _iso(v: date | datetime) -> str:
    return v.isoformat()


def parse_events(
    ics: str, cal: Calendar, start: date, end: date, href: str = "", etag: str = ""
) -> list[dict]:
    """Turn one iCalendar file into appointments between start and end (inclusive), repeats expanded."""
    try:
        parsed = icalendar.Calendar.from_ical(ics)
        occurrences = recurring_ical_events.of(parsed).between(start - timedelta(days=1), end + timedelta(days=2))
    except Exception:
        return []  # one broken appointment should not hide the rest
    repeats = any(c.get("RRULE") or c.get("RDATE") or c.get("RECURRENCE-ID") for c in parsed.walk("VEVENT"))
    out = []
    for ev in occurrences:
        if str(ev.get("STATUS", "")).upper() == "CANCELLED":
            continue
        dtstart = ev.get("DTSTART")
        if dtstart is None:
            continue
        s = dtstart.dt
        all_day = not isinstance(s, datetime)
        dtend = ev.get("DTEND")
        if dtend is not None:
            e = dtend.dt
        elif ev.get("DURATION") is not None:
            e = s + ev.get("DURATION").dt
        else:
            e = s + timedelta(days=1) if all_day else s
        # Keep only what touches the asked-for days. Timed events are checked by
        # their own calendar date; the browser shows them in its local time.
        first = s if all_day else s.date()
        last = (e - timedelta(days=1)) if all_day and e > s else (e if all_day else e.date())
        if last < start or first > end:
            continue
        uid = str(ev.get("UID", ""))
        rid = ev.get("RECURRENCE-ID")
        out.append(
            {
                "id": f"{href}#{_iso(s)}",
                "href": href,
                "etag": etag,
                "uid": uid,
                "recurring": repeats,
                # Which repeat this is; needed to change or remove just this one.
                "occurrence": _iso(rid.dt) if repeats and rid is not None else None,
                "calendar": cal.name,
                "calendar_url": cal.url,
                "writable": cal.writable,
                "color": cal.color,
                "title": str(ev.get("SUMMARY", "")).strip() or "(no title)",
                "start": _iso(s),
                "end": _iso(e),
                "all_day": all_day,
                "location": str(ev.get("LOCATION", "")).strip(),
                "description": str(ev.get("DESCRIPTION", "")).strip(),
            }
        )
    return out
