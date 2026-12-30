"""TUDU's Calendar, on top of a CalDAV server: TUDU's own (dav.py) or another, such as Nextcloud.

Appointments live only in the calendar server. TUDU fetches them on demand,
caches them in memory for a short while, and writes changes straight back.
Every write sends the ETag it last saw, so a change made elsewhere in the
meantime is never silently overwritten.
"""

from __future__ import annotations

import asyncio
import re
import time
import uuid
from collections.abc import Callable
from dataclasses import dataclass, replace
from datetime import date, datetime, time as dtime, timedelta, timezone
from urllib.parse import quote, unquote, urljoin, urlsplit
from zoneinfo import ZoneInfo, ZoneInfoNotFoundError
from xml.etree import ElementTree as ET

import httpx
import icalendar
import recurring_ical_events

from .event_props import PropError, apply_extra, end_series_before, move_rule, move_until, read_extra
from .i18n import tr

NS = {
    "d": "DAV:",
    "c": "urn:ietf:params:xml:ns:caldav",
    "a": "http://apple.com/ns/ical/",
    "cs": "http://calendarserver.org/ns/",
}

PROPFIND_PRINCIPAL = """<?xml version="1.0" encoding="utf-8"?>
<d:propfind xmlns:d="DAV:"><d:prop><d:current-user-principal/></d:prop></d:propfind>"""

PROPFIND_HOME = """<?xml version="1.0" encoding="utf-8"?>
<d:propfind xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
  <d:prop><c:calendar-home-set/><c:calendar-user-address-set/><d:displayname/></d:prop>
</d:propfind>"""

PROPFIND_CALENDARS = """<?xml version="1.0" encoding="utf-8"?>
<d:propfind xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav" xmlns:a="http://apple.com/ns/ical/" xmlns:cs="http://calendarserver.org/ns/">
  <d:prop>
    <d:resourcetype/>
    <cs:source/>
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


# Some appointments of a calendar, by address.
REPORT_SOME = """<?xml version="1.0" encoding="utf-8"?>
<c:calendar-multiget xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
  <d:prop><d:getetag/><c:calendar-data/></d:prop>
  {hrefs}
</c:calendar-multiget>"""

REPORT_ALL = """<?xml version="1.0" encoding="utf-8"?>
<c:calendar-query xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
  <d:prop><d:getetag/><c:calendar-data/></d:prop>
  <c:filter><c:comp-filter name="VCALENDAR"><c:comp-filter name="VEVENT"/></c:comp-filter></c:filter>
</c:calendar-query>"""

MKCALENDAR = """<?xml version="1.0" encoding="utf-8"?>
<c:mkcalendar xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav" xmlns:a="http://apple.com/ns/ical/">
 <d:set><d:prop>
  <d:displayname>{name}</d:displayname>
  <a:calendar-color>{color}</a:calendar-color>
  <c:supported-calendar-component-set><c:comp name="VEVENT"/></c:supported-calendar-component-set>
 </d:prop></d:set>
</c:mkcalendar>"""

PROPPATCH = """<?xml version="1.0" encoding="utf-8"?>
<d:propertyupdate xmlns:d="DAV:" xmlns:a="http://apple.com/ns/ical/">
 <d:set><d:prop>{props}</d:prop></d:set>
</d:propertyupdate>"""


def _xml(text: str) -> str:
    return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")


class CalendarError(Exception):
    """Something went wrong talking to the calendar server. The message is shown to the user."""


@dataclass
class Calendar:
    name: str
    url: str
    color: str
    writable: bool = True
    # "own": one of the person's calendars. "subscribed": a calendar address (ICS)
    # they subscribed to, in Nextcloud or in TUDU. "shared": another TUDU user's calendar.
    source: str = "own"
    # Who shared it, for "shared" calendars.
    owner: str = ""
    # Where a subscribed calendar is read from.
    feed_url: str = ""

    def info(self) -> dict:
        return {k: v for k, v in self.__dict__.items() if k != "feed_url"}


EMAIL = re.compile(r"^[^@\s<>,;:\"]+@[^@\s<>,;:\"]+\.[^@\s<>,;:\"]+$")


def clean_emails(values: list[str]) -> list[str]:
    """Valid, lower-case addresses, each once, in the order given."""
    out: list[str] = []
    for v in values:
        v = v.strip().lower()
        if v.startswith("mailto:"):
            v = v[7:]
        if not EMAIL.match(v):
            raise CalendarError(tr('"{n}" is not an email address.', n=v))
        if v not in out:
            out.append(v)
    return out


def _multistatus(text: str) -> list[ET.Element]:
    try:
        root = ET.fromstring(text)
    except ET.ParseError as e:
        raise CalendarError(tr("The calendar server sent a reply TUDU could not read.")) from e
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
        timeout: float = 20,
        stamp: Callable[[], object] | None = None,
    ) -> None:
        """stamp: for TUDU's own calendars, something that changes whenever they do."""
        self._stamp, self._seen = stamp, None
        self.url = url.rstrip("/") + "/"
        self.only = {n.casefold() for n in (only or [])}
        self._client_args = dict(
            auth=(username, password),
            timeout=timeout,
            follow_redirects=True,
            transport=transport,
            headers={"User-Agent": "TUDU"},
        )
        self._calendars: list[Calendar] | None = None
        self._calendars_at = 0.0
        # The person's own email addresses and name, as the server knows them (for invitations).
        self.addresses: list[str] = []
        self.display_name = ""
        self._login = username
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
            raise CalendarError(tr("Could not reach the calendar server ({error}).", error=e.__class__.__name__)) from e
        if r.status_code == 401:
            raise CalendarError(tr("The calendar server refused the login. Check the user name and app password."))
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
                        self._who(resp2)
                        return urljoin(str(r2.url), home)
        raise CalendarError(
            tr("Could not find any calendars at that address. Use your Nextcloud address, "
            "for example https://cloud.example.com")
        )

    def _who(self, resp: ET.Element) -> None:
        """Remember the person's email addresses (from the principal) for invitations."""
        found = []
        for el in resp.findall("d:propstat/d:prop/c:calendar-user-address-set/d:href", NS):
            v = (el.text or "").strip()
            if v.lower().startswith("mailto:") and EMAIL.match(v[7:]):
                found.append(v[7:].lower())
        if not found and EMAIL.match(self._login.strip()):
            found.append(self._login.strip().lower())
        self.addresses = list(dict.fromkeys(found))
        self.display_name = (resp.findtext("d:propstat/d:prop/d:displayname", namespaces=NS) or "").strip()

    @property
    def email(self) -> str:
        return self.addresses[0] if self.addresses else ""

    @property
    def local(self) -> bool:
        """These are TUDU's own calendars."""
        return self._stamp is not None

    def _drop_stale(self) -> None:
        """What was kept in memory is out of date once another app changed TUDU's own calendars."""
        if self._stamp is not None and (now := self._stamp()) != self._seen:
            self._forget_calendars()
            self._seen = now

    async def calendars(self, client: httpx.AsyncClient | None = None) -> list[Calendar]:
        self._drop_stale()
        if self._calendars is not None and time.monotonic() - self._calendars_at < 600:
            return self._calendars
        async with self._maybe_client(client) as c:
            home = await self._home(c)
            r = await self._dav(c, "PROPFIND", home, PROPFIND_CALENDARS, "1")
            if r.status_code != 207:
                raise CalendarError(tr("The calendar server answered {status_code} when listing calendars.", status_code=r.status_code))
            found = []
            for resp in _multistatus(r.text):
                href = resp.findtext("d:href", namespaces=NS)
                prop = resp.find("d:propstat/d:prop", NS)
                if not href or prop is None:
                    continue
                if prop.find("d:resourcetype/cs:subscribed", NS) is not None:
                    # A calendar subscription made in Nextcloud: the server only keeps the
                    # address, and calendar apps read it from there themselves.
                    source = _href(resp, "cs:source")
                    name = (prop.findtext("d:displayname", namespaces=NS) or "").strip() or tr("Subscription")
                    if source and not (self.only and name.casefold() not in self.only):
                        found.append(Calendar(
                            name=name, url=urljoin(str(r.url), href),
                            color=_color(prop.findtext("a:calendar-color", namespaces=NS)),
                            writable=False, source="subscribed", feed_url=feed_address(source),
                        ))
                    continue
                if prop.find("d:resourcetype/c:calendar", NS) is None:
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
        self._drop_stale()
        key = (start, end)
        hit = self._events.get(key)
        if hit and time.monotonic() - hit[0] < 120:
            return hit[1]
        async with httpx.AsyncClient(**self._client_args) as client:
            cals = await self.calendars(client)
            lists = await asyncio.gather(*(self._calendar_events(client, cal, start, end) for cal in cals))
        events = sort_events(e for lst in lists for e in lst)
        if len(self._events) > 50:
            self._events.clear()
        self._events[key] = (time.monotonic(), events)
        return events

    async def calendar_events(self, calendar_url: str, start: date, end: date) -> tuple[Calendar, list[dict]]:
        """The appointments of one calendar, for sharing it with someone else."""
        async with httpx.AsyncClient(**self._client_args) as client:
            cals = await self.calendars(client)
            cal = next((c for c in cals if c.url == calendar_url), None)
            if cal is None:
                raise CalendarError(tr("A shared calendar is gone. Its owner may have removed it."))
            return cal, await self._calendar_events(client, cal, start, end)

    async def events_at(self, calendar_url: str, hrefs: list[str], start: date, end: date) -> list[dict]:
        """Only these appointments of a calendar, for sharing them one by one. Deleted ones are left out."""
        async with httpx.AsyncClient(**self._client_args) as client:
            cal = next((c for c in await self.calendars(client) if c.url == calendar_url and not c.feed_url), None)
            if cal is None:
                return []
            wanted = {unquote(urlsplit(h).path) for h in hrefs if h.startswith(cal.url)}
            if not wanted:
                return []
            body = REPORT_SOME.format(hrefs="".join(f"<d:href>{_xml(quote(p))}</d:href>" for p in sorted(wanted)))
            r = await self._dav(client, "REPORT", cal.url, body, "1")
            if r.status_code != 207:
                raise CalendarError(tr('The calendar server answered {status_code} for "{name}".', status_code=r.status_code, name=cal.name))
            # Never pass on anything that wasn't asked for.
            return [e for e in self._read_events(r, cal, start, end) if unquote(urlsplit(e["href"]).path) in wanted]

    async def _calendar_events(self, client: httpx.AsyncClient, cal: Calendar, start: date, end: date) -> list[dict]:
        if cal.feed_url:
            try:
                return await feed_events(cal, start, end)
            except CalendarError:
                return []  # one unreachable subscription should not hide everything else
        # Ask a day either side so time zones far from UTC still get everything.
        lo = datetime.combine(start - timedelta(days=1), dtime(), timezone.utc)
        hi = datetime.combine(end + timedelta(days=2), dtime(), timezone.utc)
        fmt = "%Y%m%dT%H%M%SZ"
        body = REPORT_EVENTS.format(start=lo.strftime(fmt), end=hi.strftime(fmt))
        r = await self._dav(client, "REPORT", cal.url, body, "1")
        if r.status_code != 207:
            raise CalendarError(tr('The calendar server answered {status_code} for "{name}".', status_code=r.status_code, name=cal.name))
        return self._read_events(r, cal, start, end)

    @staticmethod
    def _read_events(r: httpx.Response, cal: Calendar, start: date, end: date) -> list[dict]:
        out: list[dict] = []
        for resp in _multistatus(r.text):
            data = resp.findtext("d:propstat/d:prop/c:calendar-data", namespaces=NS)
            href = resp.findtext("d:href", namespaces=NS)
            if data and href:
                etag = resp.findtext("d:propstat/d:prop/d:getetag", namespaces=NS) or ""
                out.extend(parse_events(data, cal, start, end, urljoin(str(r.url), href), etag))
        return out


    # ---------- Managing calendars ----------

    def _forget_calendars(self) -> None:
        self._calendars = None
        self._events.clear()

    async def make_calendar(self, name: str, color: str) -> Calendar:
        name = name.strip()[:100]
        if not name:
            raise CalendarError(tr("Give the calendar a name."))
        if not re.fullmatch(r"#[0-9a-fA-F]{6}", color):
            raise CalendarError(tr("Pick a colour."))
        async with httpx.AsyncClient(**self._client_args) as client:
            home = await self._home(client)
            slug = re.sub(r"[^a-z0-9]+", "-", name.lower()).strip("-")[:40] or "calendar"
            url = home.rstrip("/") + f"/{slug}-{uuid.uuid4().hex[:6]}/"
            r = await self._dav(client, "MKCALENDAR", url, MKCALENDAR.format(name=_xml(name), color=color))
            if r.status_code not in (200, 201):
                raise CalendarError(tr("The calendar server answered {status_code} when making the calendar.", status_code=r.status_code))
        self._forget_calendars()
        return Calendar(name=name, url=url, color=color.lower())

    async def change_calendar(self, url: str, name: str | None, color: str | None) -> None:
        props = ""
        if name is not None:
            if not name.strip():
                raise CalendarError(tr("Give the calendar a name."))
            props += f"<d:displayname>{_xml(name.strip()[:100])}</d:displayname>"
        if color is not None:
            if not re.fullmatch(r"#[0-9a-fA-F]{6}", color):
                raise CalendarError(tr("Pick a colour."))
            props += f"<a:calendar-color>{color}</a:calendar-color>"
        if not props:
            return
        async with httpx.AsyncClient(**self._client_args) as client:
            await self._own_calendar(client, url)
            r = await self._dav(client, "PROPPATCH", url, PROPPATCH.format(props=props))
            if r.status_code not in (200, 207):
                raise CalendarError(tr("The calendar server answered {status_code} when changing the calendar.", status_code=r.status_code))
        self._forget_calendars()

    async def delete_calendar(self, url: str) -> None:
        async with httpx.AsyncClient(**self._client_args) as client:
            await self._own_calendar(client, url)
            r = await self._dav(client, "DELETE", url)
            if r.status_code not in (200, 204, 404):
                raise CalendarError(tr("The calendar server answered {status_code} when deleting the calendar.", status_code=r.status_code))
        self._forget_calendars()

    async def _own_calendar(self, client: httpx.AsyncClient, url: str) -> Calendar:
        cals = await self.calendars(client)
        cal = next((c for c in cals if c.url.rstrip("/") == url.rstrip("/") and c.source == "own"), None)
        if cal is None:
            raise CalendarError(tr("That calendar was not found. Reload and try again."))
        if not cal.writable:
            raise CalendarError(tr('"{name}" is read only.', name=cal.name))
        return cal

    # ---------- Import and export ----------

    async def files(self, url: str) -> list[tuple[str, str]]:
        """Every appointment of a calendar as it is stored: (address, iCalendar text)."""
        async with httpx.AsyncClient(**self._client_args) as client:
            r = await self._dav(client, "REPORT", url, REPORT_ALL, "1")
            if r.status_code != 207:
                raise CalendarError(tr("The calendar server answered {status_code} when reading the calendar.", status_code=r.status_code))
            out = []
            for resp in _multistatus(r.text):
                data = resp.findtext("d:propstat/d:prop/c:calendar-data", namespaces=NS)
                href = resp.findtext("d:href", namespaces=NS)
                if data and href:
                    out.append((urljoin(str(r.url), href), data))
            return out

    async def export(self, url: str) -> tuple[str, str]:
        """One calendar as a single .ics file: (calendar name, file contents)."""
        cal = next((c for c in await self.calendars() if c.url.rstrip("/") == url.rstrip("/") and not c.feed_url), None)
        if cal is None:
            raise CalendarError(tr("That calendar was not found."))
        out = icalendar.Calendar()
        out.add("prodid", "-//TUDU//EN")
        out.add("version", "2.0")
        out.add("x-wr-calname", cal.name)
        zones: set[str] = set()
        for _, data in await self.files(cal.url):
            try:
                parsed = icalendar.Calendar.from_ical(data)
            except Exception:
                continue
            for comp in parsed.subcomponents:
                if comp.name == "VTIMEZONE":
                    tzid = str(comp.get("TZID", ""))
                    if tzid in zones:
                        continue
                    zones.add(tzid)
                if comp.name in ("VEVENT", "VTIMEZONE"):
                    out.add_component(comp)
        return cal.name, out.to_ical().decode()

    async def import_ics(self, url: str, ics: str) -> dict:
        """Add the appointments in an .ics file (e.g. an invitation or another app's export) to a calendar.

        Each appointment keeps its UID, so importing the same file twice doesn't make copies.
        """
        try:
            parsed = icalendar.Calendar.from_ical(ics)
        except Exception as e:
            raise CalendarError(tr("That file is not a calendar file (.ics).")) from e
        groups: dict[str, list] = {}
        zones = [c for c in parsed.subcomponents if c.name == "VTIMEZONE"]
        for comp in parsed.subcomponents:
            if comp.name != "VEVENT":
                continue
            uid = str(comp.get("UID", "")).strip()
            if not uid:
                uid = str(uuid.uuid4())
                comp.add("uid", uid)
            groups.setdefault(uid, []).append(comp)
        if not groups:
            raise CalendarError(tr("There are no appointments in that file."))
        if len(groups) > 5000:
            raise CalendarError(tr("That file has too many appointments (over 5000)."))
        added = skipped = 0
        async with httpx.AsyncClient(**self._client_args) as client:
            cal = await self._own_calendar(client, url)
            for uid, comps in groups.items():
                one = icalendar.Calendar()
                one.add("prodid", "-//TUDU//EN")
                one.add("version", "2.0")
                for z in zones:
                    one.add_component(z)
                for comp in comps:
                    # An invitation's METHOD and our own address are fine to keep; drop nothing else.
                    one.add_component(comp)
                safe = re.sub(r"[^A-Za-z0-9._-]", "_", uid)[:120] or uuid.uuid4().hex
                href = cal.url.rstrip("/") + "/" + safe + ".ics"
                r = await self._dav(
                    client, "PUT", href, one.to_ical().decode(),
                    headers={"Content-Type": "text/calendar; charset=utf-8", "If-None-Match": "*"},
                )
                if r.status_code in (200, 201, 204):
                    added += 1
                elif r.status_code in (409, 412, 403):
                    skipped += 1  # already there (same UID)
                else:
                    raise CalendarError(tr("The calendar server answered {status_code} after {added} appointments.", status_code=r.status_code, added=added))
        self._forget_events()
        return {"added": added, "skipped": skipped}

    async def snapshot(self, href: str) -> tuple[str, str]:
        """The appointment file as it is now (for the bin), and its calendar's address."""
        async with httpx.AsyncClient(**self._client_args) as client:
            cal = await self._calendar_of(client, href)
            r = await self._dav(client, "GET", href)
            if r.status_code != 200:
                return "", cal.url
            return r.text, cal.url

    async def restore(self, href: str, ics: str) -> None:
        """Put an appointment back from the bin (replacing what is there now, if anything)."""
        async with httpx.AsyncClient(**self._client_args) as client:
            await self._calendar_of(client, href)
            r = await self._dav(client, "PUT", href, ics, headers={"Content-Type": "text/calendar; charset=utf-8"})
            _check_write(r)
        self._forget_events()

    # ---------- Changes ----------

    def _forget_events(self) -> None:
        self._events.clear()

    async def _own(self, client: httpx.AsyncClient, url: str) -> None:
        """Only touch addresses inside the user's own calendars."""
        cals = await self.calendars(client)
        if not any(url.startswith(c.url) for c in cals if not c.feed_url):
            raise CalendarError(tr("That appointment is not in one of your calendars."))

    async def create(self, calendar_url: str, data: "EventInput") -> str:
        """Add an appointment. Returns its address."""
        async with httpx.AsyncClient(**self._client_args) as client:
            href = await self._create(client, calendar_url, data)
        self._forget_events()
        return href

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
        self._invite(ev, data.attendees, data.optional_guests)
        cal.add_component(ev)
        _add_timezones(cal)
        url = calendar_url.rstrip("/") + "/" + quote(uid) + ".ics"
        r = await self._dav(
            client, "PUT", url, cal.to_ical().decode(),
            headers={"Content-Type": "text/calendar; charset=utf-8", "If-None-Match": "*"},
        )
        _check_write(r)
        return url

    def _invite(self, ev: icalendar.Event, attendees: list[str] | None, optional_guests: list[str] | None = None) -> None:
        """Set who is invited. The calendar server emails the invitations (for TUDU's own: invite_mail.py).

        None leaves the guest list as it is. People already invited keep their answer.
        """
        if attendees is None:
            return
        wanted = [a for a in clean_emails(attendees) if a not in self.addresses]
        optional = set(clean_emails(optional_guests)) if optional_guests is not None else None
        organizer = _address(ev.get("ORGANIZER"))
        if organizer and organizer not in self.addresses:
            # Someone else's invitation: its guest list is theirs to change.
            before = {_address(x) for x in _as_list(ev.get("ATTENDEE"))} - {organizer, ""} - set(self.addresses)
            if set(wanted) != before:
                raise CalendarError(tr("Only the person who sent the invitation can change who is invited."))
            return
        old = {_address(a): a for a in _as_list(ev.get("ATTENDEE"))}
        ev.pop("ATTENDEE", None)
        if not wanted:
            ev.pop("ORGANIZER", None)
            return
        if not self.addresses:
            where = tr("Settings, Calendar") if self.local else tr("Nextcloud, under Personal settings, Personal info")
            raise CalendarError(tr("TUDU doesn't know your email address, so it can't send invitations. Add it in {where}.", where=where))
        if not organizer:
            org = icalendar.vCalAddress("mailto:" + self.email)
            if self.display_name:
                org.params["CN"] = icalendar.vText(self.display_name)
            ev.add("organizer", org, encode=False)
        for a in wanted:
            if a in old:
                guest = old[a]
            else:
                guest = icalendar.vCalAddress("mailto:" + a)
                guest.params["CUTYPE"] = "INDIVIDUAL"
                guest.params["PARTSTAT"] = "NEEDS-ACTION"
                guest.params["RSVP"] = "TRUE"
            if optional is not None or a not in old:
                guest.params["ROLE"] = "OPT-PARTICIPANT" if a in (optional or set()) else "REQ-PARTICIPANT"
            ev.add("attendee", guest, encode=False)

    async def _load(self, client: httpx.AsyncClient, href: str) -> tuple[icalendar.Calendar, str]:
        await self._own(client, href)
        r = await self._dav(client, "GET", href)
        if r.status_code == 404:
            raise CalendarError(tr("That appointment no longer exists. It may have been deleted in another app."))
        if r.status_code != 200:
            raise CalendarError(tr("The calendar server answered {status_code} when opening the appointment.", status_code=r.status_code))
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
        matches = [c for c in cals if url.startswith(c.url) and not c.feed_url]
        if not matches:
            raise CalendarError(tr("That appointment is not in one of your calendars."))
        return max(matches, key=lambda c: len(c.url))

    async def update(
        self,
        href: str,
        etag: str,
        data: "EventInput",
        occurrence: str | None = None,
        only_this: bool = False,
        calendar_url: str | None = None,
        following: bool = False,
    ) -> tuple[str, bool] | None:
        """Change an appointment. For a repeating one, change the whole series unless only_this
        (just that repeat) or following (that repeat and every one after it) is set.

        With calendar_url set to another calendar, the appointment is moved there too.

        Returns the new address and whether the old one is still there as well, or None when
        everything stayed at the same address.
        """
        if only_this:
            # One repeat can't have a repeat rule of its own.
            data = replace(data, rrule=None)
        async with httpx.AsyncClient(**self._client_args) as client:
            source = await self._calendar_of(client, href)
            target = None
            if calendar_url and calendar_url.rstrip("/") != source.url.rstrip("/"):
                target = await self._calendar_of(client, calendar_url)
                if target.url.rstrip("/") != calendar_url.rstrip("/"):
                    raise CalendarError(tr("That calendar was not found. Reload and try again."))
                if not target.writable:
                    raise CalendarError(tr('You are not allowed to add appointments to "{name}".', name=target.name))
            cal, current = await self._load(client, href)
            if etag and current and etag != current:
                raise CalendarError(tr("This appointment was changed somewhere else. Reload and try again."))
            master = _master(cal)
            if master is None:
                raise CalendarError(tr("TUDU could not read that appointment."))
            if occurrence and following and not only_this and not _is_first(master, occurrence):
                new_href = await self._split(client, href, etag or current, cal, master, occurrence, data, target or source)
                self._forget_events()
                return new_href, True
            if target is not None and occurrence and only_this:
                # Moving one repeat: it becomes its own appointment in the other calendar,
                # and is skipped in the series it came from.
                new_href = await self._create(client, target.url, replace(data, rrule=""))
                try:
                    _skip(cal, master, occurrence)
                    await self._save(client, href, cal, etag or current)
                except CalendarError:
                    # Don't leave the appointment in both calendars.
                    await self._dav(client, "DELETE", new_href)
                    raise
                self._forget_events()
                return new_href, True
            if occurrence and only_this:
                changed = _override(cal, master, occurrence)
                _apply(changed, data, None)
                self._invite(changed, data.attendees, data.optional_guests)
            elif occurrence:
                # Moving one repeat moves the whole series by the same amount.
                shift = _parse_dt(data.start, data.all_day, data.timezone) - _parse_dt(occurrence, data.all_day, data.timezone, master)
                old, when = icalendar.Event.from_ical(master.to_ical()), _occ(master, occurrence)
                _apply(master, data, shift)
                self._invite(master, data.attendees, data.optional_guests)
                own = _changed_repeats(cal)
                cal.subcomponents = [c for c in cal.subcomponents if not any(c is x for x in own)]
                for c in self._carry(own, old, master, data, when):
                    cal.add_component(c)
            else:
                _apply(master, data, None)
                self._invite(master, data.attendees, data.optional_guests)
            _touch(master)
            moved = None
            if target is None:
                await self._save(client, href, cal, etag or current)
            else:
                moved = await self._move(client, href, etag or current, cal, target), False
        self._forget_events()
        return moved

    async def _split(
        self, client: httpx.AsyncClient, href: str, etag: str, cal: icalendar.Calendar,
        master: icalendar.Event, occurrence: str, data: "EventInput", target: Calendar,
    ) -> str:
        """"This and following": the series ends before the repeat, and a new series starts there with the changes.

        Returns the address of the new series.
        """
        when = _occ(master, occurrence)
        new = icalendar.Event.from_ical(master.to_ical())
        uid = str(uuid.uuid4())
        for key in ("UID", "RECURRENCE-ID", "RELATED-TO", "DTSTAMP", "CREATED", "SEQUENCE"):
            new.pop(key, None)
        new.add("uid", uid)
        new.add("dtstamp", datetime.now(timezone.utc))
        new.add("created", datetime.now(timezone.utc))
        new.add("related-to", str(master.get("UID", "")), parameters={"RELTYPE": "SIBLING"})
        rule = master.get("RRULE")
        if rule is not None and rule.get("COUNT"):
            # Whatever was left of the count goes to the new series.
            done = len(recurring_ical_events.of(cal).between(_as_dt(master["DTSTART"].dt), _as_dt(when)))
            rule = icalendar.vRecur(dict(rule))
            rule["COUNT"] = [max(1, int(rule["COUNT"][0]) - done)]
            new.pop("RRULE", None)
            new.add("rrule", rule)
        _apply(new, data, None)
        if data.attendees is not None:
            self._invite(new, data.attendees, data.optional_guests)
        later = [c for c in _changed_repeats(cal) if _not_before(c["RECURRENCE-ID"].dt, when)]
        later = self._carry(later, master, new, data, when)
        _cut(cal, master, when)
        out = icalendar.Calendar()
        out.add("prodid", "-//TUDU//EN")
        out.add("version", "2.0")
        out.add_component(new)
        for c in later:
            c.pop("UID", None)
            c.add("uid", uid)
            out.add_component(c)
        _add_timezones(out)
        new_href = target.url.rstrip("/") + "/" + quote(uid) + ".ics"
        r = await self._dav(
            client, "PUT", new_href, out.to_ical().decode(),
            headers={"Content-Type": "text/calendar; charset=utf-8", "If-None-Match": "*"},
        )
        _check_write(r)
        try:
            await self._save(client, href, cal, etag)
        except CalendarError:
            await self._dav(client, "DELETE", new_href)
            raise
        return new_href

    def _carry(
        self, own: list[icalendar.Event], old: icalendar.Event, new: icalendar.Event, data: "EventInput", when,
    ) -> list[icalendar.Event]:
        """Make the rest of a series follow a change to it: the days it repeats on, the skipped days,
        and the repeats that were changed on their own before (own).

        old is the series before the change and when the repeat it was made from. Those repeats keep
        what is special about them, but get everything that was changed now. Returns the ones to keep.
        """
        old_start = old["DTSTART"].dt
        now = _parse_dt(data.start, data.all_day, data.timezone)
        if isinstance(now, datetime) and isinstance(old_start, datetime):
            now = _in_zone_of(now, old_start)
        was, picked = _day(when), _day(now)
        same_kind = isinstance(old_start, datetime) == isinstance(new["DTSTART"].dt, datetime)
        shift = now - when if same_kind else timedelta(days=(picked - was).days)
        try:
            if data.rrule is None:
                move = move_rule(new, was, picked)
                move_until(new, (picked - was).days, shift, getattr(old_start, "tzinfo", None))
            else:  # a new pattern was picked: it already says which days
                def move(d: date) -> date:
                    return d + (picked - was)
        except PropError as e:
            raise CalendarError(str(e)) from e
        start = new["DTSTART"].dt
        length = new["DTEND"].dt - start
        if data.rrule is None and _day(start) != picked:
            # The first repeat of the series, which can be in another month than the one that was changed.
            first = move(_day(old_start))
            start = datetime.combine(first, start.timetz()) if isinstance(start, datetime) else first
            _set_times(new, start, start + length)

        def slot(value):
            """Where the repeat that was planned at this moment is planned now."""
            day = move(_day(_in_zone_of(value, old_start) if isinstance(value, datetime) else value))
            return datetime.combine(day, start.timetz()) if isinstance(start, datetime) else day

        skipped = [d.dt for prop in _as_list(new.get("EXDATE")) for d in prop.dts]
        new.pop("EXDATE", None)
        for d in skipped:
            new.add("exdate", slot(d))
        if new.get("RRULE") is None and new.get("RDATE") is None:
            return []  # it no longer repeats

        # What was changed now, compared to how the series was.
        before = {**read_extra(old), "color": str(old.get("COLOR", "")).strip().lower()}
        same = {
            k: None for k in EXTRA_FIELDS
            if getattr(data, k) is not None and (getattr(data, k) or None) == (before.get(k) or None)
        }
        change = replace(data, rrule=None, **same)
        texts = {"SUMMARY": data.title, "LOCATION": data.location, "DESCRIPTION": data.description}
        texts = {k: v.strip() for k, v in texts.items() if v.strip() != str(old.get(k, "")).strip()}
        guests = _people(old)[1]
        optional = {g["email"] for g in guests if g["optional"]}
        invited = data.attendees is not None and (
            {_address(a) for a in data.attendees} != {g["email"] for g in guests}
            or (data.optional_guests is not None and {_address(a) for a in data.optional_guests} != optional)
        )
        old_length = _length(old)
        out = []
        for c in own:
            rid = c["RECURRENCE-ID"].dt
            if _same(rid, when):
                continue  # the repeat that was open: the whole series now looks like it
            planned = slot(rid)
            c.pop("RECURRENCE-ID", None)
            c.add("recurrence-id", planned)
            if not same_kind:
                _set_times(c, planned, planned + length)
            else:
                s = c["DTSTART"].dt
                own_length = length if length != old_length else _length(c)
                if isinstance(s, datetime) == isinstance(planned, datetime):
                    # Moved by as much as its place in the series.
                    s = _in_zone_of(s, old_start) + (planned - (_in_zone_of(rid, old_start) if isinstance(rid, datetime) else rid))
                    _set_times(c, s, s + own_length)
            for key, value in texts.items():
                c.pop(key, None)
                if value or key == "SUMMARY":
                    c.add(key.lower(), value or tr("(no title)"))
            try:
                apply_extra(c, change)
            except PropError as e:
                raise CalendarError(str(e)) from e
            if invited:
                self._invite(c, data.attendees, data.optional_guests)
            _touch(c)
            out.append(c)
        return out

    async def _move(
        self, client: httpx.AsyncClient, href: str, etag: str, cal: icalendar.Calendar, target: Calendar
    ) -> str:
        """Put a whole appointment (with all its repeats and exceptions) in another calendar, then remove the old one.

        Returns its new address.
        """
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
                raise CalendarError(tr("TUDU can't remove the appointment from its calendar (it may be shared read-only), so it was not moved."))
            _check_write(r)
        return new_href

    async def delete(
        self, href: str, etag: str, occurrence: str | None = None, only_this: bool = False, following: bool = False
    ) -> None:
        async with httpx.AsyncClient(**self._client_args) as client:
            if occurrence and following and not only_this:
                cal, current = await self._load(client, href)
                master = _master(cal)
                if master is None:
                    raise CalendarError(tr("TUDU could not read that appointment."))
                if not _is_first(master, occurrence):
                    _cut(cal, master, _occ(master, occurrence))
                    _touch(master)
                    await self._save(client, href, cal, etag or current)
                    self._forget_events()
                    return
            if occurrence and only_this:
                cal, current = await self._load(client, href)
                master = _master(cal)
                if master is None:
                    raise CalendarError(tr("TUDU could not read that appointment."))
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
    # Email addresses to invite. None leaves the guest list as it is.
    attendees: list[str] | None = None
    # Which of those guests are optional (the rest are required).
    optional_guests: list[str] | None = None
    # The fields below are optional: None keeps what the appointment has (so older apps
    # that don't know them never wipe them). See event_props.py for how each is stored.
    rrule: str | None = None
    alarms: list[dict] | None = None
    status: str | None = None
    priority: int | None = None
    private: bool | None = None
    color: str | None = None
    categories: list[str] | None = None
    url: str | None = None
    meeting: str | None = None
    icon: str | None = None
    travel_before: int | None = None
    travel_after: int | None = None
    project_id: int | None = None
    attachments: list[dict] | None = None


# The optional fields of an EventInput that apply_extra writes, apart from the repeat rule.
EXTRA_FIELDS = (
    "alarms", "status", "priority", "private", "color", "categories", "url", "meeting", "icon",
    "travel_before", "travel_after", "project_id", "attachments",
)


def _as_list(value) -> list:
    if value is None:
        return []
    return value if isinstance(value, list) else [value]


def _address(value) -> str:
    v = str(value or "").strip()
    return v[7:].lower() if v.lower().startswith("mailto:") else v.lower()


ANSWERS = {"ACCEPTED": "yes", "DECLINED": "no", "TENTATIVE": "maybe"}


def _people(ev) -> tuple[str, list[dict]]:
    """Who sent the invitation, and who is invited with their answer."""
    organizer = _address(ev.get("ORGANIZER"))
    guests = []
    for a in _as_list(ev.get("ATTENDEE")):
        email = _address(a)
        if not email or email == organizer:
            continue
        params = getattr(a, "params", {})
        guests.append({
            "email": email,
            "name": str(params.get("CN", "")).strip(),
            "answer": ANSWERS.get(str(params.get("PARTSTAT", "")).upper(), "waiting"),
            "optional": str(params.get("ROLE", "")).upper() == "OPT-PARTICIPANT",
        })
    return organizer, guests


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
    for key, value in (("summary", data.title.strip() or tr("(no title)")), ("location", data.location.strip()), ("description", data.description.strip())):
        ev.pop(key.upper(), None)
        if value:
            ev.add(key, value)
    new_start = _parse_dt(data.start, data.all_day, data.timezone)
    new_end = _parse_dt(data.end, data.all_day, data.timezone)
    if new_end <= new_start and not data.all_day:
        raise CalendarError(tr("The appointment must end after it starts."))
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
    # Times sent with an offset (older apps) keep the appointment's own time zone. Times sent
    # without one are wall-clock times in the time zone the person picked.
    if not data.all_day and old_start is not None and _has_offset(data.start):
        new_start, new_end = _in_zone_of(new_start, old_start), _in_zone_of(new_end, old_start)
    _set_times(ev, new_start, new_end)
    try:
        apply_extra(ev, data)
    except PropError as e:
        raise CalendarError(str(e)) from e


def _set_times(ev: icalendar.Event, start, end) -> None:
    for key in ("DTSTART", "DTEND", "DURATION"):
        ev.pop(key, None)
    ev.add("dtstart", start)
    ev.add("dtend", end)


def _length(ev: icalendar.Event) -> timedelta:
    start = ev["DTSTART"].dt
    if ev.get("DTEND") is not None:
        return ev["DTEND"].dt - start
    if ev.get("DURATION") is not None:
        return ev["DURATION"].dt
    return timedelta(0) if isinstance(start, datetime) else timedelta(days=1)


def _day(value) -> date:
    return value.date() if isinstance(value, datetime) else value


def _changed_repeats(cal: icalendar.Calendar) -> list[icalendar.Event]:
    """The repeats of a series that were changed on their own."""
    return [c for c in cal.subcomponents if c.name == "VEVENT" and c.get("RECURRENCE-ID") is not None]


def _has_offset(value: str) -> bool:
    return bool(re.search(r"(Z|[+-]\d\d:?\d\d)$", value.strip()))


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


def _occ(master: icalendar.Event, occurrence: str):
    """One repeat's start, in the series' own time zone."""
    return _in_zone_of(_parse_dt(occurrence, None, None, master), master["DTSTART"].dt)


def _is_first(master: icalendar.Event, occurrence: str) -> bool:
    return _same(master["DTSTART"].dt, _occ(master, occurrence))


def _as_dt(v):
    return v if isinstance(v, datetime) else datetime.combine(v, dtime())


def _cut(cal: icalendar.Calendar, master: icalendar.Event, when) -> None:
    """End a series just before a repeat, dropping changed repeats from then on."""
    end_series_before(master, when)
    for comp in list(cal.subcomponents):
        rid = comp.get("RECURRENCE-ID") if comp.name == "VEVENT" else None
        if rid is not None and _not_before(rid.dt, when):
            cal.subcomponents.remove(comp)


def _not_before(a, b) -> bool:
    if isinstance(a, datetime) and isinstance(b, datetime) and a.tzinfo and b.tzinfo:
        return a >= b
    return _as_dt(a).replace(tzinfo=None) >= _as_dt(b).replace(tzinfo=None)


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
        raise CalendarError(tr("This appointment was changed somewhere else. Reload and try again."))
    if r.status_code == 403:
        raise CalendarError(tr("You are not allowed to change this calendar (it may be shared read-only)."))
    if r.status_code not in (200, 201, 204):
        raise CalendarError(tr("The calendar server answered {status_code} when saving.", status_code=r.status_code))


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
    masters = {str(c.get("UID", "")): c for c in parsed.walk("VEVENT") if c.get("RECURRENCE-ID") is None}
    out = []
    for ev in occurrences:
        # Cancelled appointments stay visible (crossed out), so a cancellation isn't missed.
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
        organizer, guests = _people(ev)
        out.append(
            {
                # A subscribed calendar is one file, so its appointments also need their UID.
                "id": f"{href}#{uid}#{_iso(s)}" if cal.feed_url else f"{href}#{_iso(s)}",
                "href": href,
                "etag": etag,
                "uid": uid,
                "recurring": repeats,
                # Which repeat this is; needed to change or remove just this one.
                "occurrence": _iso(rid.dt) if repeats and rid is not None else None,
                "calendar": cal.name,
                "calendar_url": cal.url,
                "source": cal.source,
                "owner": cal.owner,
                "writable": cal.writable,
                "color": cal.color,
                "title": str(ev.get("SUMMARY", "")).strip() or tr("(no title)"),
                "start": _iso(s),
                "end": _iso(e),
                "all_day": all_day,
                "location": str(ev.get("LOCATION", "")).strip(),
                "description": str(ev.get("DESCRIPTION", "")).strip(),
                "organizer": organizer,
                "attendees": guests,
                **read_extra(ev, masters.get(uid) if repeats else None),
            }
        )
    return out


def title_of(ics: str) -> str:
    """What an appointment file is called (the whole series, for a repeating one)."""
    try:
        ev = _master(icalendar.Calendar.from_ical(ics))
    except ValueError:
        ev = None
    return str(ev.get("SUMMARY", "")).strip() if ev is not None else ""


def start_of(ics: str) -> str:
    """When an appointment (or the first of a repeating one) starts, as the apps get it."""
    try:
        ev = _master(icalendar.Calendar.from_ical(ics))
        return _iso(ev["DTSTART"].dt) if ev is not None else ""
    except (ValueError, KeyError, AttributeError):
        return ""


def sort_events(events) -> list[dict]:
    return sorted(events, key=lambda e: (e["start"][:10], not e["all_day"], e["start"]))


# ---------- Subscribed calendars (ICS addresses) ----------

FEED_LIMIT = 10 * 1024 * 1024
_feeds: dict[str, tuple[float, str]] = {}
# Tests swap this for a fake web.
feed_transport: httpx.AsyncBaseTransport | None = None


def feed_address(url: str) -> str:
    """webcal:// addresses (what "subscribe" links use) are plain https."""
    url = url.strip()
    if url.lower().startswith("webcals://"):
        return "https://" + url[10:]
    if url.lower().startswith("webcal://"):
        return "https://" + url[9:]
    return url


async def fetch_feed(url: str, fresh: bool = False) -> str:
    """The calendar file at a subscription address, kept for ten minutes."""
    url = feed_address(url)
    hit = _feeds.get(url)
    if hit and not fresh and time.monotonic() - hit[0] < 600:
        return hit[1]
    if urlsplit(url).scheme not in ("http", "https"):
        raise CalendarError(tr("A calendar address starts with https://, http:// or webcal://"))
    try:
        async with httpx.AsyncClient(
            timeout=20, follow_redirects=True, transport=feed_transport, headers={"User-Agent": "TUDU"}
        ) as client:
            async with client.stream("GET", url) as r:
                if r.status_code != 200:
                    raise CalendarError(tr("The calendar address answered {status_code}.", status_code=r.status_code))
                chunks, size = [], 0
                async for chunk in r.aiter_bytes():
                    size += len(chunk)
                    if size > FEED_LIMIT:
                        raise CalendarError(tr("That calendar is too big (over 10 MB)."))
                    chunks.append(chunk)
    except httpx.HTTPError as e:
        raise CalendarError(tr("Could not reach that calendar address ({error}).", error=e.__class__.__name__)) from e
    text = b"".join(chunks).decode("utf-8", errors="replace")
    if "BEGIN:VCALENDAR" not in text[:2000].upper():
        raise CalendarError(tr("That address is not a calendar (no iCalendar data there)."))
    if len(_feeds) > 100:
        _feeds.clear()
    _feeds[url] = (time.monotonic(), text)
    return text


async def feed_events(cal: Calendar, start: date, end: date) -> list[dict]:
    text = await fetch_feed(cal.feed_url)
    return parse_events(text, cal, start, end, cal.url)
