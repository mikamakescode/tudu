"""The page where someone invited to an appointment by email says whether they are coming.

Each guest gets a link of their own, in the invitation email (invite_mail.py) or copied by hand,
so the page needs no name and no login. The answer is written into the appointment itself, as the
guest's PARTSTAT, which is where every calendar app looks for it.

Only for calendars that live in TUDU. A link stops working some time after the appointment is over,
and at once when the appointment is deleted or the guest is no longer invited.
"""

from datetime import date, timedelta
from typing import Literal

import icalendar
from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel, Field
from sqlmodel import Session, select

from . import dav_store as store
from . import push
from .auth import require_auth
from .calendar import ANSWERS, _address, _as_list
from .db import get_session
from .i18n import tr
from .invite_mail import _guests, _line, _when
from .models import DavCalendar, DavObject, EventGuest, PublicLink, User, as_utc, utcnow
from .public_links import OpenPage, drop_link, make_link, open_page, read_link, show, visitor

KIND = "event"
# Days that a link keeps working: after the appointment, and after the appointment is gone (it can come back from the bin).
AFTER, MISSING = 30, 60
PARTSTAT = {answer: name for name, answer in ANSWERS.items()}

event_open_api = APIRouter(prefix="/api/open")
guest_link_api = APIRouter(prefix="/api/calendar", dependencies=[Depends(require_auth)])


def _find(session: Session, user_id: int, uid: str, email: str) -> tuple[DavCalendar, DavObject, icalendar.Calendar] | None:
    """The appointment, wherever in this person's calendars it is now, if the guest is still invited."""
    rows = session.exec(
        select(DavCalendar, DavObject).where(DavObject.calendar_id == DavCalendar.id, DavCalendar.user_id == user_id, DavObject.uid == uid)
    ).all()
    for cal, obj in rows:
        parsed = icalendar.Calendar.from_ical(obj.ics)
        if _invited(parsed, email):
            return cal, obj, parsed
    return None


def _invited(cal: icalendar.Calendar, email: str) -> list[tuple[icalendar.Event, icalendar.vCalAddress]]:
    """Where the guest is on the list: the appointment, and any repeats that were changed on their own."""
    found = [(ev, a) for ev in cal.walk("VEVENT") for a in _as_list(ev.get("ATTENDEE")) if _address(a) == email]
    return sorted(found, key=lambda x: x[0].get("RECURRENCE-ID") is not None)


def _days_ago(day: date | None) -> int:
    """How many days ago something ended, from the last day dav_store keeps (which is two days wide)."""
    return -1 if day is None else (utcnow().date() - (day - timedelta(days=2))).days


def _tidy(session: Session, user_id: int) -> None:
    """Drop the links that stopped working. Doesn't commit."""
    for g in session.exec(select(EventGuest).where(EventGuest.user_id == user_id)).all():
        found = _find(session, user_id, g.uid, g.email)
        if (utcnow() - as_utc(g.created_at)).days > MISSING if found is None else _days_ago(found[1].last_day) > AFTER:
            drop_link(session, KIND, g.id)
            session.delete(g)


def guest_link(session: Session, user_id: int, uid: str, email: str) -> str:
    """This guest's own link to this appointment; the same one each time. Doesn't commit."""
    guest = session.exec(select(EventGuest).where(EventGuest.user_id == user_id, EventGuest.uid == uid, EventGuest.email == email)).first()
    if guest is None:
        _tidy(session, user_id)
        guest = EventGuest(user_id=user_id, uid=uid, email=email)
        session.add(guest)
        session.flush()
    return read_link(make_link(session, user_id, KIND, guest.id)).url


@open_page(KIND)
def event_page(session: Session, link: PublicLink, _key: str | None) -> OpenPage | None:
    guest = session.get(EventGuest, link.target_id)
    found = _find(session, guest.user_id, guest.uid, guest.email) if guest else None
    if found is None or _days_ago(found[1].last_day) > AFTER:
        return None
    _, obj, cal = found
    ev, me = _invited(cal, guest.email)[0]
    host = session.get(User, guest.user_id)
    name = str(getattr(ev.get("ORGANIZER"), "params", {}).get("CN", "")).strip()
    title, when = _line(ev.get("SUMMARY", "")) or tr("Appointment"), _when(ev)
    # What the invitation email says too, and no more: not who else is invited.
    data = {
        "title": title,
        "icon": str(ev.get("X-TUDU-ICON", "")).strip(),
        # "admin" is a role, not somebody's name.
        "host": name if name not in ("", "admin") else host.username if host.username != "admin" else "",
        "when": when,
        "repeats": ev.get("RRULE") is not None,
        "place": _line(ev.get("LOCATION", "")),
        "text": str(ev.get("DESCRIPTION", "")).strip(),
        "cancelled": str(ev.get("STATUS", "")).upper() == "CANCELLED",
        "over": _days_ago(obj.last_day) > 0,
        "answer": ANSWERS.get(str(me.params.get("PARTSTAT", "")).upper(), ""),
    }
    return OpenPage(title=title, description=when, data=data)


class GuestAnswer(BaseModel):
    answer: Literal["yes", "no", "maybe"]


@event_open_api.post("/{token}/coming")
def coming(body: GuestAnswer, link: PublicLink = Depends(visitor(KIND)), session: Session = Depends(get_session)):
    """Say whether this guest is coming (to all its repeats)."""
    page = show(session, link)["data"]
    if page["cancelled"] or page["over"]:
        raise HTTPException(409, tr("This has been cancelled.") if page["cancelled"] else tr("This is already over."))
    guest = session.get(EventGuest, link.target_id)
    user_id, email, uid = guest.user_id, guest.email, guest.uid
    with store.write_lock:
        session.expire_all()  # it may have changed while waiting
        found = _find(session, user_id, uid, email)
        if found is None:
            raise HTTPException(404, tr("You are no longer invited to this."))
        cal, obj, parsed = found
        for _, me in _invited(parsed, email):
            me.params["PARTSTAT"] = PARTSTAT[body.answer]
            me.params.pop("RSVP", None)
        store.put_object(session, cal, obj.name, parsed.to_ical().decode())
        session.commit()
    if page["answer"] != body.answer:
        def said() -> str:
            return {"yes": tr("{name} is going.", name=email), "no": tr("{name} is not going.", name=email), "maybe": tr("{name} may be going.", name=email)}[body.answer]

        push.send_to(session, user_id, lambda: {
            "title": page["title"], "body": said(), "tag": f"event-guest-{link.target_id}", "url": "#/calendar",
        })
    return show(session, link)


class GuestRef(BaseModel):
    href: str = Field(max_length=2000)
    email: str = Field(max_length=200)


@guest_link_api.post("/guest-link")
def copy_link(body: GuestRef, user: User = Depends(require_auth), session: Session = Depends(get_session)):
    """A guest's own link to answer, to send them in another way than by email."""
    where = store.split_url(body.href)
    cal = store.find_calendar(session, user.id, where[1]) if where and where[0] == user.id else None
    obj = store.find_object(session, cal, where[2]) if cal else None
    email = body.email.strip().lower()
    if obj is None or email not in _guests(icalendar.Calendar.from_ical(obj.ics), user.email):
        raise HTTPException(404, tr("That guest isn't on the list of one of your appointments"))
    url = guest_link(session, user.id, obj.uid, email)
    session.commit()
    return {"url": url}
