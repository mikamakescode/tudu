"""Reserving wishes: the same for people with the link and for accounts a list is shared with.

A reservation counts for everyone, so a gift can't be taken twice. The owner of the list must
not find out, so nothing that answers to the owner may use taken().
"""

import hashlib

from fastapi import HTTPException
from sqlalchemy import func, update
from sqlmodel import Session, SQLModel, col, select

from .i18n import tr
from .wish_models import Wish, WishReservation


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


def hashed(*parts: object) -> str:
    return hashlib.sha256("\n".join(str(p) for p in parts).encode()).hexdigest()


def hashed_word(wish_id: int, word: str) -> str:
    """A guest's own word, to undo with; case and extra spaces don't matter."""
    word = " ".join(word.split()).casefold()
    return hashed("word", wish_id, word) if word else ""


def account_guest(user_id: int) -> str:
    """Someone with an account here, as a guest."""
    return hashed("account", user_id)


def taken(session: Session, list_id: int, guest: str) -> Taken:
    """What is reserved on a list, and which of it by this guest. Never for the owner's eyes."""
    here = WishReservation.list_id == list_id
    counts = session.exec(
        select(WishReservation.wish_id, func.sum(WishReservation.count)).where(here).group_by(col(WishReservation.wish_id))
    ).all()
    mine = session.exec(
        select(WishReservation, Wish).where(here, WishReservation.guest == guest, Wish.id == WishReservation.wish_id)
        .order_by(col(WishReservation.id))
    ).all()
    return Taken(
        taken=dict(counts),
        mine=[
            MyReservation(wish_id=w.id, title=w.title, count=r.count, gone="removed" if w.removed else "received" if w.received else "")
            for r, w in mine
        ],
    )


def drop(session: Session, found: list[WishReservation]) -> None:
    """Take reservations back. Doesn't commit."""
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


def change(session: Session, list_id: int, guest: str, wish_id: int, count: int, word: str = "") -> None:
    """This guest gives `count` of a wish; 0 takes it back. Doesn't commit."""
    # Writing first takes SQLite's lock, so two people can't reserve the last one at once.
    session.exec(update(Wish).where(Wish.id == wish_id).values(quantity=Wish.quantity))
    wish = session.get(Wish, wish_id)
    if wish is None or wish.list_id != list_id:
        raise HTTPException(404, tr("This wish is no longer on the list"))
    mine = session.exec(
        select(WishReservation).where(WishReservation.wish_id == wish.id, WishReservation.guest == guest)
    ).first()
    if count == 0:
        drop(session, [mine] if mine else [])
    else:
        if wish.removed or wish.received:
            raise HTTPException(409, tr("This wish is no longer on the list"))
        others = session.exec(
            select(func.coalesce(func.sum(WishReservation.count), 0))
            .where(WishReservation.wish_id == wish.id, WishReservation.guest != guest)
        ).one()
        if others + count > wish.quantity:
            raise HTTPException(409, tr("Someone else has just reserved this one"))
        mine = mine or WishReservation(wish_id=wish.id, list_id=wish.list_id, guest=guest)
        mine.count = count
        mine.word = hashed_word(wish.id, word) or mine.word
        session.add(mine)
