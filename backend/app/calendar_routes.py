from datetime import date, timedelta

from fastapi import APIRouter, Depends, HTTPException, Response, status
from pydantic import BaseModel, Field

from sqlmodel import Session

from .auth import require_auth
from .calendar import CalDAVClient, CalendarError, EventInput
from .config import settings
from .db import get_session
from .models import CalendarSettings, CalendarSettingsRead, User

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


def _need(cal: CalDAVClient | None) -> CalDAVClient:
    if cal is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "No calendar is set up")
    return cal


def _fail(e: CalendarError):
    return HTTPException(status.HTTP_502_BAD_GATEWAY, str(e))


class EventBody(BaseModel):
    title: str = Field(max_length=500)
    start: str
    end: str
    all_day: bool = False
    location: str = Field(default="", max_length=1000)
    description: str = Field(default="", max_length=20000)
    timezone: str | None = None

    def input(self) -> EventInput:
        return EventInput(**self.model_dump(include=set(EventInput.__dataclass_fields__)))


class NewEvent(EventBody):
    calendar_url: str


class EventRef(BaseModel):
    href: str
    etag: str = ""
    occurrence: str | None = None
    only_this: bool = False


class EventChange(EventBody, EventRef):
    # Set to another calendar's address to move the appointment there.
    calendar_url: str | None = None


@calendar_api.get("")
async def status_(cal: CalDAVClient | None = Depends(get_calendar)):
    if cal is None:
        return {"configured": False, "calendars": [], "error": ""}
    try:
        cals = await cal.calendars()
    except CalendarError as e:
        return {"configured": True, "calendars": [], "error": str(e)}
    return {"configured": True, "calendars": [c.__dict__ for c in cals], "error": ""}


@calendar_api.get("/events")
async def list_events(
    start: date,
    end: date,
    cal: CalDAVClient | None = Depends(get_calendar),
):
    cal = _need(cal)
    if end < start or end - start > timedelta(days=372):
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "Pick a range of at most a year")
    try:
        return await cal.events(start, end)
    except CalendarError as e:
        raise _fail(e)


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
        await _need(cal).update(body.href, body.etag, body.input(), body.occurrence, body.only_this, body.calendar_url)
    except CalendarError as e:
        raise _fail(e)
    return Response(status_code=204)


@calendar_api.post("/events/delete", status_code=204)
async def delete_event(body: EventRef, cal: CalDAVClient | None = Depends(get_calendar)):
    try:
        await _need(cal).delete(body.href, body.etag, body.occurrence, body.only_this)
    except CalendarError as e:
        raise _fail(e)
    return Response(status_code=204)
