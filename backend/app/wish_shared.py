"""The /api/shared-wishlists endpoints: wish lists other accounts here share with you.

You see what is taken, but not by whom. The owner of a list is never let in here: it is only
for the people it is shared with, and a list can't be shared with its owner.
"""

from fastapi import APIRouter, Depends, HTTPException
from sqlmodel import Field, Session, SQLModel, col, select

from .auth import require_auth
from .db import get_session
from .i18n import tr
from .models import User
from .wish_giving import Taken, account_guest, change, taken
from .wish_models import Wish, WishFields, WishList, WishListFields, WishListShare
from .wish_routes import picture_response, visible

shared_wish_api = APIRouter(prefix="/api/shared-wishlists", dependencies=[Depends(require_auth)])


class SharedWish(WishFields):
    id: int
    image: str


class SharedWishList(WishListFields, Taken):
    id: int
    owner: str
    wishes: list[SharedWish] = []


class Give(SQLModel):
    wish_id: int
    # How many; 0 changes your mind.
    count: int = Field(default=1, ge=0, le=99)


def _shared(list_id: int, user: User = Depends(require_auth), session: Session = Depends(get_session)) -> WishList:
    w = session.get(WishList, list_id)
    if w is None or w.user_id == user.id or session.get(WishListShare, (list_id, user.id)) is None:
        raise HTTPException(404, tr("This list is no longer shared with you"))
    return w


def _read(session: Session, w: WishList, user: User) -> SharedWishList:
    owner = session.get(User, w.user_id)
    return SharedWishList(
        **w.model_dump(include={"id", "title", "icon", "note", "day", "prioritized"}),
        owner=owner.username if owner else "",
        wishes=[SharedWish(**x.model_dump()) for x in visible(session, w) if not x.received],
        **taken(session, w.id, account_guest(user.id)).model_dump(),
    )


@shared_wish_api.get("", response_model=list[SharedWishList])
def list_shared(session: Session = Depends(get_session), user: User = Depends(require_auth)):
    found = session.exec(
        select(WishList).where(WishListShare.user_id == user.id, WishList.id == WishListShare.list_id, WishList.user_id != user.id)
        .order_by(col(WishList.id))
    ).all()
    return [_read(session, w, user) for w in found]


@shared_wish_api.post("/{list_id}/reserve", response_model=SharedWishList)
def give(body: Give, w: WishList = Depends(_shared), session: Session = Depends(get_session), user: User = Depends(require_auth)):
    change(session, w.id, account_guest(user.id), body.wish_id, body.count)
    session.commit()
    return _read(session, w, user)


@shared_wish_api.get("/{list_id}/pictures/{name}")
def shared_picture(name: str, w: WishList = Depends(_shared), session: Session = Depends(get_session)):
    wish = session.exec(select(Wish).where(
        Wish.list_id == w.id, Wish.image == name, Wish.received == False, Wish.removed == False,  # noqa: E712
    )).first()
    return picture_response(wish.image if wish else "")
