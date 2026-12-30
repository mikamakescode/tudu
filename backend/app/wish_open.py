"""What people without an account see of a wish list, and how they reserve a wish.

The page itself (OpenPage.data) never says that anything is reserved: the owner of the list
may well open their own link, and the guest site keeps a copy of that data. What is taken is
only answered by /taken, which the page asks for once the visitor has said they are here to
give. Nobody is told who reserved what; it isn't even stored.
"""

from fastapi import APIRouter, Depends, HTTPException
from sqlmodel import Field, Session, SQLModel, select

from .db import get_session
from .i18n import tr
from .models import PublicLink
from .public_links import OpenPage, VisitorKey, new_key, open_page, visitor
from .wish_giving import Taken, change, drop, hashed, hashed_word, taken
from .wish_models import Wish, WishList, WishReservation
from .wish_routes import LINK_KIND, picture_response, visible

wish_open_api = APIRouter(prefix="/api/open")


@open_page(LINK_KIND)
def show_wishlist(session: Session, link: PublicLink, key: str | None) -> OpenPage | None:
    w = session.get(WishList, link.target_id)
    if w is None:
        return None
    wishes = [x for x in visible(session, w) if not x.received]
    return OpenPage(
        title=w.title,
        description=tr("A wish list. Open it to see the wishes and reserve one."),
        data={
            "title": w.title, "icon": w.icon, "note": w.note, "day": w.day.isoformat() if w.day else None,
            "prioritized": w.prioritized,
            "wishes": [
                x.model_dump(include={"id", "title", "note", "url", "price", "currency", "quantity", "favourite", "image"})
                for x in wishes
            ],
        },
    )


class OpenTaken(Taken):
    # Set when this browser got its key just now, to keep and send along from here on.
    key: str | None = None


class Reserve(SQLModel):
    wish_id: int
    # How many; 0 changes your mind.
    count: int = Field(default=1, ge=0, le=99)
    # Optional: a word to undo it with from another device.
    word: str = Field(default="", max_length=100)


class Undo(SQLModel):
    wish_id: int
    word: str = Field(min_length=1, max_length=100)


@wish_open_api.get("/{token}/taken", response_model=OpenTaken)
def get_taken(
    link: PublicLink = Depends(visitor(LINK_KIND)), key: str | None = VisitorKey, session: Session = Depends(get_session)
):
    return taken(session, link.target_id, hashed("guest", key) if key else "")


@wish_open_api.post("/{token}/reserve", response_model=OpenTaken)
def reserve(
    body: Reserve,
    link: PublicLink = Depends(visitor(LINK_KIND)),
    key: str | None = VisitorKey,
    session: Session = Depends(get_session),
):
    fresh = None if key else new_key()
    guest = hashed("guest", key or fresh)
    change(session, link.target_id, guest, body.wish_id, body.count, body.word)
    session.commit()
    return OpenTaken(**taken(session, link.target_id, guest).model_dump(), key=fresh)


@wish_open_api.post("/{token}/undo", response_model=OpenTaken)
def undo(
    body: Undo,
    link: PublicLink = Depends(visitor(LINK_KIND)),
    key: str | None = VisitorKey,
    session: Session = Depends(get_session),
):
    """Take back a reservation made on another device, with the word chosen then."""
    word = hashed_word(body.wish_id, body.word)
    found = session.exec(select(WishReservation).where(
        WishReservation.wish_id == body.wish_id, WishReservation.list_id == link.target_id,
        WishReservation.word == word, WishReservation.word != "",
    )).all()
    if not found:
        raise HTTPException(404, tr("That isn't the word used for this wish"))
    drop(session, list(found))
    session.commit()
    return taken(session, link.target_id, hashed("guest", key) if key else "")


@wish_open_api.get("/{token}/pictures/{name}")
def open_picture(name: str, link: PublicLink = Depends(visitor(LINK_KIND)), session: Session = Depends(get_session)):
    wish = session.exec(select(Wish).where(
        Wish.list_id == link.target_id, Wish.image == name, Wish.received == False, Wish.removed == False,  # noqa: E712
    )).first()
    return picture_response(wish.image if wish else "")
