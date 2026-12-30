import asyncio
import re
from dataclasses import replace
from datetime import date, timedelta, timezone
from urllib.parse import unquote, urlsplit

import icalendar
from fastapi import APIRouter, BackgroundTasks, Depends, HTTPException, Response, status
from typing import Literal

from pydantic import BaseModel, Field, field_validator

from sqlmodel import Session, col, delete, select

from . import dav_store, db, invite_mail, push
from .auth import require_auth
from .calendar import (
    CalDAVClient,
    Calendar,
    CalendarError,
    EventInput,
    feed_address,
    feed_events,
    fetch_feed,
    sort_events,
    title_of,
)
from .config import settings
from .event_props import zone_ok
from .dav import LocalTransport, is_private, recording
from .db import get_session
from .i18n import tr
from .models import (
    CalendarFeed,
    CalendarFeedCreate,
    CalendarFeedRead,
    CalendarSettings,
    CalendarSettingsRead,
    CalendarShare,
    CalendarShareCreate,
    CalendarShareRead,
    CalendarTrash,
    EventShare,
    User,
    utcnow,
)

calendar_api = APIRouter(prefix="/api/calendar", dependencies=[Depends(require_auth)])

# One client per calendar login, so their caches are kept between requests.
_clients: dict[tuple, CalDAVClient] = {}


def _split(names: str) -> list[str]:
    return [c.strip() for c in names.split(",") if c.strip()]


def connected_login(user: User) -> tuple[str, str, str, list[str], bool] | None:
    """(address, user, password, calendar names, from .env) of the other calendar server this person connected, or None."""
    if user.caldav_url and user.caldav_user and user.caldav_password:
        return user.caldav_url, user.caldav_user, user.caldav_password, _split(user.caldav_calendars), False
    if user.is_owner and settings.caldav_url and settings.caldav_user and settings.caldav_password:
        return settings.caldav_url, settings.caldav_user, settings.caldav_password, settings.caldav_calendars, True
    return None


def lives_here(user: User) -> bool:
    """Whether this person's calendars are the ones in TUDU itself."""
    return user.calendar_here or connected_login(user) is None


def _own_client(user_id: int) -> CalDAVClient:
    def stamp() -> tuple:
        with Session(db.engine) as session:
            return dav_store.state(session, user_id)

    return CalDAVClient(dav_store.LOCAL, "", "", transport=LocalTransport(user_id), stamp=stamp)


def get_calendar(user: User = Depends(require_auth)) -> CalDAVClient:
    """This person's calendars: TUDU's own, or those on the server they connected."""
    if lives_here(user):
        key: tuple = (str(db.engine.url), user.id)
        if key not in _clients:
            _clients[key] = _own_client(user.id)
        return _clients[key]
    url, name, password, names, _ = connected_login(user)
    key = (url, name, password, tuple(names))
    if key not in _clients:
        _clients[key] = CalDAVClient(url, name, password, names)
    return _clients[key]


def _settings_read(user: User) -> CalendarSettingsRead:
    cfg = connected_login(user)
    from_server = cfg is not None and cfg[4]
    here = lives_here(user)
    if from_server:
        return CalendarSettingsRead(
            url=settings.caldav_url, username=settings.caldav_user, has_password=True,
            calendars=", ".join(settings.caldav_calendars), from_server=True, here=here,
        )
    return CalendarSettingsRead(
        url=user.caldav_url, username=user.caldav_user, has_password=bool(user.caldav_password),
        calendars=user.caldav_calendars, from_server=False, here=here,
    )


@calendar_api.get("/settings", response_model=CalendarSettingsRead)
def get_settings(user: User = Depends(require_auth)):
    return _settings_read(user)


@calendar_api.put("/settings", response_model=CalendarSettingsRead)
def put_settings(body: CalendarSettings, user: User = Depends(require_auth), session: Session = Depends(get_session)):
    """Use the calendars on another server, such as Nextcloud. Send an empty address to forget it,
    and go back to the ones in TUDU."""
    user = session.get(User, user.id)
    user.caldav_url = body.url.strip()
    user.caldav_user = body.username.strip()
    user.caldav_calendars = ", ".join(_split(body.calendars))
    if body.password is not None:
        user.caldav_password = body.password
    # Saving a login means wanting to use it; the calendars in TUDU stay, out of sight.
    user.calendar_here = False
    if not user.caldav_url:
        user.caldav_user = user.caldav_password = user.caldav_calendars = ""
    session.add(user)
    session.commit()
    session.refresh(user)
    return _settings_read(user)


def client_for(user: User) -> CalDAVClient:
    return get_calendar(user)


def _feed_calendar(feed: CalendarFeed) -> Calendar:
    url = feed_address(feed.url)
    return Calendar(name=feed.name, url=url, color=feed.color, writable=False, source="subscribed", feed_url=url)


async def _shared_with(user: User, session: Session) -> list[tuple[CalendarShare, User, CalDAVClient, Calendar]]:
    """Calendars other people share with this person, with the owner's client to read them."""
    out = []
    shares = session.exec(select(CalendarShare).where(CalendarShare.with_user_id == user.id)).all()
    for share in shares:
        owner = session.get(User, share.owner_id)
        client = client_for(owner) if owner else None
        if client is None:
            continue
        try:
            cals = await client.calendars()
        except CalendarError:
            continue
        cal = next((c for c in cals if c.url == share.calendar_url and c.source == "own"), None)
        if cal is not None:
            out.append((share, owner, client, cal))
    return out


def _shared_info(share: CalendarShare, owner: User, cal: Calendar) -> dict:
    return {
        "name": cal.name, "url": cal.url, "color": cal.color, "writable": share.can_edit and cal.writable,
        "source": "shared", "owner": owner.username,
    }


async def _keeper(session: Session, user: User, cal: CalDAVClient, url: str) -> tuple[User, CalDAVClient]:
    """Whose calendar an address (of a calendar or an appointment) is in: this person's own, or one that
    someone shared with them to change. Changes are made with the owner's client."""
    def inside(home: str) -> bool:
        home = home.rstrip("/") + "/"
        if not (url.rstrip("/") + "/").startswith(home):
            return False
        # One name and nothing cleverer, so that this can't lead to the owner's other calendars.
        name = unquote(url[len(home):]).rstrip("/")
        return name not in (".", "..") and not re.search(r"[/\\?#]", name)

    for share in session.exec(select(CalendarShare).where(
        CalendarShare.with_user_id == user.id, CalendarShare.can_edit == True,  # noqa: E712
    )).all():
        owner = session.get(User, share.owner_id)
        if owner is None or not inside(share.calendar_url):
            continue
        try:  # two accounts can use the same calendar on another server
            if any(url.startswith(c.url) for c in await cal.calendars() if c.source == "own"):
                return user, cal
        except CalendarError:
            pass
        return owner, client_for(owner)
    return user, cal


async def _check_open(client: CalDAVClient, href: str) -> None:
    """Private appointments in someone else's calendar can't be changed: they only show as busy."""
    ics, _ = await client.snapshot(href)
    if ics and is_private(ics):
        raise HTTPException(status.HTTP_403_FORBIDDEN, tr("That appointment is private, so only its owner can change it."))


def _for_owner(data: EventInput) -> EventInput:
    """A change by someone else leaves the owner's guests, reminders, privacy and project as they are."""
    return replace(data, attendees=None, optional_guests=None, alarms=None, private=None, project_id=None)


# What other people may see of a private appointment in a calendar shared with them.
_PRIVATE_KEEP = {
    "id", "href", "etag", "uid", "recurring", "occurrence", "calendar", "calendar_url", "source", "owner",
    "writable", "color", "start", "end", "all_day", "status", "private", "tz", "travel_before", "travel_after",
}


def hide_private(e: dict) -> dict:
    """A private appointment shows only as busy time to the people a calendar is shared with."""
    if not e.get("private"):
        return e
    out = {k: v for k, v in e.items() if k in _PRIVATE_KEEP}
    out.update(title=tr("Busy"), location="", description="", attendees=[], organizer="", categories=[], alarms=[])
    return out


# Appointments people here are invited to show up as a calendar of their own, so they can be hidden like one.
SHARED_EVENTS = Calendar(name="Invitations", url="tudu:invitations", color="#7a6bb0", writable=False, source="events")


def _same_place(href: str) -> str:
    """An appointment's address in one spelling (servers differ in what they write as %40)."""
    return unquote(href)


def _event_shares(session: Session, *where) -> list[EventShare]:
    """Shared appointments, leaving out the ones in their owner's bin (putting those back shares them again)."""
    rows = session.exec(select(EventShare).where(*where).order_by(EventShare.id)).all()
    owners = {r.owner_id for r in rows}
    gone = set(session.exec(
        select(CalendarTrash.user_id, CalendarTrash.href).where(col(CalendarTrash.user_id).in_(owners), CalendarTrash.scope == "all")
    ).all()) if owners else set()
    return [r for r in rows if (r.owner_id, r.href) not in gone]


def _invited(session: Session, user: User) -> list[EventShare]:
    return _event_shares(session, EventShare.with_user_id == user.id, EventShare.hidden == False)  # noqa: E712


async def _events_shared_with(user: User, session: Session, start: date, end: date) -> list[dict]:
    """The appointments other people here invited this person to, read from the owners' calendars."""
    groups: dict[tuple[int, str], list[EventShare]] = {}
    for share in _invited(session, user):
        groups.setdefault((share.owner_id, share.calendar_url), []).append(share)

    async def one(owner: User, calendar_url: str, shares: list[EventShare]) -> list[dict]:
        client = client_for(owner)
        try:
            events = await client.events_at(calendar_url, [s.href for s in shares], start, end)
        except CalendarError:
            return []  # the owner's calendar is unreachable: show the rest
        by_place = {_same_place(s.href): s for s in shares}
        return [
            {
                **e, "source": "shared", "owner": owner.username, "writable": False, "share_id": share.id, "my_answer": share.answer,
                "calendar": SHARED_EVENTS.name, "calendar_url": SHARED_EVENTS.url, "color": SHARED_EVENTS.color,
                "project_id": None,  # one of the owner's projects
            }
            for e in events
            if (share := by_place.get(_same_place(e["href"]))) is not None
        ]

    owners = {owner_id: session.get(User, owner_id) for owner_id, _ in groups}
    lists = await asyncio.gather(*(one(owners[o], url, shares) for (o, url), shares in groups.items() if owners[o]))
    return [e for lst in lists for e in lst]


def _merge_shared(events: list[dict], shared: list[dict]) -> list[dict]:
    """Add appointments shared one by one to the rest, without showing any of them twice."""
    by_id = {e["id"]: e for e in events}
    # Someone also invited by email has the appointment in their own calendar already.
    mine = {(e["uid"], e["start"]) for e in events if e["source"] == "own" and e["uid"]}
    for e in shared:
        if (e["uid"], e["start"]) not in mine:
            # In a calendar shared with them as well: the invitation is the one they can answer,
            # and shows all of a private appointment instead of "Busy". One they can change stays so.
            there = by_id.get(e["id"])
            by_id[e["id"]] = {**there, "share_id": e["share_id"], "my_answer": e["my_answer"]} if there and there["writable"] else e
    return list(by_id.values())


def _fail(e: CalendarError):
    return HTTPException(status.HTTP_502_BAD_GATEWAY, str(e))


class Alarm(BaseModel):
    kind: Literal["remind", "prep", "leave"] = "remind"
    minutes: int = Field(ge=0, le=60 * 24 * 90)
    note: str = Field(default="", max_length=200)


class Attachment(BaseModel):
    url: str = Field(max_length=2000)
    name: str = Field(default="", max_length=200)


class EventBody(BaseModel):
    title: str = Field(max_length=500)
    start: str
    end: str
    all_day: bool = False
    location: str = Field(default="", max_length=1000)
    description: str = Field(default="", max_length=20000)
    timezone: str | None = None
    # Email addresses to invite; left out keeps the guest list as it is.
    attendees: list[str] | None = Field(default=None, max_length=100)
    optional_guests: list[str] | None = Field(default=None, max_length=100)
    # Optional extras; left out keeps what the appointment has. See event_props.py.
    rrule: str | None = Field(default=None, max_length=500)
    alarms: list[Alarm] | None = Field(default=None, max_length=20)
    status: Literal["confirmed", "tentative", "cancelled", "done"] | None = None
    priority: int | None = Field(default=None, ge=0, le=3)
    private: bool | None = None
    color: str | None = Field(default=None, max_length=30)
    categories: list[str] | None = Field(default=None, max_length=30)
    url: str | None = Field(default=None, max_length=2000)
    meeting: str | None = Field(default=None, max_length=2000)
    icon: str | None = Field(default=None, max_length=32)
    travel_before: int | None = Field(default=None, ge=0, le=24 * 60)
    travel_after: int | None = Field(default=None, ge=0, le=24 * 60)
    project_id: int | None = Field(default=None, ge=0)
    attachments: list[Attachment] | None = Field(default=None, max_length=30)

    @field_validator("timezone")
    @classmethod
    def _zone(cls, v: str | None) -> str | None:
        if v and not zone_ok(v):
            raise ValueError(tr("Unknown time zone"))
        return v

    def input(self) -> EventInput:
        fields = set(EventInput.__dataclass_fields__)
        values = {k: getattr(self, k) for k in fields if hasattr(self, k)}
        for k in ("alarms", "attachments"):
            if values.get(k) is not None:
                values[k] = [x.model_dump() for x in values[k]]
        return EventInput(**values)


class NewEvent(EventBody):
    calendar_url: str
    # Accounts here that can see it, by id.
    share_with: list[int] = Field(default_factory=list, max_length=200)


class EventRef(BaseModel):
    href: str
    etag: str = ""
    occurrence: str | None = None
    only_this: bool = False
    # This repeat and every one after it.
    following: bool = False


class EventChange(EventBody, EventRef):
    # Set to another calendar's address to move the appointment there.
    calendar_url: str | None = None


@calendar_api.get("")
async def status_(
    user: User = Depends(require_auth),
    session: Session = Depends(get_session),
    cal: CalDAVClient = Depends(get_calendar),
):
    """Every calendar this person sees: their own, ones shared with them, and subscriptions.

    "configured" and "own" are always true since everyone has calendars in TUDU; older apps ask.
    "email" is the address invitations are sent in the name of, and "guest_mail" who emails them:
    "tudu", the "server" that was connected, or nobody ("").
    """
    calendars: list[dict] = []
    error = ""
    try:
        calendars = [c.info() for c in await cal.calendars()]
    except CalendarError as e:
        error = str(e)
    calendars += [_shared_info(share, owner, c) for share, owner, _, c in await _shared_with(user, session)]
    feeds = session.exec(select(CalendarFeed).where(CalendarFeed.user_id == user.id)).all()
    calendars += [_feed_calendar(f).info() for f in feeds]
    if _invited(session, user):
        calendars.append(SHARED_EVENTS.info())
    return {
        "configured": True,
        "own": True,
        "email": cal.email,
        "guest_mail": "server" if not cal.local else "tudu" if settings.smtp_host else "",
        # Guests can answer on a page of their own (event_guests.py).
        "guest_links": cal.local,
        "calendars": calendars,
        "error": error,
    }


@calendar_api.get("/events")
async def list_events(
    start: date,
    end: date,
    user: User = Depends(require_auth),
    session: Session = Depends(get_session),
    cal: CalDAVClient = Depends(get_calendar),
):
    if end < start or end - start > timedelta(days=372):
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, tr("Pick a range of at most a year"))
    shared = await _shared_with(user, session)
    feeds = session.exec(select(CalendarFeed).where(CalendarFeed.user_id == user.id)).all()
    shared_by_me: dict[str, list[dict]] = {}
    for share in session.exec(select(EventShare).where(EventShare.owner_id == user.id).order_by(EventShare.id)).all():
        shared_by_me.setdefault(_same_place(share.href), []).append(_guest(session, share))

    async def own() -> list[dict]:
        events = await cal.events(start, end)
        # Copies: the client keeps its list for the next request.
        return [{**e, "shared_with": shared_by_me[at]} if (at := _same_place(e["href"])) in shared_by_me else e for e in events]

    async def one_shared(share: CalendarShare, owner: User, client: CalDAVClient, c: Calendar) -> list[dict]:
        try:
            _, events = await client.calendar_events(c.url, start, end)
        except CalendarError:
            return []  # the owner's calendar is unreachable: show the rest
        can = share.can_edit and c.writable
        return [
            hide_private({**e, "source": "shared", "owner": owner.username, "writable": can and not e.get("private"), "project_id": None})
            for e in events
        ]

    async def one_feed(f: CalendarFeed) -> list[dict]:
        try:
            return await feed_events(_feed_calendar(f), start, end)
        except CalendarError:
            return []

    try:
        extra, *lists = await asyncio.gather(
            _events_shared_with(user, session, start, end),
            own(),
            *(one_shared(*s) for s in shared),
            *(one_feed(f) for f in feeds),
        )
    except CalendarError as e:
        raise _fail(e)
    return sort_events(_merge_shared([e for lst in lists for e in lst], extra))


# ---------- Sharing calendars with other TUDU users ----------


@calendar_api.get("/people")
def people(user: User = Depends(require_auth), session: Session = Depends(get_session)):
    """The other people on this TUDU server, to share a calendar with."""
    others = session.exec(select(User).where(User.id != user.id).order_by(User.username)).all()
    return [{"id": u.id, "username": u.username} for u in others]


def _person(session: Session, user_id: int) -> dict:
    u = session.get(User, user_id)
    return {"id": user_id, "username": u.username if u else ""}


def _guest(session: Session, share: EventShare) -> dict:
    return {**_person(session, share.with_user_id), "answer": share.answer}


def _wanted(session: Session, user: User, user_ids: list[int]) -> set[int]:
    """The accounts to share with, or 404 when one doesn't exist."""
    wanted = set(user_ids) - {user.id}
    if set(session.exec(select(User.id).where(col(User.id).in_(wanted)))) != wanted:
        raise HTTPException(status.HTTP_404_NOT_FOUND, tr("That person was not found"))
    return wanted


def _share_read(share: CalendarShare, session: Session) -> CalendarShareRead:
    other = session.get(User, share.with_user_id)
    return CalendarShareRead(
        id=share.id, calendar_url=share.calendar_url, calendar_name=share.calendar_name,
        with_user_id=share.with_user_id, with_username=other.username if other else "", can_edit=share.can_edit,
    )


@calendar_api.get("/shares", response_model=list[CalendarShareRead])
def list_shares(user: User = Depends(require_auth), session: Session = Depends(get_session)):
    """Who can see which of this person's calendars."""
    rows = session.exec(select(CalendarShare).where(CalendarShare.owner_id == user.id).order_by(CalendarShare.id)).all()
    return [_share_read(r, session) for r in rows]


@calendar_api.post("/shares", response_model=CalendarShareRead, status_code=201)
async def add_share(
    body: CalendarShareCreate,
    user: User = Depends(require_auth),
    session: Session = Depends(get_session),
    cal: CalDAVClient = Depends(get_calendar),
):
    other = session.get(User, body.with_user_id)
    if other is None or other.id == user.id:
        raise HTTPException(status.HTTP_404_NOT_FOUND, tr("That person was not found"))
    try:
        cals = await cal.calendars()
    except CalendarError as e:
        raise _fail(e)
    mine = next((c for c in cals if c.url == body.calendar_url and c.source == "own"), None)
    if mine is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, tr("Only your own calendars can be shared"))
    existing = session.exec(select(CalendarShare).where(
        CalendarShare.owner_id == user.id, CalendarShare.with_user_id == other.id,
        CalendarShare.calendar_url == mine.url,
    )).first()
    if existing:
        return _share_read(existing, session)
    share = CalendarShare(
        owner_id=user.id, with_user_id=other.id, calendar_url=mine.url, calendar_name=mine.name, can_edit=body.can_edit,
    )
    session.add(share)
    session.commit()
    session.refresh(share)
    return _share_read(share, session)


class CalendarPeople(BaseModel):
    calendar_url: str = Field(max_length=2000)
    user_ids: list[int] = Field(max_length=200)
    # Which of them can also add and change appointments; left out keeps that as it is.
    editor_ids: list[int] | None = Field(default=None, max_length=200)


@calendar_api.put("/shares", response_model=list[CalendarShareRead])
async def set_calendar_people(
    body: CalendarPeople,
    user: User = Depends(require_auth),
    session: Session = Depends(get_session),
    cal: CalDAVClient = Depends(get_calendar),
):
    """Exactly who can see one of this person's calendars, and who can change it. Returns everything they share, like GET."""
    wanted = _wanted(session, user, body.user_ids)
    rows = session.exec(select(CalendarShare).where(
        CalendarShare.owner_id == user.id, CalendarShare.calendar_url == body.calendar_url,
    )).all()
    new = wanted - {r.with_user_id for r in rows}
    name = ""
    if new:  # taking someone off also works while the calendar can't be reached
        try:
            cals = await cal.calendars()
        except CalendarError as e:
            raise _fail(e)
        mine = next((c for c in cals if c.url == body.calendar_url and c.source == "own"), None)
        if mine is None:
            raise HTTPException(status.HTTP_404_NOT_FOUND, tr("Only your own calendars can be shared"))
        name = mine.name
    for row in rows:
        if row.with_user_id not in wanted:
            session.delete(row)
        elif body.editor_ids is not None:
            row.can_edit = row.with_user_id in body.editor_ids
            session.add(row)
    editors = new & set(body.editor_ids or [])
    for uid in new:
        session.add(CalendarShare(
            owner_id=user.id, with_user_id=uid, calendar_url=body.calendar_url, calendar_name=name, can_edit=uid in editors,
        ))
    session.commit()
    for uid in new:
        push.send_to(session, uid, lambda: {
            "title": name, "body": tr("{username} shared a calendar with you. You can add appointments to it.", username=user.username) if uid in editors else tr("{username} shared a calendar with you.", username=user.username), "tag": f"calendar-{user.id}", "url": "#/calendar",
        })
    return list_shares(user, session)


@calendar_api.delete("/shares/{share_id}", status_code=204)
def remove_share(share_id: int, user: User = Depends(require_auth), session: Session = Depends(get_session)):
    """Stop sharing. Works for the owner, and for the person it is shared with (to remove it)."""
    share = session.get(CalendarShare, share_id)
    if share is None or user.id not in (share.owner_id, share.with_user_id):
        raise HTTPException(status.HTTP_404_NOT_FOUND, tr("Not found"))
    session.delete(share)
    session.commit()
    return Response(status_code=204)


class SharedRef(BaseModel):
    calendar_url: str = Field(max_length=2000)


@calendar_api.post("/shared/remove", status_code=204)
def leave_shared(body: SharedRef, user: User = Depends(require_auth), session: Session = Depends(get_session)):
    """Remove a calendar someone shared with this person, by its address."""
    url = body.calendar_url
    for share in session.exec(select(CalendarShare).where(
        CalendarShare.with_user_id == user.id, CalendarShare.calendar_url == url,
    )).all():
        session.delete(share)
    session.commit()
    return Response(status_code=204)


# ---------- Inviting people here to an appointment ----------


def _share_event(session: Session, user: User, href: str, calendar_url: str, title: str, wanted: set[int]) -> None:
    """Make these the people invited to an appointment, and tell the new ones."""
    rows = session.exec(select(EventShare).where(EventShare.owner_id == user.id, EventShare.href == href)).all()
    new = wanted - {r.with_user_id for r in rows}
    for row in rows:
        if row.with_user_id not in wanted:
            session.delete(row)
    for uid in new:
        session.add(EventShare(owner_id=user.id, with_user_id=uid, calendar_url=calendar_url, href=href, title=title[:500]))
    session.commit()
    for uid in new:
        push.send_to(session, uid, lambda: {
            "title": title or tr("Appointment"), "body": tr("{username} invited you to this.", username=user.username),
            "tag": f"event-invite-{user.id}", "url": "#/calendar",
        })


class EventPeople(BaseModel):
    href: str = Field(max_length=2000)
    user_ids: list[int] = Field(max_length=200)


@calendar_api.put("/event-shares")
async def set_event_people(
    body: EventPeople,
    user: User = Depends(require_auth),
    session: Session = Depends(get_session),
    cal: CalDAVClient = Depends(get_calendar),
):
    """Exactly who here is invited to one of this person's appointments (with all its repeats). Returns those people."""
    wanted = _wanted(session, user, body.user_ids)
    now = set(session.exec(select(EventShare.with_user_id).where(EventShare.owner_id == user.id, EventShare.href == body.href)))
    title = calendar_url = ""
    if wanted - now:  # taking someone off also works while the calendar can't be reached
        try:
            ics, calendar_url = await cal.snapshot(body.href)
        except CalendarError as e:
            raise _fail(e)
        if not ics:
            raise HTTPException(status.HTTP_404_NOT_FOUND, tr("That appointment no longer exists"))
        title = title_of(ics)
    _share_event(session, user, body.href, calendar_url, title, wanted)
    rows = session.exec(select(EventShare).where(EventShare.owner_id == user.id, EventShare.href == body.href).order_by(EventShare.id))
    return [_guest(session, s) for s in rows.all()]


@calendar_api.get("/invitations")
async def invitations(today: date, user: User = Depends(require_auth), session: Session = Depends(get_session)):
    """What this person was invited to here and hasn't answered yet: the next time each takes place, within a year."""
    events = await _events_shared_with(user, session, today, today + timedelta(days=370))
    first: dict[int, dict] = {}
    for e in sort_events(events):
        if e["my_answer"] == "waiting" and e.get("status") != "cancelled":
            first.setdefault(e["share_id"], e)
    return list(first.values())


def _my_invitation(session: Session, user: User, share_id: int) -> EventShare:
    share = session.get(EventShare, share_id)
    if share is None or share.with_user_id != user.id:
        raise HTTPException(status.HTTP_404_NOT_FOUND, tr("You are no longer invited to this"))
    return share


def _answer(session: Session, user: User, share: EventShare, answer: str) -> None:
    """Save the answer, and tell the person who invited them when it is a new one."""
    told = share.answer == answer
    share.answer = answer
    session.add(share)
    session.commit()
    if not told:
        def said() -> str:
            name = user.username
            return {"yes": tr("{name} is going.", name=name), "no": tr("{name} is not going.", name=name), "maybe": tr("{name} may be going.", name=name)}[answer]

        push.send_to(session, share.owner_id, lambda: {
            "title": share.title or tr("Appointment"), "body": said(),
            "tag": f"event-answer-{share.id}", "url": "#/calendar",
        })


class Answer(BaseModel):
    answer: Literal["yes", "no", "maybe"]


@calendar_api.put("/event-shares/{share_id}/answer", status_code=204)
def answer_event(share_id: int, body: Answer, user: User = Depends(require_auth), session: Session = Depends(get_session)):
    """Say whether this person is coming to an appointment they were invited to (all its repeats)."""
    _answer(session, user, _my_invitation(session, user, share_id), body.answer)
    return Response(status_code=204)


@calendar_api.delete("/event-shares/{share_id}", status_code=204)
def leave_event(share_id: int, user: User = Depends(require_auth), session: Session = Depends(get_session)):
    """Take an appointment off one's own calendar. To the person who made it, that is a no."""
    share = _my_invitation(session, user, share_id)
    share.hidden = True
    _answer(session, user, share, "no")
    return Response(status_code=204)


def _follow_shares(session: Session, user: User, href: str, moved: tuple[str, bool] | None, target: str | None, title: str | None) -> None:
    """Keep the same people invited after a change gave it (or part of it) a new address."""
    for s in session.exec(select(EventShare).where(EventShare.owner_id == user.id, EventShare.href == href)).all():
        if moved is None:
            s.title = title if title is not None else s.title
        elif moved[1]:
            session.add(EventShare(
                owner_id=s.owner_id, with_user_id=s.with_user_id, calendar_url=target or s.calendar_url,
                href=moved[0], title=title or s.title, answer=s.answer, hidden=s.hidden,
            ))
        else:
            s.href, s.calendar_url, s.title = moved[0], target or s.calendar_url, title or s.title
        session.add(s)
    session.commit()


# ---------- Subscribed calendar addresses ----------


def _feed_read(f: CalendarFeed) -> CalendarFeedRead:
    return CalendarFeedRead(id=f.id, name=f.name, url=f.url, color=f.color)


@calendar_api.get("/feeds", response_model=list[CalendarFeedRead])
def list_feeds(user: User = Depends(require_auth), session: Session = Depends(get_session)):
    rows = session.exec(select(CalendarFeed).where(CalendarFeed.user_id == user.id).order_by(CalendarFeed.id)).all()
    return [_feed_read(f) for f in rows]


@calendar_api.post("/feeds", response_model=CalendarFeedRead, status_code=201)
async def add_feed(body: CalendarFeedCreate, user: User = Depends(require_auth), session: Session = Depends(get_session)):
    """Subscribe to a calendar address (ICS or webcal). It is read once now to check it works."""
    url = body.url.strip()
    try:
        text = await fetch_feed(url, fresh=True)
    except CalendarError as e:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, str(e))
    name = body.name.strip()
    if not name:
        try:
            name = str(icalendar.Calendar.from_ical(text).get("X-WR-CALNAME", "")).strip()
        except Exception:
            name = ""
    name = (name or urlsplit(feed_address(url)).hostname or tr("Calendar"))[:200]
    feed = CalendarFeed(user_id=user.id, name=name, url=url, color=body.color)
    session.add(feed)
    session.commit()
    session.refresh(feed)
    return _feed_read(feed)


@calendar_api.delete("/feeds/{feed_id}", status_code=204)
def remove_feed(feed_id: int, user: User = Depends(require_auth), session: Session = Depends(get_session)):
    feed = session.get(CalendarFeed, feed_id)
    if feed is None or feed.user_id != user.id:
        raise HTTPException(status.HTTP_404_NOT_FOUND, tr("Not found"))
    session.delete(feed)
    session.commit()
    return Response(status_code=204)


@calendar_api.post("/events", status_code=204)
async def create_event(
    body: NewEvent,
    later: BackgroundTasks,
    user: User = Depends(require_auth),
    session: Session = Depends(get_session),
    cal: CalDAVClient = Depends(get_calendar),
):
    wanted = _wanted(session, user, body.share_with)
    owner, cal = await _keeper(session, user, cal, body.calendar_url)
    data = body.input()
    if owner.id != user.id:
        if wanted or body.attendees:
            raise HTTPException(status.HTTP_403_FORBIDDEN, tr("Only {username} can invite people to appointments in this calendar.", username=owner.username))
        data = _for_owner(data)
    try:
        with recording() as changes:
            href = await cal.create(body.calendar_url, data)
    except CalendarError as e:
        raise _fail(e)
    later.add_task(invite_mail.tell_guests, user.id, changes)
    if wanted:
        _share_event(session, user, href, body.calendar_url, body.title.strip(), wanted)
    return Response(status_code=204)


@calendar_api.post("/events/update", status_code=204)
async def update_event(
    body: EventChange,
    later: BackgroundTasks,
    user: User = Depends(require_auth),
    session: Session = Depends(get_session),
    cal: CalDAVClient = Depends(get_calendar),
):
    owner, client = await _keeper(session, user, cal, body.href)
    if body.calendar_url and (await _keeper(session, user, cal, body.calendar_url))[0].id != owner.id:
        raise HTTPException(
            status.HTTP_422_UNPROCESSABLE_ENTITY,
            tr("An appointment can't move between your calendars and someone else's. Duplicate it there instead."),
        )
    data = body.input()
    try:
        if owner.id != user.id:
            await _check_open(client, body.href)
            data = _for_owner(data)
        with recording() as changes:
            moved = await client.update(body.href, body.etag, data, body.occurrence, body.only_this, body.calendar_url, body.following)
    except CalendarError as e:
        raise _fail(e)
    later.add_task(invite_mail.tell_guests, owner.id, changes)
    # One changed repeat doesn't rename the series.
    _follow_shares(session, owner, body.href, moved, body.calendar_url, None if body.only_this and moved is None else body.title.strip())
    return Response(status_code=204)


class DeleteRef(EventRef):
    title: str = Field(default="", max_length=500)
    start: str = Field(default="", max_length=40)


TRASH_DAYS = 30


def _forget(session: Session, row: CalendarTrash) -> None:
    """Empty one thing out of the bin. An appointment that is gone for good isn't shared any more."""
    if row.scope == "all":
        session.exec(delete(EventShare).where(EventShare.owner_id == row.user_id, EventShare.href == row.href))
    session.delete(row)


@calendar_api.post("/events/delete", status_code=204)
async def delete_event(
    body: DeleteRef,
    later: BackgroundTasks,
    user: User = Depends(require_auth),
    session: Session = Depends(get_session),
    cal: CalDAVClient = Depends(get_calendar),
):
    """Delete an appointment (or repeats of it). A copy goes in the bin of whose calendar it is, for 30 days."""
    owner, cal = await _keeper(session, user, cal, body.href)
    try:
        if owner.id != user.id:
            await _check_open(cal, body.href)
        ics, cal_url = await cal.snapshot(body.href)
        with recording() as changes:
            await cal.delete(body.href, body.etag, body.occurrence, body.only_this, body.following)
    except CalendarError as e:
        raise _fail(e)
    later.add_task(invite_mail.tell_guests, owner.id, changes)
    if ics:
        scope = "this" if body.only_this else "following" if body.following else "all"
        session.add(CalendarTrash(
            user_id=owner.id, href=body.href, calendar_url=cal_url, title=body.title[:500],
            start=body.start or (body.occurrence or ""), scope=scope, ics=ics,
        ))
        session.commit()
    return Response(status_code=204)


def _prune(session: Session, user: User) -> None:
    old = utcnow() - timedelta(days=TRASH_DAYS)
    for row in session.exec(select(CalendarTrash).where(CalendarTrash.user_id == user.id, CalendarTrash.deleted_at < old)):
        _forget(session, row)
    session.commit()


@calendar_api.get("/trash")
def list_trash(user: User = Depends(require_auth), session: Session = Depends(get_session)):
    """Appointments deleted in the last 30 days, newest first."""
    _prune(session, user)
    rows = session.exec(
        select(CalendarTrash).where(CalendarTrash.user_id == user.id).order_by(CalendarTrash.deleted_at.desc())
    ).all()
    return [
        {"id": r.id, "title": r.title, "start": r.start, "scope": r.scope, "calendar_url": r.calendar_url,
         "deleted_at": r.deleted_at.replace(tzinfo=timezone.utc).isoformat()}
        for r in rows
    ]


@calendar_api.post("/trash/{trash_id}/restore", status_code=204)
async def restore_trash(
    trash_id: int,
    later: BackgroundTasks,
    user: User = Depends(require_auth),
    session: Session = Depends(get_session),
    cal: CalDAVClient = Depends(get_calendar),
):
    row = session.get(CalendarTrash, trash_id)
    if row is None or row.user_id != user.id:
        raise HTTPException(status.HTTP_404_NOT_FOUND, tr("Not found"))
    try:
        with recording() as changes:
            await cal.restore(row.href, row.ics)
    except CalendarError as e:
        raise _fail(e)
    later.add_task(invite_mail.tell_guests, user.id, changes)
    session.delete(row)
    session.commit()
    return Response(status_code=204)


@calendar_api.delete("/trash/{trash_id}", status_code=204)
def forget_trash(trash_id: int, user: User = Depends(require_auth), session: Session = Depends(get_session)):
    row = session.get(CalendarTrash, trash_id)
    if row is None or row.user_id != user.id:
        raise HTTPException(status.HTTP_404_NOT_FOUND, tr("Not found"))
    _forget(session, row)
    session.commit()
    return Response(status_code=204)


# ---------- Managing calendars, import and export ----------


class NewCalendar(BaseModel):
    name: str = Field(min_length=1, max_length=100)
    color: str = Field(default="#0082c9", max_length=7)


class CalendarChange(BaseModel):
    url: str = Field(max_length=2000)
    name: str | None = Field(default=None, max_length=100)
    color: str | None = Field(default=None, max_length=7)


class CalendarRef(BaseModel):
    url: str = Field(max_length=2000)


@calendar_api.post("/calendars", status_code=201)
async def make_calendar(body: NewCalendar, cal: CalDAVClient = Depends(get_calendar)):
    try:
        return (await cal.make_calendar(body.name, body.color)).info()
    except CalendarError as e:
        raise _fail(e)


@calendar_api.post("/calendars/update", status_code=204)
async def change_calendar(body: CalendarChange, cal: CalDAVClient = Depends(get_calendar)):
    try:
        await cal.change_calendar(body.url, body.name, body.color)
    except CalendarError as e:
        raise _fail(e)
    return Response(status_code=204)


@calendar_api.post("/calendars/delete", status_code=204)
async def delete_calendar(body: CalendarRef, cal: CalDAVClient = Depends(get_calendar)):
    try:
        await cal.delete_calendar(body.url)
    except CalendarError as e:
        raise _fail(e)
    return Response(status_code=204)


@calendar_api.get("/export")
async def export_calendar(url: str, cal: CalDAVClient = Depends(get_calendar)):
    """Download one of your calendars as an .ics file."""
    try:
        name, text = await cal.export(url)
    except CalendarError as e:
        raise _fail(e)
    safe = re.sub(r"[^A-Za-z0-9 _-]", "", name).strip() or "calendar"
    return Response(
        text, media_type="text/calendar; charset=utf-8",
        headers={"Content-Disposition": f'attachment; filename="{safe}.ics"'},
    )


class ImportBody(BaseModel):
    calendar_url: str = Field(max_length=2000)
    ics: str = Field(max_length=10 * 1024 * 1024)


@calendar_api.post("/import")
async def import_calendar(body: ImportBody, cal: CalDAVClient = Depends(get_calendar)):
    """Add the appointments in an .ics file (an invitation, or another calendar's export) to a calendar."""
    try:
        return await cal.import_ics(body.calendar_url, body.ics)
    except CalendarError as e:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, str(e))


class ExtractBody(BaseModel):
    text: str = Field(default="", max_length=50_000)
    # A picture as a data: URL (a screenshot, a photo of a poster or ticket).
    image: str = Field(default="", max_length=12 * 1024 * 1024)
    today: str = Field(default="", max_length=10)
    timezone: str = Field(default="UTC", max_length=64)

    @field_validator("image")
    @classmethod
    def _image(cls, v: str) -> str:
        if v and not re.match(r"^data:image/(png|jpe?g|webp|gif|heic|heif);base64,", v):
            raise ValueError(tr("The picture must be a PNG, JPEG, WebP or GIF"))
        return v


@calendar_api.get("/ai")
def ai_status():
    """Whether appointments can be read from text and pictures by the AI."""
    from .plants import ai_configured
    return {"configured": ai_configured()}


@calendar_api.post("/extract")
async def extract(body: ExtractBody):
    """Find appointments in pasted text, an email, an .ics invitation or a picture. Saves nothing."""
    from . import event_ai
    from .plants import AIError
    if not body.text.strip() and not body.image:
        raise HTTPException(422, tr("Paste some text or add a picture"))
    try:
        return {"events": await event_ai.extract(body.text, body.image, body.today, body.timezone)}
    except AIError as e:
        raise HTTPException(502, str(e))
