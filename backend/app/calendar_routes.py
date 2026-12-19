import asyncio
import re
from datetime import date, timedelta, timezone
from urllib.parse import urlsplit

import icalendar
from fastapi import APIRouter, Depends, HTTPException, Response, status
from typing import Literal

from pydantic import BaseModel, Field, field_validator

from sqlmodel import Session, select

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
)
from .config import settings
from .event_props import zone_ok
from .db import get_session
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
    User,
    utcnow,
)

calendar_api = APIRouter(prefix="/api/calendar", dependencies=[Depends(require_auth)])

# One client per calendar login, so their caches are kept between requests.
_clients: dict[tuple, CalDAVClient] = {}


def _split(names: str) -> list[str]:
    return [c.strip() for c in names.split(",") if c.strip()]


def calendar_config(user: User) -> tuple[str, str, str, list[str], bool] | None:
    """(address, user, password, calendar names, from .env) for this person, or None."""
    if user.caldav_url and user.caldav_user and user.caldav_password:
        return user.caldav_url, user.caldav_user, user.caldav_password, _split(user.caldav_calendars), False
    if user.is_owner and settings.caldav_url and settings.caldav_user and settings.caldav_password:
        return settings.caldav_url, settings.caldav_user, settings.caldav_password, settings.caldav_calendars, True
    return None


def get_calendar(user: User = Depends(require_auth)) -> CalDAVClient | None:
    """This person's CalDAV client, or None when they have no calendar set up."""
    cfg = calendar_config(user)
    if cfg is None:
        return None
    url, name, password, names, _ = cfg
    key = (url, name, password, tuple(names))
    if key not in _clients:
        _clients[key] = CalDAVClient(url, name, password, names)
    return _clients[key]


def _settings_read(user: User) -> CalendarSettingsRead:
    cfg = calendar_config(user)
    from_server = cfg is not None and cfg[4]
    if from_server:
        return CalendarSettingsRead(
            url=settings.caldav_url, username=settings.caldav_user, has_password=True,
            calendars=", ".join(settings.caldav_calendars), from_server=True,
        )
    return CalendarSettingsRead(
        url=user.caldav_url, username=user.caldav_user, has_password=bool(user.caldav_password),
        calendars=user.caldav_calendars, from_server=False,
    )


@calendar_api.get("/settings", response_model=CalendarSettingsRead)
def get_settings(user: User = Depends(require_auth)):
    return _settings_read(user)


@calendar_api.put("/settings", response_model=CalendarSettingsRead)
def put_settings(body: CalendarSettings, user: User = Depends(require_auth), session: Session = Depends(get_session)):
    """Set this person's own calendar. Send an empty address to remove it."""
    user = session.get(User, user.id)
    user.caldav_url = body.url.strip()
    user.caldav_user = body.username.strip()
    user.caldav_calendars = ", ".join(_split(body.calendars))
    if body.password is not None:
        user.caldav_password = body.password
    if not user.caldav_url:
        user.caldav_user = user.caldav_password = user.caldav_calendars = ""
    session.add(user)
    session.commit()
    session.refresh(user)
    return _settings_read(user)


def client_for(user: User) -> CalDAVClient | None:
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


def _shared_info(owner: User, cal: Calendar) -> dict:
    return {
        "name": cal.name, "url": cal.url, "color": cal.color, "writable": False,
        "source": "shared", "owner": owner.username,
    }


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
    out.update(title="Busy", location="", description="", attendees=[], organizer="", categories=[], alarms=[])
    return out


def _need(cal: CalDAVClient | None) -> CalDAVClient:
    if cal is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "No calendar is set up")
    return cal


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
    icon: str | None = Field(default=None, max_length=16)
    travel_before: int | None = Field(default=None, ge=0, le=24 * 60)
    travel_after: int | None = Field(default=None, ge=0, le=24 * 60)
    project_id: int | None = Field(default=None, ge=0)
    attachments: list[Attachment] | None = Field(default=None, max_length=30)

    @field_validator("timezone")
    @classmethod
    def _zone(cls, v: str | None) -> str | None:
        if v and not zone_ok(v):
            raise ValueError("Unknown time zone")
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
    cal: CalDAVClient | None = Depends(get_calendar),
):
    """Every calendar this person sees: their own, ones shared with them, and subscriptions.

    "own" says whether they have a calendar login of their own (needed to add appointments),
    "email" is the address invitations are sent from.
    """
    calendars: list[dict] = []
    error = ""
    if cal is not None:
        try:
            calendars = [c.info() for c in await cal.calendars()]
        except CalendarError as e:
            error = str(e)
    calendars += [_shared_info(owner, c) for _, owner, _, c in await _shared_with(user, session)]
    feeds = session.exec(select(CalendarFeed).where(CalendarFeed.user_id == user.id)).all()
    calendars += [_feed_calendar(f).info() for f in feeds]
    return {
        "configured": cal is not None or bool(calendars),
        "own": cal is not None,
        "email": cal.email if cal is not None else "",
        "calendars": calendars,
        "error": error,
    }


@calendar_api.get("/events")
async def list_events(
    start: date,
    end: date,
    user: User = Depends(require_auth),
    session: Session = Depends(get_session),
    cal: CalDAVClient | None = Depends(get_calendar),
):
    if end < start or end - start > timedelta(days=372):
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "Pick a range of at most a year")
    shared = await _shared_with(user, session)
    feeds = session.exec(select(CalendarFeed).where(CalendarFeed.user_id == user.id)).all()
    if cal is None and not shared and not feeds:
        _need(cal)

    async def own() -> list[dict]:
        return await cal.events(start, end) if cal is not None else []

    async def one_shared(owner: User, client: CalDAVClient, c: Calendar) -> list[dict]:
        try:
            _, events = await client.calendar_events(c.url, start, end)
        except CalendarError:
            return []  # the owner's calendar is unreachable: show the rest
        return [hide_private({**e, "source": "shared", "owner": owner.username, "writable": False}) for e in events]

    async def one_feed(f: CalendarFeed) -> list[dict]:
        try:
            return await feed_events(_feed_calendar(f), start, end)
        except CalendarError:
            return []

    try:
        lists = await asyncio.gather(
            own(),
            *(one_shared(owner, client, c) for _, owner, client, c in shared),
            *(one_feed(f) for f in feeds),
        )
    except CalendarError as e:
        raise _fail(e)
    return sort_events(e for lst in lists for e in lst)


# ---------- Sharing calendars with other TUDU users ----------


@calendar_api.get("/people")
def people(user: User = Depends(require_auth), session: Session = Depends(get_session)):
    """The other people on this TUDU server, to share a calendar with."""
    others = session.exec(select(User).where(User.id != user.id).order_by(User.username)).all()
    return [{"id": u.id, "username": u.username} for u in others]


def _share_read(share: CalendarShare, session: Session) -> CalendarShareRead:
    other = session.get(User, share.with_user_id)
    return CalendarShareRead(
        id=share.id, calendar_url=share.calendar_url, calendar_name=share.calendar_name,
        with_user_id=share.with_user_id, with_username=other.username if other else "",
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
    cal: CalDAVClient | None = Depends(get_calendar),
):
    other = session.get(User, body.with_user_id)
    if other is None or other.id == user.id:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "That person was not found")
    try:
        cals = await _need(cal).calendars()
    except CalendarError as e:
        raise _fail(e)
    mine = next((c for c in cals if c.url == body.calendar_url and c.source == "own"), None)
    if mine is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "Only your own calendars can be shared")
    existing = session.exec(select(CalendarShare).where(
        CalendarShare.owner_id == user.id, CalendarShare.with_user_id == other.id,
        CalendarShare.calendar_url == mine.url,
    )).first()
    if existing:
        return _share_read(existing, session)
    share = CalendarShare(owner_id=user.id, with_user_id=other.id, calendar_url=mine.url, calendar_name=mine.name)
    session.add(share)
    session.commit()
    session.refresh(share)
    return _share_read(share, session)


@calendar_api.delete("/shares/{share_id}", status_code=204)
def remove_share(share_id: int, user: User = Depends(require_auth), session: Session = Depends(get_session)):
    """Stop sharing. Works for the owner, and for the person it is shared with (to remove it)."""
    share = session.get(CalendarShare, share_id)
    if share is None or user.id not in (share.owner_id, share.with_user_id):
        raise HTTPException(status.HTTP_404_NOT_FOUND, "Not found")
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
    name = (name or urlsplit(feed_address(url)).hostname or "Calendar")[:200]
    feed = CalendarFeed(user_id=user.id, name=name, url=url, color=body.color)
    session.add(feed)
    session.commit()
    session.refresh(feed)
    return _feed_read(feed)


@calendar_api.delete("/feeds/{feed_id}", status_code=204)
def remove_feed(feed_id: int, user: User = Depends(require_auth), session: Session = Depends(get_session)):
    feed = session.get(CalendarFeed, feed_id)
    if feed is None or feed.user_id != user.id:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "Not found")
    session.delete(feed)
    session.commit()
    return Response(status_code=204)


@calendar_api.post("/events", status_code=204)
async def create_event(body: NewEvent, cal: CalDAVClient | None = Depends(get_calendar)):
    try:
        await _need(cal).create(body.calendar_url, body.input())
    except CalendarError as e:
        raise _fail(e)
    return Response(status_code=204)


@calendar_api.post("/events/update", status_code=204)
async def update_event(body: EventChange, cal: CalDAVClient | None = Depends(get_calendar)):
    try:
        await _need(cal).update(body.href, body.etag, body.input(), body.occurrence, body.only_this, body.calendar_url, body.following)
    except CalendarError as e:
        raise _fail(e)
    return Response(status_code=204)


class DeleteRef(EventRef):
    title: str = Field(default="", max_length=500)
    start: str = Field(default="", max_length=40)


TRASH_DAYS = 30


@calendar_api.post("/events/delete", status_code=204)
async def delete_event(
    body: DeleteRef,
    user: User = Depends(require_auth),
    session: Session = Depends(get_session),
    cal: CalDAVClient | None = Depends(get_calendar),
):
    """Delete an appointment (or repeats of it). A copy goes in the bin for 30 days."""
    try:
        ics, cal_url = await _need(cal).snapshot(body.href)
        await cal.delete(body.href, body.etag, body.occurrence, body.only_this, body.following)
    except CalendarError as e:
        raise _fail(e)
    if ics:
        scope = "this" if body.only_this else "following" if body.following else "all"
        session.add(CalendarTrash(
            user_id=user.id, href=body.href, calendar_url=cal_url, title=body.title[:500],
            start=body.start or (body.occurrence or ""), scope=scope, ics=ics,
        ))
        session.commit()
    return Response(status_code=204)


def _prune(session: Session, user: User) -> None:
    old = utcnow() - timedelta(days=TRASH_DAYS)
    for row in session.exec(select(CalendarTrash).where(CalendarTrash.user_id == user.id, CalendarTrash.deleted_at < old)):
        session.delete(row)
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
    user: User = Depends(require_auth),
    session: Session = Depends(get_session),
    cal: CalDAVClient | None = Depends(get_calendar),
):
    row = session.get(CalendarTrash, trash_id)
    if row is None or row.user_id != user.id:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "Not found")
    try:
        await _need(cal).restore(row.href, row.ics)
    except CalendarError as e:
        raise _fail(e)
    session.delete(row)
    session.commit()
    return Response(status_code=204)


@calendar_api.delete("/trash/{trash_id}", status_code=204)
def forget_trash(trash_id: int, user: User = Depends(require_auth), session: Session = Depends(get_session)):
    row = session.get(CalendarTrash, trash_id)
    if row is None or row.user_id != user.id:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "Not found")
    session.delete(row)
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
async def make_calendar(body: NewCalendar, cal: CalDAVClient | None = Depends(get_calendar)):
    try:
        return (await _need(cal).make_calendar(body.name, body.color)).info()
    except CalendarError as e:
        raise _fail(e)


@calendar_api.post("/calendars/update", status_code=204)
async def change_calendar(body: CalendarChange, cal: CalDAVClient | None = Depends(get_calendar)):
    try:
        await _need(cal).change_calendar(body.url, body.name, body.color)
    except CalendarError as e:
        raise _fail(e)
    return Response(status_code=204)


@calendar_api.post("/calendars/delete", status_code=204)
async def delete_calendar(body: CalendarRef, cal: CalDAVClient | None = Depends(get_calendar)):
    try:
        await _need(cal).delete_calendar(body.url)
    except CalendarError as e:
        raise _fail(e)
    return Response(status_code=204)


@calendar_api.get("/export")
async def export_calendar(url: str, cal: CalDAVClient | None = Depends(get_calendar)):
    """Download one of your calendars as an .ics file."""
    try:
        name, text = await _need(cal).export(url)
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
async def import_calendar(body: ImportBody, cal: CalDAVClient | None = Depends(get_calendar)):
    """Add the appointments in an .ics file (an invitation, or another calendar's export) to a calendar."""
    try:
        return await _need(cal).import_ics(body.calendar_url, body.ics)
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
            raise ValueError("The picture must be a PNG, JPEG, WebP or GIF")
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
        raise HTTPException(422, "Paste some text or add a picture")
    try:
        return {"events": await event_ai.extract(body.text, body.image, body.today, body.timezone)}
    except AIError as e:
        raise HTTPException(502, str(e))
