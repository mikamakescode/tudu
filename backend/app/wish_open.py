"""What people without an account see of a wish list, and how they reserve a wish.

The page itself (OpenPage.data) never says that anything is reserved: the owner of the list
may well open their own link, and the guest site keeps a copy of that data. What is taken is
only answered by /taken, which the page asks for once the visitor has said they are here to
give. Nobody is told who reserved what; it isn't even stored.
"""

import hashlib

from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy import func, update
from sqlmodel import Field, Session, SQLModel, col, select

from .db import get_session
from .models import PublicLink
from .public_links import OpenPage, VisitorKey, new_key, open_page, visitor
from .wish_models import Wish, WishList, WishReservation
from .wish_routes import LINK_KIND, picture_response, visible

wish_open_api = APIRouter(prefix="/api/open")


@open_page(LINK_KIND)
def show_wishlist(session: Session, link: PublicLink, key: str | None) -> OpenPage | None:
    w = session.get(WishList, link.target_id)
    if w is None:
        return None
    wishes = [x for x in visible(session, w.id) if not x.received]
    return OpenPage(
        title=w.title,
        description="A wish list. Open it to see the wishes and reserve one.",
        data={
            "title": w.title, "icon": w.icon, "note": w.note, "day": w.day.isoformat() if w.day else None,
            "wishes": [
                x.model_dump(include={"id", "title", "note", "url", "price", "currency", "quantity", "favourite", "image"})
                for x in wishes
            ],
        },
    )


class MyReservation(SQLModel):
    wish_id: int
    title: str
    count: int
    # The wish is no longer on the list: "received" or "removed".
    gone: str = ""


class Taken(SQLModel):
    # How many of each wish are reserved, by its id. Wishes nobody has reserved are left out.
    taken: dict[int, int] = {}
    mine: list[MyReservation] = []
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


def _hash(*parts: object) -> str:
    return hashlib.sha256("\n".join(str(p) for p in parts).encode()).hexdigest()


def _word(wish_id: int, word: str) -> str:
    word = " ".join(word.split()).casefold()
    return _hash("word", wish_id, word) if word else ""


def _taken(session: Session, link: PublicLink, guest: str) -> Taken:
    here = WishReservation.list_id == link.target_id
    taken = session.exec(
        select(WishReservation.wish_id, func.sum(WishReservation.count)).where(here).group_by(col(WishReservation.wish_id))
    ).all()
    mine = session.exec(
        select(WishReservation, Wish).where(here, WishReservation.guest == guest, Wish.id == WishReservation.wish_id)
        .order_by(col(WishReservation.id))
    ).all()
    return Taken(
        taken=dict(taken),
        mine=[
            MyReservation(wish_id=w.id, title=w.title, count=r.count, gone="removed" if w.removed else "received" if w.received else "")
            for r, w in mine
        ],
    )


def _drop(session: Session, found: list[WishReservation]) -> None:
    for r in found:
        session.delete(r)
    session.flush()
    # A deleted wish was only kept for whoever had reserved it.
    for wish_id in {r.wish_id for r in found}:
        wish = session.get(Wish, wish_id)
        if wish is not None and wish.removed and not session.exec(
            select(WishReservation.id).where(WishReservation.wish_id == wish_id)
        ).first():
            session.delete(wish)


@wish_open_api.get("/{token}/taken", response_model=Taken)
def get_taken(
    link: PublicLink = Depends(visitor(LINK_KIND)), key: str | None = VisitorKey, session: Session = Depends(get_session)
):
    return _taken(session, link, _hash("guest", key) if key else "")


@wish_open_api.post("/{token}/reserve", response_model=Taken)
def reserve(
    body: Reserve,
    link: PublicLink = Depends(visitor(LINK_KIND)),
    key: str | None = VisitorKey,
    session: Session = Depends(get_session),
):
    fresh = None if key else new_key()
    guest = _hash("guest", key or fresh)
    # Writing first takes SQLite's lock, so two people can't reserve the last one at once.
    session.exec(update(Wish).where(Wish.id == body.wish_id).values(quantity=Wish.quantity))
    wish = session.get(Wish, body.wish_id)
    if wish is None or wish.list_id != link.target_id:
        raise HTTPException(404, "This wish is no longer on the list")
    mine = session.exec(
        select(WishReservation).where(WishReservation.wish_id == wish.id, WishReservation.guest == guest)
    ).first()
    if body.count == 0:
        _drop(session, [mine] if mine else [])
    else:
        if wish.removed or wish.received:
            raise HTTPException(409, "This wish is no longer on the list")
        others = session.exec(
            select(func.coalesce(func.sum(WishReservation.count), 0))
            .where(WishReservation.wish_id == wish.id, WishReservation.guest != guest)
        ).one()
        if others + body.count > wish.quantity:
            raise HTTPException(409, "Someone else has just reserved this one")
        mine = mine or WishReservation(wish_id=wish.id, list_id=wish.list_id, guest=guest)
        mine.count = body.count
        mine.word = _word(wish.id, body.word) or mine.word
        session.add(mine)
    session.commit()
    answer = _taken(session, link, guest)
    answer.key = fresh
    return answer


@wish_open_api.post("/{token}/undo", response_model=Taken)
def undo(
    body: Undo,
    link: PublicLink = Depends(visitor(LINK_KIND)),
    key: str | None = VisitorKey,
    session: Session = Depends(get_session),
):
    """Take back a reservation made on another device, with the word chosen then."""
    word = _word(body.wish_id, body.word)
    found = session.exec(select(WishReservation).where(
        WishReservation.wish_id == body.wish_id, WishReservation.list_id == link.target_id,
        WishReservation.word == word, WishReservation.word != "",
    )).all()
    if not found:
        raise HTTPException(404, "That isn't the word used for this wish")
    _drop(session, list(found))
    session.commit()
    return _taken(session, link, _hash("guest", key) if key else "")


@wish_open_api.get("/{token}/pictures/{name}")
def open_picture(name: str, link: PublicLink = Depends(visitor(LINK_KIND)), session: Session = Depends(get_session)):
    wish = session.exec(select(Wish).where(
        Wish.list_id == link.target_id, Wish.image == name, Wish.received == False, Wish.removed == False,  # noqa: E712
    )).first()
    return picture_response(wish.image if wish else "")
