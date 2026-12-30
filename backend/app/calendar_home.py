"""Where a person's calendars live: in TUDU, or on another server such as Nextcloud.

Also what goes with having them in TUDU: copying them over from Nextcloud, the passwords for
phones and calendar programs, and the email address invitations are sent in the name of.
"""

from urllib.parse import unquote, urlsplit

from fastapi import APIRouter, Depends, HTTPException, Response
from pydantic import BaseModel, Field, field_validator
from sqlmodel import Session, col, delete, select

from . import dav, invite_mail
from . import dav_store as store
from .accounts import _key_read
from .auth import require_auth, require_login
from .calendar import EMAIL, CalDAVClient, CalendarError, start_of
from .calendar_routes import _settings_read, connected_login
from .config import settings
from .db import get_session
from .i18n import tr
from .models import (
    ApiKeyCreate,
    ApiKeyRead,
    AuthToken,
    CalendarFeed,
    CalendarSettingsRead,
    CalendarShare,
    CalendarTrash,
    DavCalendar,
    DavGone,
    DavObject,
    EventShare,
    User,
)

home_api = APIRouter(prefix="/api/calendar", dependencies=[Depends(require_auth)])


# ---------- Copying calendars from Nextcloud ----------


def _remote(user: User) -> tuple[CalDAVClient, list[str]]:
    """The connected server, and the names of the only calendars that were wanted from it."""
    login = connected_login(user)
    if login is None:
        raise HTTPException(404, tr("No other calendar server is connected"))
    url, name, password, only, _ = login
    # Whole calendars can take a while to fetch.
    return CalDAVClient(url, name, password, timeout=120), only


def _same(url: str) -> str:
    return unquote(url).rstrip("/")


@home_api.get("/move")
async def what_can_move(user: User = Depends(require_auth), session: Session = Depends(get_session)):
    """The calendars on the connected server, to pick which ones to copy to TUDU."""
    client, only = _remote(user)
    try:
        cals = await client.calendars()
    except CalendarError as e:
        raise HTTPException(502, str(e))
    here = {_same(c.source_url) for c in session.exec(select(DavCalendar).where(DavCalendar.user_id == user.id)) if c.source_url}
    names = {n.casefold() for n in only}
    out = []
    for c in cals:
        # Nextcloud adds this to the address of a calendar that belongs to someone else.
        by = unquote(c.url).rstrip("/").rpartition("_shared_by_")
        out.append({
            "url": c.url, "name": c.name, "color": c.color, "source": c.source, "shared_by": by[2] if by[1] else "",
            "here": _same(c.url) in here,
            "picked": not by[1] and (not names or c.name.casefold() in names),
        })
    return out


class Move(BaseModel):
    urls: list[str] = Field(min_length=1, max_length=200)


@home_api.post("/move")
async def move_here(body: Move, user: User = Depends(require_auth), session: Session = Depends(get_session)):
    """Copy calendars from the connected server into TUDU, and use TUDU's from now on.

    Nothing changes on the other server. Doing it again brings over what was added there since;
    what is already in TUDU, or was deleted in TUDU, stays as it is.
    """
    client, _ = _remote(user)
    # Fetch everything first, so that a problem on the way leaves all as it was.
    try:
        cals = [c for c in await client.calendars() if c.url in set(body.urls)]
        if len(cals) != len(set(body.urls)):
            raise CalendarError(tr("One of those calendars is gone. Reload and try again."))
        fetched = [(c, [] if c.feed_url else await client.files(c.url)) for c in cals]
    except CalendarError as e:
        raise HTTPException(502, str(e))

    added = 0
    problems: list[str] = []
    new_urls: dict[str, str] = {}
    with store.write_lock:
        user = session.get(User, user.id, populate_existing=True)
        feeds = {f.url for f in session.exec(select(CalendarFeed).where(CalendarFeed.user_id == user.id))}
        for remote, files in fetched:
            if remote.feed_url:
                if remote.feed_url not in feeds:
                    session.add(CalendarFeed(user_id=user.id, name=remote.name[:200], url=remote.feed_url, color=remote.color))
                continue
            mine = select(DavCalendar).where(DavCalendar.user_id == user.id)
            cal = next((c for c in session.exec(mine) if c.source_url and _same(c.source_url) == _same(remote.url)), None)
            if cal is None:
                cal = store.make_calendar(session, user.id, store.new_slug(remote.name), remote.name, remote.color)
                cal.source_url = remote.url
            new_urls[_same(remote.url)] = store.calendar_url(cal)
            known = set(session.exec(select(DavObject.uid).where(DavObject.calendar_id == cal.id)))
            known |= set(session.exec(select(DavGone.uid).where(DavGone.calendar_id == cal.id)))
            for href, ics in files:
                try:
                    _, uid, _ = store.read(ics)
                    if uid not in known:
                        store.put_object(session, cal, _name(href), ics)
                        known.add(uid)
                        added += 1
                except store.DavProblem:
                    problems.append(f"{_title(ics)} ({remote.name})")
        for cal in session.exec(select(DavCalendar).where(DavCalendar.user_id == user.id, DavCalendar.slug == "personal")).all():
            # The empty one everybody starts with would only be in the way.
            if new_urls and not cal.source_url and cal.seq == 1:
                store.delete_calendar(session, cal)
        _follow(session, user, new_urls)
        if not user.email and client.email:
            user.email = client.email
        user.calendar_here = True
        session.add(user)
        session.commit()
    return {"calendars": len(cals), "added": added, "problems": problems[:50], "urls": new_urls}


def _name(href: str) -> str:
    return unquote(urlsplit(href).path.rstrip("/").rpartition("/")[2])


def _title(ics: str) -> str:
    line = next((x for x in ics.splitlines() if x.upper().startswith("SUMMARY")), "")
    start = start_of(ics)[:10]
    return (line.partition(":")[2].strip() or tr("An appointment without a title")) + (f", {start}" if start else "")


def _follow(session: Session, user: User, urls: dict[str, str]) -> None:
    """Shared calendars, invitations and the bin go along to the new addresses."""
    for share in session.exec(select(CalendarShare).where(CalendarShare.owner_id == user.id)).all():
        share.calendar_url = urls.get(_same(share.calendar_url), share.calendar_url)
    rows = [
        *session.exec(select(EventShare).where(EventShare.owner_id == user.id)).all(),
        *session.exec(select(CalendarTrash).where(CalendarTrash.user_id == user.id)).all(),
    ]
    for row in rows:
        new = urls.get(_same(row.calendar_url))
        if new:
            row.href, row.calendar_url = new + store.quote(_name(row.href), safe=""), new


class Home(BaseModel):
    here: bool


@home_api.put("/home", response_model=CalendarSettingsRead)
def choose_home(body: Home, user: User = Depends(require_auth), session: Session = Depends(get_session)):
    """Use the calendars in TUDU, or the ones on the connected server. Both keep what they have."""
    if not body.here and connected_login(user) is None:
        raise HTTPException(404, tr("No other calendar server is connected"))
    user.calendar_here = body.here
    session.add(user)
    session.commit()
    session.refresh(user)
    return _settings_read(user)


# ---------- Phones and calendar programs ----------


def _password_rows(user: User):
    return select(AuthToken).where(AuthToken.user_id == user.id, AuthToken.kind == "dav").order_by(col(AuthToken.created_at))


@home_api.get("/passwords", response_model=list[ApiKeyRead])
def list_passwords(user: User = Depends(require_auth), session: Session = Depends(get_session), _login=Depends(require_login)):
    return [_key_read(r) for r in session.exec(_password_rows(user)).all()]


@home_api.post("/passwords", status_code=201)
def add_password(body: ApiKeyCreate, user: User = Depends(require_auth), session: Session = Depends(get_session), _login=Depends(require_login)):
    """A password for one phone or program. It opens the calendars and nothing else, and is shown once."""
    password, row = dav.new_password(session, user, body.name)
    return {"password": password, "username": user.username, **_key_read(row).model_dump(mode="json")}


@home_api.delete("/passwords/{password_id}", status_code=204)
def remove_password(password_id: str, user: User = Depends(require_auth), session: Session = Depends(get_session), _login=Depends(require_login)):
    row = next((r for r in session.exec(_password_rows(user)).all() if r.token[:16] == password_id), None)
    if row is None:
        raise HTTPException(404, tr("That password was not found"))
    session.exec(delete(AuthToken).where(AuthToken.token == row.token))
    session.commit()
    return Response(status_code=204)


# ---------- Invitations by email ----------


class MailBody(BaseModel):
    email: str = Field(default="", max_length=200)

    @field_validator("email")
    @classmethod
    def _email(cls, v: str) -> str:
        v = v.strip().lower()
        if v and not EMAIL.match(v):
            raise ValueError(tr("That is not an email address"))
        return v


def _mail_read(user: User) -> dict:
    return {"email": user.email, "sends": bool(settings.smtp_host), "answers": bool(settings.guest_url), "error": invite_mail.last_error.get(user.id, "")}


@home_api.get("/mail")
def get_mail(user: User = Depends(require_auth)):
    """The person's address, whether this TUDU can send email, and what went wrong the last time.
    "answers": guests get a link to a page where they answer."""
    return _mail_read(user)


@home_api.put("/mail")
def put_mail(body: MailBody, user: User = Depends(require_auth), session: Session = Depends(get_session)):
    user.email = body.email
    session.add(user)
    session.commit()
    session.refresh(user)
    return _mail_read(user)


@home_api.post("/mail/test", status_code=204)
def test_mail(user: User = Depends(require_auth)):
    """Send the person an email, to see that it works."""
    if not user.email:
        raise HTTPException(422, tr("Save your email address first"))
    try:
        invite_mail.send_test(user)
    except invite_mail.MailError as e:
        raise HTTPException(502, str(e))
    return Response(status_code=204)
