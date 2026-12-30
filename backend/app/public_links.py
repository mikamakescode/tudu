"""Pages that people can open without an account: an invitation, a wish list.

A page is reached by its link, /open/<token>, where the token is long and random: whoever
has the link can open that one page, and nothing else in TUDU. Each kind of page registers
itself here:

    @open_page("invitation")
    def show(session, link, key) -> OpenPage: ...

GET /api/open/<token> then answers with the page's data. Kinds add their own routes for what
visitors can do, on a router with the prefix /api/open and `Depends(visitor("invitation"))`,
and are listed in OPEN_ROUTERS (open_routes.py).

Visitors normally come through the guest site, a small separate server that passes their
requests on (see guest_bridge.py), so the data must hold nothing a visitor shouldn't see: the
guest site also keeps a copy, to show while this server is away.
"""

import html
import secrets
import time
from collections import deque
from collections.abc import Callable
from dataclasses import dataclass, field

from fastapi import APIRouter, Depends, Header, HTTPException, Request, Response
from sqlmodel import Session, select

from .config import settings
from .db import get_session
from .i18n import N_, tr
from .models import PublicLink, PublicLinkRead


@dataclass
class OpenPage:
    # For the browser tab, and for the preview a chat app shows with the link. Anyone with
    # the link sees these, and so do the servers of the chat apps it is sent through.
    title: str
    description: str = ""
    data: dict = field(default_factory=dict)


# kind -> (session, link, the visitor's key or None) -> what the page shows, or None if it's gone
_pages: dict[str, Callable[[Session, PublicLink, str | None], OpenPage | None]] = {}


def open_page(kind: str):
    def register(fn):
        _pages[kind] = fn
        return fn

    return register


# ---------- For the owner: making and stopping links ----------

def find_link(session: Session, kind: str, target_id: int) -> PublicLink | None:
    return session.exec(select(PublicLink).where(PublicLink.kind == kind, PublicLink.target_id == target_id)).first()


def make_link(session: Session, user_id: int, kind: str, target_id: int) -> PublicLink:
    """The link to this page; the same one each time, until it is dropped. Doesn't commit."""
    link = find_link(session, kind, target_id)
    if link is None:
        link = PublicLink(token=secrets.token_urlsafe(18), user_id=user_id, kind=kind, target_id=target_id)
        session.add(link)
        session.flush()
    return link


def drop_link(session: Session, kind: str, target_id: int) -> None:
    """The link stops working at once. A new one gets another address. Doesn't commit."""
    link = find_link(session, kind, target_id)
    if link is not None:
        session.delete(link)


def read_link(link: PublicLink | None) -> PublicLinkRead | None:
    """`url` is whole when TUDU_GUEST_URL is set; otherwise a path that the app puts its own address before."""
    if link is None:
        return None
    return PublicLinkRead(token=link.token, url=f"{settings.guest_url}/open/{link.token}")


# ---------- For visitors ----------

GONE = N_("This link doesn't work any more. Ask the person who sent it for a new one.")

# How many changes visitors can make through one link, and in how many seconds.
MAX_CHANGES, WINDOW = 120, 600
_changes: dict[str, deque[float]] = {}


def _count_change(token: str) -> None:
    now = time.monotonic()
    if len(_changes) > 1000:
        for old in [t for t, times in _changes.items() if not times or times[-1] < now - WINDOW]:
            del _changes[old]
    times = _changes.setdefault(token, deque())
    while times and times[0] < now - WINDOW:
        times.popleft()
    if len(times) >= MAX_CHANGES:
        raise HTTPException(429, tr("Too many changes at once. Try again in a few minutes."))
    times.append(now)


def _private(response: Response) -> None:
    response.headers["Cache-Control"] = "no-store"
    response.headers["X-Robots-Tag"] = "noindex, nofollow"
    response.headers["Referrer-Policy"] = "no-referrer"


def visitor(kind: str | None = None):
    """The link that a visitor came by. Its token is the only thing they need; no login."""

    def get(token: str, request: Request, response: Response, session: Session = Depends(get_session)) -> PublicLink:
        _private(response)
        link = session.get(PublicLink, token)
        if link is None or (kind is not None and link.kind != kind):
            raise HTTPException(404, tr(GONE))
        if request.method not in ("GET", "HEAD"):
            _count_change(token)
        return link

    return get


# A visitor's own key: made when they first answer and kept in their browser, so that they
# can change their answer later while others with the same link can't.
VisitorKey = Header(None, alias="X-Open-Key", max_length=100)


def new_key() -> str:
    return secrets.token_urlsafe(12)


def show(session: Session, link: PublicLink, key: str | None = None) -> dict:
    page = _pages[link.kind](session, link, key) if link.kind in _pages else None
    if page is None:
        raise HTTPException(404, tr(GONE))
    return {"kind": link.kind, "title": page.title, "data": page.data}


open_api = APIRouter(prefix="/api/open")


@open_api.get("/{token}")
def open_link(link: PublicLink = Depends(visitor()), key: str | None = VisitorKey, session: Session = Depends(get_session)):
    return show(session, link, key)


def preview(session: Session, link: PublicLink) -> dict | None:
    """What the guest site keeps: the page as someone sees it who opens the link for the first time."""
    page = _pages[link.kind](session, link, None) if link.kind in _pages else None
    if page is None:
        return None
    return {"title": page.title, "description": page.description, "show": {"kind": link.kind, "title": page.title, "data": page.data}}


def render(template: str, session: Session, token: str) -> Response:
    """open.html with the page's title filled in, so that a link sent in a chat gets a proper preview."""
    link = session.get(PublicLink, token)
    page = preview(session, link) if link is not None else None
    response = Response(fill_head(template, page), media_type="text/html", status_code=200 if page else 404)
    _private(response)
    response.headers["X-Frame-Options"] = "DENY"
    return response


def fill_head(template: str, page: dict | None) -> str:
    # The guest site does the same (guest/guest_site.py).
    if page is None:
        return template
    title, text = html.escape(page["title"]), html.escape(page["description"])
    head = f'<title>{title}</title><meta property="og:title" content="{title}" /><meta property="og:type" content="website" />'
    if text:
        head += f'<meta name="description" content="{text}" /><meta property="og:description" content="{text}" />'
    return template.replace("<title>TUDU</title>", head, 1)
