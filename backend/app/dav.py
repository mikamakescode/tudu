"""TUDU's own CalDAV server, at /dav, for the calendars in dav_store.py.

Phones and calendar programs use it with a password made in Settings → Calendar (it opens
nothing but the calendars). TUDU's own Calendar goes through the same door from the inside
(LocalTransport), so there is one set of rules for everyone who changes an appointment.

What it speaks: RFC 4918 (WebDAV), RFC 4791 (CalDAV), RFC 6578 (asking only for what changed)
and RFC 5689 (making calendars). Besides a person's own calendars, their folder has the calendars
shared with them (to look at, or also to change) and the appointments they were invited to (read only).
"""

from __future__ import annotations

import asyncio
import base64
import binascii
import contextlib
import hashlib
import logging
import re
import secrets
from collections.abc import Iterator
from contextvars import ContextVar
from dataclasses import dataclass
from datetime import date, datetime, timedelta, timezone
from urllib.parse import quote, unquote, urlsplit
from xml.etree import ElementTree as ET

import httpx
import icalendar
import recurring_ical_events
from sqlmodel import Session, col, select
from starlette.requests import Request
from starlette.responses import Response

from . import dav_store as store
from . import db
from .auth import clean_username, hash_key
from .dav_store import DavProblem, write_lock
from .models import AuthToken, CalendarShare, CalendarTrash, DavCalendar, DavObject, EventShare, User, as_utc, utcnow

log = logging.getLogger("tudu")

D, C, A, CS = "DAV:", "urn:ietf:params:xml:ns:caldav", "http://apple.com/ns/ical/", "http://calendarserver.org/ns/"
for _prefix, _uri in (("d", D), ("c", C), ("a", A), ("cs", CS)):
    ET.register_namespace(_prefix, _uri)

METHODS = "OPTIONS, GET, HEAD, PUT, DELETE, PROPFIND, PROPPATCH, REPORT, MKCALENDAR, MKCOL"
SYNC = "http://tudu.invalid/sync/"
ICS = "text/calendar; charset=utf-8"
XML = "application/xml; charset=utf-8"

Reply = tuple[int, dict[str, str], bytes]


def _q(ns: str, name: str) -> str:
    return f"{{{ns}}}{name}"


def _el(tag: str, *children: ET.Element, text: str | None = None, **attrs: str) -> ET.Element:
    el = ET.Element(tag, attrs)
    el.text = text
    el.extend(children)
    return el


def _xml(root: ET.Element) -> bytes:
    # A bare carriage return would be read back as a line break.
    return ET.tostring(root, encoding="utf-8", xml_declaration=True).replace(b"\r", b"&#13;")


def _parse(body: bytes) -> ET.Element | None:
    if not body.strip():
        return None
    if b"<!DOCTYPE" in body or b"<!ENTITY" in body:
        raise DavProblem(400)
    try:
        return ET.fromstring(body)
    except ET.ParseError as e:
        raise DavProblem(400, text="That is not XML.") from e


def _problem(e: DavProblem) -> Reply:
    if not e.condition:
        return e.status, {"Content-Type": "text/plain; charset=utf-8"}, e.text.encode()
    ns = D if e.condition in ("valid-sync-token", "need-privileges", "resource-must-be-null", "supported-report") else C
    el = _el(_q(ns, e.condition))
    if e.condition == "no-uid-conflict":
        el.append(_el(_q(D, "href"), text=urlsplit(e.text).path))
    return e.status, {"Content-Type": XML}, _xml(_el(_q(D, "error"), el))


# ---------- The folders ----------


@dataclass
class Item:
    """An appointment as this person may see it."""

    name: str
    etag: str
    ics: str
    first_day: date | None = None


class Folder:
    """One calendar in someone's list."""

    writable = False
    description = ""
    timezone = ""
    position = 0

    def __init__(self, slug: str, name: str, color: str, owner: int) -> None:
        self.slug, self.name, self.color, self.owner = slug, name, color, owner

    def items(self, session: Session, start: date | None = None, end: date | None = None) -> list[Item]:
        raise NotImplementedError

    def get(self, session: Session, name: str) -> Item | None:
        return next((i for i in self.items(session) if i.name == name), None)

    def stamp(self, session: Session) -> str:
        """Changes when anything in the calendar does."""
        raise NotImplementedError


class CalendarFolder(Folder):
    """A calendar in TUDU: the person's own, or one that is shared with them."""

    def __init__(self, cal: DavCalendar, share: CalendarShare | None = None, owner_name: str = "") -> None:
        name = f"{cal.name} ({owner_name})" if share else cal.name
        super().__init__(f"shared-{share.id}" if share else cal.slug, name, cal.color, cal.user_id)
        self.cal, self.mine, self.writable = cal, share is None, share is None or share.can_edit
        self.description, self.timezone = cal.description, cal.timezone
        self.position = 1000 + share.id if share else cal.position

    def _item(self, obj: DavObject) -> Item:
        return Item(obj.name, obj.etag, obj.ics if self.mine else _for_others(obj.ics), obj.first_day)

    def items(self, session: Session, start: date | None = None, end: date | None = None) -> list[Item]:
        return [self._item(o) for o in store.objects(session, self.cal, start, end)]

    def get(self, session: Session, name: str) -> Item | None:
        obj = store.find_object(session, self.cal, name)
        return self._item(obj) if obj else None

    def stamp(self, session: Session) -> str:
        return f"{SYNC}{self.cal.id}/{self.cal.seq}"

    def changed_since(self, session: Session, token: str) -> tuple[list[Item], list[str]]:
        if not token:
            return self.items(session), []
        m = re.fullmatch(re.escape(SYNC) + r"(\d+)/(\d+)", token)
        if not m or int(m[1]) != self.cal.id or int(m[2]) > self.cal.seq:
            raise DavProblem(403, "valid-sync-token")
        new, gone = store.changes(session, self.cal, int(m[2]))
        return [self._item(o) for o in new], gone


class InvitationFolder(Folder):
    """The single appointments that people here invited this person to."""

    position = 2000

    def __init__(self, user_id: int, shares: list[EventShare]) -> None:
        super().__init__("invitations", "Invitations", "#7a6bb0", user_id)
        self.shares = shares

    def items(self, session: Session, start: date | None = None, end: date | None = None) -> list[Item]:
        out = []
        for share in self.shares:
            where = store.split_url(share.href)
            cal = store.find_calendar(session, where[0], where[1]) if where and where[0] == share.owner_id else None
            obj = store.find_object(session, cal, where[2]) if cal else None
            if obj:
                out.append(Item(f"{share.id}.ics", obj.etag, obj.ics, obj.first_day))
        return out

    def stamp(self, session: Session) -> str:
        seen = "".join(f"{i.name}{i.etag}" for i in self.items(session))
        return SYNC + "invitations/" + hashlib.sha256(seen.encode()).hexdigest()[:32]


# What stays of a private appointment for the people a calendar is shared with: that the time is taken.
_BUSY = {
    "UID", "DTSTAMP", "DTSTART", "DTEND", "DURATION", "RRULE", "RDATE", "EXDATE", "RECURRENCE-ID", "SEQUENCE", "STATUS", "CLASS",
}


def is_private(ics: str) -> bool:
    """Whether the people a calendar is shared with only see this appointment as busy."""
    return any(str(ev.get("CLASS", "PUBLIC")).upper() != "PUBLIC" for ev in icalendar.Calendar.from_ical(ics).walk("VEVENT"))


def _for_others(ics: str) -> str:
    """An appointment as the people a calendar is shared with see it: without the owner's reminders,
    and private ones only as busy."""
    if not re.search(r"^(CLASS[:;]|BEGIN:VALARM)", ics, re.M | re.I):
        return ics
    cal = icalendar.Calendar.from_ical(ics)
    events = [c for c in cal.subcomponents if c.name == "VEVENT"]
    hidden = any(str(ev.get("CLASS", "PUBLIC")).upper() != "PUBLIC" for ev in events)
    for ev in events:
        ev.subcomponents = []
        if hidden:
            for key in [k for k in ev if k.upper() not in _BUSY]:
                del ev[key]
            ev.add("summary", "Busy")
    return cal.to_ical().decode()


# Stays as the owner has it when someone else changes an appointment in their calendar, like the reminders.
_OWNERS = ("ORGANIZER", "ATTENDEE", "CLASS", "X-TUDU-PROJECT")


def _keep_owners(ics: str, old: str) -> str:
    """What someone else sent for an appointment in the owner's calendar ("" for old: a new one), with the
    guests, the reminders and the privacy that the owner gave it. Phones add reminders of their own accord,
    and those would go off at the owner's."""
    def moment(ev: icalendar.Event) -> str:
        rid = ev.get("RECURRENCE-ID")
        when = rid.dt if rid is not None else ""
        return str(when.astimezone(timezone.utc) if isinstance(when, datetime) and when.tzinfo else when)

    cal = icalendar.Calendar.from_ical(ics)
    sent = cal.to_ical()
    before = {moment(ev): ev for ev in icalendar.Calendar.from_ical(old).walk("VEVENT")} if old else {}
    for ev in cal.walk("VEVENT"):
        was = before.get(moment(ev)) or before.get("")
        for key in _OWNERS:
            ev.pop(key, None)
            if was is not None and was.get(key) is not None:
                ev[key] = was[key]
        ev.subcomponents = list(was.subcomponents) if was is not None else []
    kept = cal.to_ical()
    return ics if kept == sent else kept.decode()  # word for word where nothing had to be put right


def folders(session: Session, user: User, internal: bool) -> list[Folder]:
    own: list[Folder] = [CalendarFolder(c) for c in store.calendars(session, user.id)]
    if internal:  # TUDU adds what others share by itself, also from calendars that live elsewhere
        return own
    shares = session.exec(select(CalendarShare).where(CalendarShare.with_user_id == user.id).order_by(col(CalendarShare.id))).all()
    for share in shares:
        where, owner = store.split_url(share.calendar_url), session.get(User, share.owner_id)
        cal = store.find_calendar(session, where[0], where[1]) if where and where[0] == share.owner_id else None
        if cal and owner:
            own.append(CalendarFolder(cal, share, owner.username))
    from .calendar_routes import _invited

    invited = [s for s in _invited(session, user) if store.is_local(s.href)]
    return [*own, InvitationFolder(user.id, invited)] if invited else own


# ---------- One request ----------


class Dav:
    def __init__(self, session: Session, user: User, base: str, internal: bool) -> None:
        self.session, self.user, self.base, self.internal = session, user, base, internal
        self.home = f"{base}/calendars/{user.id}/"
        self.principal = f"{base}/principals/{user.id}/"

    # ----- Addresses -----

    def folder_href(self, f: Folder) -> str:
        return f"{self.home}{quote(f.slug, safe='')}/"

    def item_href(self, f: Folder, name: str) -> str:
        return self.folder_href(f) + quote(name, safe="")

    def folder(self, slug: str) -> Folder:
        found = next((f for f in folders(self.session, self.user, self.internal) if f.slug == slug), None)
        if found is None:
            raise DavProblem(404)
        return found

    def own(self, slug: str) -> CalendarFolder:
        """A calendar to change the name or colour of, or to delete."""
        f = self.folder(slug)
        if not isinstance(f, CalendarFolder) or not f.mine:
            raise DavProblem(403, "need-privileges")
        return f

    def open(self, slug: str, name: str) -> tuple[CalendarFolder, DavObject | None]:
        """A calendar to change this appointment in, and the appointment as it is now."""
        f = self.folder(slug)
        if not isinstance(f, CalendarFolder) or not f.writable:
            raise DavProblem(403, "need-privileges")
        obj = store.find_object(self.session, f.cal, name)
        if obj is not None and not f.mine and is_private(obj.ics):
            raise DavProblem(403, "need-privileges")
        return f, obj

    # ----- Properties -----

    def _href(self, tag: str, *hrefs: str) -> ET.Element:
        return _el(tag, *(_el(_q(D, "href"), text=h) for h in hrefs))

    def common(self) -> dict[str, ET.Element]:
        return {
            _q(D, "current-user-principal"): self._href(_q(D, "current-user-principal"), self.principal),
            _q(D, "principal-collection-set"): self._href(_q(D, "principal-collection-set"), f"{self.base}/principals/"),
        }

    def plain_props(self) -> dict[str, ET.Element]:
        return {**self.common(), _q(D, "resourcetype"): _el(_q(D, "resourcetype"), _el(_q(D, "collection")))}

    def principal_props(self, who: User) -> dict[str, ET.Element]:
        href = f"{self.base}/principals/{who.id}/"
        out = {
            **self.common(),
            _q(D, "resourcetype"): _el(_q(D, "resourcetype"), _el(_q(D, "collection")), _el(_q(D, "principal"))),
            _q(D, "displayname"): _el(_q(D, "displayname"), text=who.username),
            _q(D, "principal-URL"): self._href(_q(D, "principal-URL"), href),
        }
        if who.id == self.user.id:
            addresses = [f"mailto:{who.email}"] if who.email else []
            out[_q(C, "calendar-home-set")] = self._href(_q(C, "calendar-home-set"), self.home)
            out[_q(C, "calendar-user-address-set")] = self._href(_q(C, "calendar-user-address-set"), *addresses, href)
        return out

    def folder_props(self, f: Folder) -> dict[str, ET.Element]:
        stamp = f.stamp(self.session)
        rights = ["read", "read-current-user-privilege-set"]
        if f.writable:
            rights += ["write", "write-content", "bind", "unbind"]
            if f.mine:
                rights.append("write-properties")
        reports = [_q(C, "calendar-query"), _q(C, "calendar-multiget")]
        if isinstance(f, CalendarFolder):
            reports.append(_q(D, "sync-collection"))
        out = {
            **self.common(),
            _q(D, "resourcetype"): _el(_q(D, "resourcetype"), _el(_q(D, "collection")), _el(_q(C, "calendar"))),
            _q(D, "displayname"): _el(_q(D, "displayname"), text=f.name),
            _q(D, "owner"): self._href(_q(D, "owner"), f"{self.base}/principals/{f.owner}/"),
            _q(D, "getcontenttype"): _el(_q(D, "getcontenttype"), text=ICS),
            _q(D, "current-user-privilege-set"): _el(
                _q(D, "current-user-privilege-set"), *(_el(_q(D, "privilege"), _el(_q(D, r))) for r in rights)
            ),
            _q(D, "supported-report-set"): _el(
                _q(D, "supported-report-set"), *(_el(_q(D, "supported-report"), _el(_q(D, "report"), _el(r))) for r in reports)
            ),
            _q(C, "supported-calendar-component-set"): _el(
                _q(C, "supported-calendar-component-set"), _el(_q(C, "comp"), name="VEVENT")
            ),
            _q(C, "supported-calendar-data"): _el(
                _q(C, "supported-calendar-data"), _el(_q(C, "calendar-data"), **{"content-type": "text/calendar", "version": "2.0"})
            ),
            _q(C, "max-resource-size"): _el(_q(C, "max-resource-size"), text=str(store.MAX_SIZE)),
            _q(C, "calendar-description"): _el(_q(C, "calendar-description"), text=f.description),
            _q(CS, "getctag"): _el(_q(CS, "getctag"), text=stamp),
            _q(A, "calendar-color"): _el(_q(A, "calendar-color"), text=f.color),
            _q(A, "calendar-order"): _el(_q(A, "calendar-order"), text=str(f.position)),
        }
        if isinstance(f, CalendarFolder):
            out[_q(D, "sync-token")] = _el(_q(D, "sync-token"), text=stamp)
        if f.timezone:
            out[_q(C, "calendar-timezone")] = _el(_q(C, "calendar-timezone"), text=f.timezone)
        return out

    def item_props(self, f: Folder, item: Item, wanted: ET.Element | None = None) -> dict[str, ET.Element]:
        """wanted: the request's calendar-data element, which can ask for repeats written out."""
        ics = item.ics
        expand = wanted.find(_q(C, "expand")) if wanted is not None else None
        if expand is not None:
            ics = _expand(ics, *_range(expand))
        return {
            **self.common(),
            _q(D, "resourcetype"): _el(_q(D, "resourcetype")),
            _q(D, "getetag"): _el(_q(D, "getetag"), text=item.etag),
            _q(D, "getcontenttype"): _el(_q(D, "getcontenttype"), text=ICS + "; component=vevent"),
            _q(D, "getcontentlength"): _el(_q(D, "getcontentlength"), text=str(len(item.ics.encode()))),
            _q(D, "owner"): self._href(_q(D, "owner"), f"{self.base}/principals/{f.owner}/"),
            _q(C, "calendar-data"): _el(_q(C, "calendar-data"), text=ics),
        }

    @staticmethod
    def response(href: str, have: dict[str, ET.Element], prop: ET.Element | None) -> ET.Element:
        """The answer about one address: the properties asked for (None: all the usual ones)."""
        out = _el(_q(D, "response"), _el(_q(D, "href"), text=href))
        if prop is None:
            found = [v for k, v in have.items() if k != _q(C, "calendar-data")]
            missing: list[ET.Element] = []
        else:
            found = [have[p.tag] for p in prop if p.tag in have]
            missing = [_el(p.tag) for p in prop if p.tag not in have]
        for props, status in ((found, "200 OK"), (missing, "404 Not Found")):
            if props or (status.startswith("200") and not missing):
                out.append(_el(_q(D, "propstat"), _el(_q(D, "prop"), *props), _el(_q(D, "status"), text=f"HTTP/1.1 {status}")))
        return out

    @staticmethod
    def not_found(href: str) -> ET.Element:
        return _el(_q(D, "response"), _el(_q(D, "href"), text=href), _el(_q(D, "status"), text="HTTP/1.1 404 Not Found"))

    @staticmethod
    def multistatus(*responses: ET.Element) -> Reply:
        return 207, {"Content-Type": XML}, _xml(_el(_q(D, "multistatus"), *responses))

    # ----- Methods -----

    def handle(self, method: str, path: str, headers: dict[str, str], body: bytes) -> Reply:
        parts = [unquote(p) for p in path.split("/") if p]
        if method in ("GET", "HEAD", "PUT", "DELETE"):
            return getattr(self, method.lower())(parts, headers, body)
        if method == "PROPFIND":
            return self.propfind(parts, headers.get("depth", "0"), _parse(body))
        if method == "PROPPATCH":
            return self.proppatch(parts, _parse(body))
        if method == "REPORT":
            return self.report(parts, _parse(body))
        if method in ("MKCALENDAR", "MKCOL"):
            return self.mkcalendar(method, parts, _parse(body))
        return 405, {"Allow": METHODS}, b""

    def _place(self, parts: list[str]) -> tuple[str, str]:
        """(calendar's slug, appointment's name) in this person's own folder; each can be ""."""
        if not parts or parts[0] != "calendars" or len(parts) > 4 or len(parts) < 2:
            raise DavProblem(404)
        if parts[1] != str(self.user.id):
            raise DavProblem(404)
        return (parts[2] if len(parts) > 2 else ""), (parts[3] if len(parts) > 3 else "")

    def propfind(self, parts: list[str], depth: str, body: ET.Element | None) -> Reply:
        prop = body.find(_q(D, "prop")) if body is not None else None
        deep = depth != "0"
        if not parts:
            return self.multistatus(self.response(self.base + "/", self.plain_props(), prop))
        if parts[0] == "principals" and len(parts) <= 2:
            if len(parts) == 1:
                found = [self.response(f"{self.base}/principals/", self.plain_props(), prop)]
                if deep:
                    found.append(self.response(self.principal, self.principal_props(self.user), prop))
                return self.multistatus(*found)
            who = self.session.get(User, int(parts[1])) if parts[1].isdigit() else None
            if who is None:
                raise DavProblem(404)
            return self.multistatus(self.response(f"{self.base}/principals/{who.id}/", self.principal_props(who), prop))
        if parts == ["calendars"]:
            found = [self.response(f"{self.base}/calendars/", self.plain_props(), prop)]
            if deep:
                found.append(self.response(self.home, self.plain_props(), prop))
            return self.multistatus(*found)
        slug, name = self._place(parts)
        if not slug:
            found = [self.response(self.home, {
                **self.plain_props(), _q(D, "owner"): self._href(_q(D, "owner"), self.principal),
                _q(D, "displayname"): _el(_q(D, "displayname"), text=self.user.username),
            }, prop)]
            if deep:
                found += [
                    self.response(self.folder_href(f), self.folder_props(f), prop)
                    for f in folders(self.session, self.user, self.internal)
                ]
            return self.multistatus(*found)
        f = self.folder(slug)
        if name:
            item = f.get(self.session, name)
            if item is None:
                raise DavProblem(404)
            return self.multistatus(self.response(self.item_href(f, name), self.item_props(f, item), prop))
        found = [self.response(self.folder_href(f), self.folder_props(f), prop)]
        if deep:
            found += [self.response(self.item_href(f, i.name), self.item_props(f, i), prop) for i in f.items(self.session)]
        return self.multistatus(*found)

    def _set_props(self, cal: DavCalendar, changes: list[tuple[ET.Element, bool]]) -> list[str]:
        """Apply (property, whether it is being removed). Returns the ones that can't be changed."""
        refused = []
        for el, removed in changes:
            text = "" if removed else (el.text or "").strip()
            if el.tag == _q(D, "displayname") and text:
                cal.name = text[:200]
            elif el.tag == _q(A, "calendar-color") and re.fullmatch(r"#[0-9a-fA-F]{6}([0-9a-fA-F]{2})?", text):
                cal.color = text[:7].lower()
            elif el.tag == _q(A, "calendar-order") and re.fullmatch(r"-?\d{1,9}", text):
                cal.position = int(text)
            elif el.tag == _q(C, "calendar-description"):
                cal.description = text[:5000]
            elif el.tag == _q(C, "calendar-timezone"):
                cal.timezone = text[:20000]
            else:
                refused.append(el.tag)
        return refused

    def proppatch(self, parts: list[str], body: ET.Element | None) -> Reply:
        slug, name = self._place(parts)
        if not slug or name or body is None:
            raise DavProblem(403)
        f = self.own(slug)
        changes = [
            (el, action.tag == _q(D, "remove"))
            for action in body if action.tag in (_q(D, "set"), _q(D, "remove"))
            for prop in action.findall(_q(D, "prop")) for el in prop
        ]
        refused = self._set_props(f.cal, changes)
        out = _el(_q(D, "response"), _el(_q(D, "href"), text=self.folder_href(f)))
        # All of it or nothing, says the standard.
        if refused:
            self.session.rollback()
        else:
            f.cal.seq += 1
            self.session.add(f.cal)
            self.session.commit()
        for tags, status in (
            ([el.tag for el, _ in changes if el.tag not in refused], "424 Failed Dependency" if refused else "200 OK"),
            (refused, "403 Forbidden"),
        ):
            if tags:
                out.append(_el(_q(D, "propstat"), _el(_q(D, "prop"), *(_el(t) for t in tags)), _el(_q(D, "status"), text=f"HTTP/1.1 {status}")))
        return self.multistatus(out)

    def mkcalendar(self, method: str, parts: list[str], body: ET.Element | None) -> Reply:
        slug, name = self._place(parts)
        if not slug or name:
            raise DavProblem(403, "calendar-collection-location-ok")
        given = [el for prop in body.iter(_q(D, "prop")) for el in prop] if body is not None else []
        if method == "MKCOL" and not any(el.tag == _q(D, "resourcetype") and el.find(_q(C, "calendar")) is not None for el in given):
            raise DavProblem(403)  # only calendars live here
        comps = [c.get("name", "").upper() for el in given if el.tag == _q(C, "supported-calendar-component-set") for c in el]
        if comps and "VEVENT" not in comps:
            raise DavProblem(403, "supported-calendar-component")
        store.calendars(self.session, self.user.id)  # makes the first one, if there is none yet
        cal = store.make_calendar(self.session, self.user.id, slug, slug, "#0082c9")
        self._set_props(cal, [(el, False) for el in given])
        self.session.add(cal)
        self.session.commit()
        return 201, {}, b""

    def get(self, parts: list[str], headers: dict[str, str], _body: bytes) -> Reply:
        if len(parts) < 4:
            return 200, {"Content-Type": "text/plain; charset=utf-8"}, (
                b"This is the address of your TUDU calendars, for calendar apps. "
                b"In TUDU, Settings > Calendar says how to connect one.\n"
            )
        slug, name = self._place(parts)
        item = self.folder(slug).get(self.session, name)
        if item is None:
            raise DavProblem(404)
        if headers.get("if-none-match") == item.etag:
            return 304, {"ETag": item.etag}, b""
        return 200, {"Content-Type": ICS, "ETag": item.etag}, item.ics.encode()

    def head(self, parts: list[str], headers: dict[str, str], body: bytes) -> Reply:
        return self.get(parts, headers, body)  # the server leaves the contents out

    @staticmethod
    def _check(headers: dict[str, str], etag: str | None) -> None:
        """Is it still the version the app saw? etag is None when there is nothing at the address."""
        def named(header: str) -> list[str]:
            return [t.strip().removeprefix("W/") for t in headers.get(header, "").split(",") if t.strip()]

        want, avoid = named("if-match"), named("if-none-match")
        if want and (etag is None or ("*" not in want and etag not in want)):
            raise DavProblem(412)
        if avoid and etag is not None and ("*" in avoid or etag in avoid):
            raise DavProblem(412)

    def put(self, parts: list[str], headers: dict[str, str], body: bytes) -> Reply:
        slug, name = self._place(parts)
        if not name:
            self.own(slug)
            raise DavProblem(405)
        f, old = self.open(slug, name)
        self._check(headers, old.etag if old else None)
        self.before = old.ics if old else ""
        try:
            text = body.decode("utf-8")
        except UnicodeDecodeError as e:
            raise DavProblem(403, "valid-calendar-data") from e
        keep = text
        if not f.mine:
            store.read(text)  # refuse what can't be read before changing anything in it
            keep = _keep_owners(text, self.before)
        obj = store.put_object(self.session, f.cal, name, keep)
        self.after = obj.ics
        etag, kept = obj.etag, obj.ics == text
        self.session.commit()
        # No ETag when something was left out, so that the app fetches what was kept.
        return (204 if old else 201), ({"ETag": etag} if kept else {}), b""

    def delete(self, parts: list[str], headers: dict[str, str], _body: bytes) -> Reply:
        slug, name = self._place(parts)
        if not slug:
            raise DavProblem(403)
        if not name:
            store.delete_calendar(self.session, self.own(slug).cal)
            self.session.commit()
            return 204, {}, b""
        f, obj = self.open(slug, name)
        if obj is None:
            raise DavProblem(404)
        self._check(headers, obj.etag)
        self.before = obj.ics
        if not self.internal:  # deleted on a phone: TUDU's bin keeps it for 30 days, like its own
            self.session.add(_binned(f.cal.user_id, f.cal, obj))
        store.delete_object(self.session, f.cal, obj)
        self.session.commit()
        return 204, {}, b""

    # What PUT and DELETE replaced and put there, for the invitation emails.
    before = after = ""

    # ----- Reports -----

    def report(self, parts: list[str], body: ET.Element | None) -> Reply:
        if body is None:
            raise DavProblem(400)
        slug, name = self._place(parts) if parts and parts[0] == "calendars" and len(parts) > 1 else ("", "")
        if not slug or name:
            raise DavProblem(403, "supported-report")
        f = self.folder(slug)
        prop = body.find(_q(D, "prop"))
        data = prop.find(_q(C, "calendar-data")) if prop is not None else None

        def tell(item: Item) -> ET.Element:
            return self.response(self.item_href(f, item.name), self.item_props(f, item, data), prop)

        if body.tag == _q(C, "calendar-multiget"):
            out, here = [], [quote(p) for p in parts]
            root = self.base + "/" + "/".join(here) + "/"
            for el in body.findall(_q(D, "href")):
                href = (el.text or "").strip()
                path = unquote(urlsplit(href).path)
                item = f.get(self.session, path[len(unquote(root)):]) if path.startswith(unquote(root)) else None
                out.append(tell(item) if item else self.not_found(href))
            return self.multistatus(*out)
        if body.tag == _q(C, "calendar-query"):
            return self.multistatus(*(tell(i) for i in self.query(f, body.find(_q(C, "filter")))))
        if body.tag == _q(D, "sync-collection") and isinstance(f, CalendarFolder):
            new, gone = f.changed_since(self.session, (body.findtext(_q(D, "sync-token")) or "").strip())
            status, headers, xml = self.multistatus(
                *(tell(i) for i in new), *(self.not_found(self.item_href(f, n)) for n in gone),
                _el(_q(D, "sync-token"), text=f.stamp(self.session)),
            )
            return status, headers, xml
        raise DavProblem(403, "supported-report")

    def query(self, f: Folder, where: ET.Element | None) -> list[Item]:
        comp = where.find(_q(C, "comp-filter")) if where is not None else None  # VCALENDAR
        inner = comp.findall(_q(C, "comp-filter")) if comp is not None else []
        if not inner:
            return f.items(self.session)
        if any(c.get("name", "").upper() != "VEVENT" or c.find(_q(C, "is-not-defined")) is not None for c in inner):
            return []  # tasks: there are none
        ev = inner[0]
        span = ev.find(_q(C, "time-range"))
        texts = ev.findall(_q(C, "prop-filter"))
        if span is None:
            items = f.items(self.session)
        else:
            start, end = _range(span)
            items = f.items(self.session, start.date() if start else None, end.date() if end else None)
            # TUDU itself works out the repeats, so the days are close enough.
            if not self.internal:
                items = [i for i in items if _takes_place(i.ics, start, end)]
        return [i for i in items if all(_matches(i.ics, t) for t in texts)]


def _binned(user_id: int, cal: DavCalendar, obj: DavObject) -> CalendarTrash:
    from .calendar import start_of, title_of

    return CalendarTrash(
        user_id=user_id, href=store.object_url(cal, obj.name), calendar_url=store.calendar_url(cal),
        title=title_of(obj.ics)[:500], start=start_of(obj.ics), scope="all", ics=obj.ics,
    )


def _range(el: ET.Element) -> tuple[datetime | None, datetime | None]:
    def when(key: str) -> datetime | None:
        value = el.get(key)
        if not value:
            return None
        try:
            return datetime.strptime(value, "%Y%m%dT%H%M%SZ").replace(tzinfo=timezone.utc)
        except ValueError as e:
            raise DavProblem(403, "valid-filter") from e

    return when("start"), when("end")


# For a time range that is open at one end.
FAR_BACK, FAR_AHEAD = timedelta(days=365 * 100), timedelta(days=365 * 5)


def _between(ics: str, start: datetime | None, end: datetime | None) -> list:
    start = start or (end or utcnow()) - FAR_BACK
    end = end or max(start, utcnow()) + FAR_AHEAD
    return recurring_ical_events.of(icalendar.Calendar.from_ical(ics)).between(start, end)


def _takes_place(ics: str, start: datetime | None, end: datetime | None) -> bool:
    try:
        if start and not end:  # "from now on": enough that it isn't over, however far ahead it is
            first = next(iter(recurring_ical_events.of(icalendar.Calendar.from_ical(ics)).after(start)), None)
            return first is not None
        return bool(_between(ics, start, end))
    except Exception:
        return True  # rather one too many than an appointment that never shows up


def _expand(ics: str, start: datetime | None, end: datetime | None) -> str:
    """Every repeat in the time range written out as an appointment of its own, in UTC."""
    out = icalendar.Calendar()
    out.add("prodid", "-//TUDU//EN")
    out.add("version", "2.0")
    for ev in _between(ics, start, end):
        for key in ("RRULE", "RDATE", "EXDATE"):
            ev.pop(key, None)
        for key in ("DTSTART", "DTEND", "RECURRENCE-ID"):
            value = ev.get(key)
            if value is not None and isinstance(value.dt, datetime) and value.dt.tzinfo:
                ev.pop(key)
                ev.add(key.lower(), value.dt.astimezone(timezone.utc))
        out.add_component(ev)
    return out.to_ical().decode()


def _matches(ics: str, flt: ET.Element) -> bool:
    """A search on one property, such as the UID."""
    key = flt.get("name", "").upper()
    values = [str(ev.get(key)) for ev in icalendar.Calendar.from_ical(ics).walk("VEVENT") if ev.get(key) is not None]
    if flt.find(_q(C, "is-not-defined")) is not None:
        return not values
    text = flt.find(_q(C, "text-match"))
    if text is None:
        return bool(values)
    found = any((text.text or "").casefold() in v.casefold() for v in values)
    return found != (text.get("negate-condition") == "yes")


WRITES = {"PUT", "DELETE", "PROPPATCH", "MKCALENDAR", "MKCOL"}


def answer(
    user_id: int, method: str, path: str, headers: dict[str, str], body: bytes, base: str = "/dav", internal: bool = False,
) -> tuple[Reply, tuple[str, str] | None]:
    """Do one request (path is what follows /dav). Also returns an appointment before and after, if it changed."""
    # A change reads what is there first; nobody else may change it in between.
    with write_lock if method in WRITES else contextlib.nullcontext(), Session(db.engine) as session:
        user = session.get(User, user_id)
        if user is None:
            return (401, {}, b""), None
        dav = Dav(session, user, base, internal)
        try:
            reply = dav.handle(method, path, headers, body)
        except DavProblem as e:
            session.rollback()
            return _problem(e), None
        return reply, ((dav.before, dav.after) if dav.before or dav.after else None)


# ---------- From the inside: TUDU's own Calendar ----------


_recorder: ContextVar[list[tuple[str, str]] | None] = ContextVar("recorder", default=None)


@contextlib.contextmanager
def recording() -> Iterator[list[tuple[str, str]]]:
    """Collects the appointments that change inside the block, each as (before, after); "" is none.
    Only in TUDU's own calendars: other servers tell guests about changes themselves."""
    changes: list[tuple[str, str]] = []
    token = _recorder.set(changes)
    try:
        yield changes
    finally:
        _recorder.reset(token)


class LocalTransport(httpx.AsyncBaseTransport):
    """Lets TUDU's CalDAV client (calendar.py) reach the calendars in TUDU without a network."""

    def __init__(self, user_id: int) -> None:
        self.user_id = user_id

    async def handle_async_request(self, request: httpx.Request) -> httpx.Response:
        body = await request.aread()
        path = request.url.raw_path.decode("ascii").split("?")[0]
        if not path.startswith("/dav/"):
            return httpx.Response(404, request=request)
        headers = {k.lower(): v for k, v in request.headers.items()}
        (status, out, content), change = await asyncio.to_thread(
            answer, self.user_id, request.method, path[4:], headers, body, "/dav", True
        )
        if change and (log := _recorder.get()) is not None:
            log.append(change)
        return httpx.Response(status, headers=out, content=content, request=request)


# ---------- From the outside: phones and calendar programs ----------

# Easy to type on a phone: no letters that look like others.
_LETTERS = "abcdefghjkmnpqrstuvwxyz23456789"


def _plain(password: str) -> str:
    return re.sub(r"[\s-]", "", password).lower()


def new_password(session: Session, user: User, name: str) -> tuple[str, AuthToken]:
    """A password for one device: 20 letters and digits (99 bits), of which only a hash is kept."""
    raw = "".join(secrets.choice(_LETTERS) for _ in range(20))
    row = AuthToken(token=hash_key("dav:" + raw), user_id=user.id, kind="dav", name=name.strip())
    session.add(row)
    session.commit()
    session.refresh(row)
    return "-".join(raw[i:i + 5] for i in range(0, 20, 5)), row


def _login(header: str) -> int | None:
    """Whose calendar password this is."""
    kind, _, value = header.partition(" ")
    if kind.lower() != "basic":
        return None
    try:
        name, _, password = base64.b64decode(value.strip(), validate=True).decode("utf-8").partition(":")
    except (binascii.Error, UnicodeDecodeError):
        return None
    with Session(db.engine) as session:
        row = session.get(AuthToken, hash_key("dav:" + _plain(password)))
        user = session.get(User, row.user_id) if row is not None and row.kind == "dav" else None
        if user is None or user.username != clean_username(name):
            return None
        # Apps ask every few minutes, with many requests each time.
        if utcnow() - as_utc(row.last_used_at) > timedelta(minutes=10):
            row.last_used_at = utcnow()
            session.add(row)
            session.commit()
        return user.id


async def dav_app(scope, receive, send) -> None:
    """Everything under /dav."""
    if scope["type"] != "http":
        return
    request = Request(scope, receive)
    raw = (scope.get("raw_path") or quote(scope["path"]).encode()).decode("ascii").split("?")[0]
    base = scope.get("root_path", "") or "/dav"
    path = raw[len(base):] if raw.startswith(base) else raw.partition("/dav")[2]
    dav_headers = {"DAV": "1, 3, access-control, calendar-access, extended-mkcol", "Cache-Control": "no-store"}

    async def reply(status: int, headers: dict[str, str], content: bytes) -> None:
        await Response(content, status, {**dav_headers, **headers})(scope, receive, send)

    if request.method == "OPTIONS":
        return await reply(200, {"Allow": METHODS}, b"")
    user_id = await asyncio.to_thread(_login, request.headers.get("authorization", ""))
    if user_id is None:
        return await reply(
            401, {"WWW-Authenticate": 'Basic realm="TUDU calendars", charset="UTF-8"', "Content-Type": "text/plain; charset=utf-8"},
            b"Log in with your TUDU user name and a calendar password from Settings > Calendar.\n",
        )
    body = b""
    async for chunk in request.stream():
        body += chunk
        if len(body) > store.MAX_SIZE:
            return await reply(413, {}, b"")
    try:
        (status, headers, content), _ = await asyncio.to_thread(
            answer, user_id, request.method, path, dict(request.headers.items()), body, base
        )
    except Exception:
        log.exception("CalDAV %s %s failed", request.method, path)
        status, headers, content = 500, {}, b""
    await reply(status, headers, content)
