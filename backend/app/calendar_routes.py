from datetime import date, timedelta

from fastapi import APIRouter, Depends, HTTPException, Response, status
from pydantic import BaseModel, Field

from .auth import require_auth
from .calendar import CalDAVClient, CalendarError, EventInput
from .config import settings

calendar_api = APIRouter(prefix="/api/calendar", dependencies=[Depends(require_auth)])

_client: CalDAVClient | None = None
_client_key: tuple | None = None


def get_calendar() -> CalDAVClient | None:
    """The shared CalDAV client, or None when no calendar is set up."""
    global _client, _client_key
    if not (settings.caldav_url and settings.caldav_user and settings.caldav_password):
        return None
    key = (settings.caldav_url, settings.caldav_user, settings.caldav_password, tuple(settings.caldav_calendars))
    if _client is None or _client_key != key:
        _client = CalDAVClient(settings.caldav_url, settings.caldav_user, settings.caldav_password, settings.caldav_calendars)
        _client_key = key
    return _client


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
    pass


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
    if end < start or end - start > timedelta(days=62):
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "Pick a range of at most two months")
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
        await _need(cal).update(body.href, body.etag, body.input(), body.occurrence, body.only_this)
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
