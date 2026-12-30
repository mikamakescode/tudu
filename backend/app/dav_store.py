"""Calendars kept in TUDU's own database.

Each appointment is stored as the iCalendar text an app sent, unchanged, so nothing that one
app writes and another doesn't know gets lost. dav.py gives apps (and TUDU itself) access to it.
"""

from __future__ import annotations

import hashlib
import re
import threading
import uuid
from datetime import date, datetime, timedelta, timezone
from urllib.parse import quote, unquote, urlsplit

import icalendar
from sqlalchemy import delete, func, or_
from sqlmodel import Session, col, select

from .i18n import tr
from .models import CalendarShare, DavCalendar, DavGone, DavObject, EventShare, User

# Where TUDU itself finds these calendars. Nothing is sent to this address (".invalid" exists
# nowhere): LocalTransport in dav.py answers it. It stays the same whatever address TUDU has.
LOCAL = "http://tudu.invalid/dav/"

# One change at a time, so that "is it still the version I saw?" and the change itself can't be split.
write_lock = threading.RLock()

MAX_SIZE = 10 * 1024 * 1024
_CONTROL = re.compile(r"[\x00-\x08\x0b\x0c\x0e-\x1f\ufffe\uffff]")
# Names of other collections in a person's calendar folder (see dav.py).
RESERVED = re.compile(r"^(shared-\d+|invitations)$")


class DavProblem(Exception):
    """A request that can't be done: the HTTP status, and the CalDAV name of what was wrong."""

    def __init__(self, status: int, condition: str = "", text: str = "") -> None:
        super().__init__(text or condition or str(status))
        self.status, self.condition, self.text = status, condition, text


def calendar_url(cal: DavCalendar) -> str:
    return f"{LOCAL}calendars/{cal.user_id}/{quote(cal.slug, safe='')}/"


def object_url(cal: DavCalendar, name: str) -> str:
    return calendar_url(cal) + quote(name, safe="")


def is_local(url: str) -> bool:
    return url.startswith(LOCAL)


def split_url(url: str) -> tuple[int, str, str] | None:
    """(person, calendar's slug, appointment's name or "") of a local address."""
    parts = urlsplit(url).path.split("/")
    # /dav/calendars/<person>/<slug>/<name>
    if not is_local(url) or len(parts) != 6 or parts[2] != "calendars" or not parts[3].isdigit():
        return None
    return int(parts[3]), unquote(parts[4]), unquote(parts[5])


def find_calendar(session: Session, user_id: int, slug: str) -> DavCalendar | None:
    return session.exec(select(DavCalendar).where(DavCalendar.user_id == user_id, DavCalendar.slug == slug)).first()


def calendars(session: Session, user_id: int) -> list[DavCalendar]:
    """A person's calendars. Everyone has at least one: the first is made when it is first needed."""
    query = select(DavCalendar).where(DavCalendar.user_id == user_id).order_by(col(DavCalendar.position), col(DavCalendar.id))
    found = session.exec(query).all()
    if not found:
        with write_lock:
            found = session.exec(query).all()
            if not found:
                make_calendar(session, user_id, "personal", tr("Personal"), "#0082c9")
                session.commit()
                found = session.exec(query).all()
    return list(found)


def state(session: Session, user_id: int) -> tuple:
    """Changes whenever anything in the person's calendars does."""
    user = session.get(User, user_id)
    rows = session.exec(
        select(DavCalendar.id, DavCalendar.seq, DavCalendar.name, DavCalendar.color, DavCalendar.position)
        .where(DavCalendar.user_id == user_id).order_by(col(DavCalendar.id))
    ).all()
    return (user.email if user else "", *(tuple(r) for r in rows))


# The functions below don't commit, so that several changes can be made as one.


def make_calendar(session: Session, user_id: int, slug: str, name: str, color: str) -> DavCalendar:
    if not slug or len(slug) > 200 or "/" in slug or RESERVED.match(slug):
        raise DavProblem(403, "calendar-collection-location-ok")
    if find_calendar(session, user_id, slug) is not None:
        raise DavProblem(405, "resource-must-be-null")
    last = session.exec(select(func.max(DavCalendar.position)).where(DavCalendar.user_id == user_id)).one()
    cal = DavCalendar(user_id=user_id, slug=slug, name=name[:200] or slug, color=color, position=(last or 0) + 1)
    session.add(cal)
    session.flush()
    return cal


def new_slug(name: str) -> str:
    return (re.sub(r"[^a-z0-9]+", "-", name.lower()).strip("-")[:40] or "calendar") + "-" + uuid.uuid4().hex[:6]


def delete_calendar(session: Session, cal: DavCalendar) -> None:
    url = calendar_url(cal)
    for share in (CalendarShare, EventShare):
        session.exec(delete(share).where(col(share.owner_id) == cal.user_id, col(share.calendar_url) == url))
    session.exec(delete(DavObject).where(col(DavObject.calendar_id) == cal.id))
    session.exec(delete(DavGone).where(col(DavGone.calendar_id) == cal.id))
    session.delete(cal)


def find_object(session: Session, cal: DavCalendar, name: str) -> DavObject | None:
    return session.exec(select(DavObject).where(DavObject.calendar_id == cal.id, DavObject.name == name)).first()


def _next(session: Session, cal: DavCalendar) -> int:
    cal.seq += 1
    session.add(cal)
    return cal.seq


def _utc_day(value: date | datetime) -> date:
    if isinstance(value, datetime):
        return (value.astimezone(timezone.utc) if value.tzinfo else value).date()
    return value


def _days(events: list) -> tuple[date | None, date | None]:
    """The first and last day an appointment can take place on, a day wide for time zones."""
    first: date | None = date.max
    last: date | None = date.min
    try:
        for ev in events:
            start = ev["DTSTART"].dt
            if ev.get("DTEND") is not None:
                end = ev["DTEND"].dt
            elif ev.get("DURATION") is not None:
                end = start + ev["DURATION"].dt
            else:
                end = start
            begins, ends = _utc_day(start), _utc_day(end)
            first = min(first, begins)
            rule = ev.get("RRULE")
            if ev.get("RDATE") is not None or isinstance(rule, list):
                return None, None
            if rule is not None:
                until = rule.get("UNTIL")
                last = None if not until or last is None else max(last, _utc_day(until[0]) + (ends - begins))
            if last is not None:
                last = max(last, ends)
        return first - timedelta(days=2), None if last is None else last + timedelta(days=2)
    except (OverflowError, TypeError, AttributeError, KeyError):
        return None, None  # always looked at


def read(ics: str) -> tuple[str, str, list]:
    """Check an appointment an app sends: (the text to keep, its UID, its events)."""
    if len(ics) > MAX_SIZE:
        raise DavProblem(403, "max-resource-size")
    ics = _CONTROL.sub("", ics)
    try:
        cal = icalendar.Calendar.from_ical(ics)
        events = [c for c in cal.subcomponents if c.name == "VEVENT"]
        others = [c.name for c in cal.subcomponents if c.name in ("VTODO", "VJOURNAL", "VFREEBUSY")]
        if cal.name != "VCALENDAR":
            raise ValueError(tr("not a calendar"))
        for ev in events:
            if ev["DTSTART"].dt is None:
                raise ValueError(tr("no start"))
    except Exception as e:  # the reader has many ways to say that a file is broken
        raise DavProblem(403, "valid-calendar-data", tr("That is not an appointment TUDU can read.")) from e
    if others or not events:
        raise DavProblem(403, "supported-calendar-component", tr("Only appointments can be kept here, not tasks or notes."))
    uids = {str(ev.get("UID", "")).strip() for ev in events}
    if len(uids) != 1 or "" in uids:
        raise DavProblem(403, "valid-calendar-object-resource", tr("An appointment needs one UID."))
    return ics, uids.pop()[:1000], events


def put_object(session: Session, cal: DavCalendar, name: str, ics: str) -> DavObject:
    """Save an appointment, new or changed, under this name."""
    if not name or len(name) > 400 or "/" in name:
        raise DavProblem(403, text=tr("That address can't be used."))
    ics, uid, events = read(ics)
    same = session.exec(select(DavObject).where(
        DavObject.calendar_id == cal.id, DavObject.uid == uid, DavObject.name != name,
    )).first()
    if same is not None:
        raise DavProblem(409, "no-uid-conflict", object_url(cal, same.name))
    obj = find_object(session, cal, name) or DavObject(calendar_id=cal.id, name=name, uid=uid, ics="", etag="", seq=0)
    obj.uid, obj.ics = uid, ics
    obj.etag = '"' + hashlib.sha256(ics.encode()).hexdigest()[:32] + '"'
    obj.first_day, obj.last_day = _days(events)
    obj.seq = _next(session, cal)
    session.add(obj)
    session.exec(delete(DavGone).where(col(DavGone.calendar_id) == cal.id, col(DavGone.name) == name))
    session.flush()
    return obj


def delete_object(session: Session, cal: DavCalendar, obj: DavObject) -> None:
    session.add(DavGone(calendar_id=cal.id, name=obj.name, uid=obj.uid, seq=_next(session, cal)))
    session.delete(obj)
    session.flush()


def objects(session: Session, cal: DavCalendar, start: date | None = None, end: date | None = None) -> list[DavObject]:
    """The appointments that may take place between two days (or all)."""
    query = select(DavObject).where(DavObject.calendar_id == cal.id)
    if end is not None:
        query = query.where(or_(col(DavObject.first_day) == None, col(DavObject.first_day) <= end))  # noqa: E711
    if start is not None:
        query = query.where(or_(col(DavObject.last_day) == None, col(DavObject.last_day) >= start))  # noqa: E711
    return list(session.exec(query.order_by(col(DavObject.id))).all())


def changes(session: Session, cal: DavCalendar, since: int) -> tuple[list[DavObject], list[str]]:
    """What was added or changed after a number, and the names of what was deleted."""
    new = session.exec(select(DavObject).where(DavObject.calendar_id == cal.id, DavObject.seq > since)).all()
    gone = session.exec(select(DavGone.name).where(DavGone.calendar_id == cal.id, DavGone.seq > since)).all()
    return list(new), list(gone)


def forget_user_calendars(session: Session, user_id: int) -> None:
    for cal in session.exec(select(DavCalendar).where(DavCalendar.user_id == user_id)).all():
        delete_calendar(session, cal)
    session.flush()
