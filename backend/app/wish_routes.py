"""The /api/wishlists endpoints: the Wishes tab.

A person makes a list of wishes and shares its link; whoever has the link can reserve
a wish without an account (see wish_open.py). Reservations are a secret from the owner
of the list: nothing here answers with them, or behaves differently because of them.
Every change answers with the whole list.
"""

import secrets
from pathlib import Path

from fastapi import APIRouter, Depends, HTTPException, Request, Response
from sqlalchemy import delete, func
from sqlmodel import Session, col, select

from . import closed_shop, picture_search, push, shop_page, shop_search
from .auth import require_auth
from .config import settings
from .db import get_session
from .i18n import tr
from .models import ChatPerson, User, utcnow
from .public_links import drop_link, find_link, make_link, read_link
from .wish_giving import account_guest, drop
from .wish_models import (
    PictureFetch,
    PictureFound,
    PictureSearch,
    LinkRead,
    PreviewRequest,
    ShopAdd,
    ShopChoices,
    ShopFound,
    ShopPlace,
    ShopSaved,
    ShopSearch,
    Wish,
    WishCreate,
    WishList,
    WishListFields,
    WishListPeople,
    WishListRead,
    WishListShare,
    WishListUpdate,
    WishOrder,
    WishRead,
    WishReservation,
    WishShop,
    WishUpdate,
)

wish_api = APIRouter(prefix="/api", dependencies=[Depends(require_auth)])


# What links to wish lists are called among the public links.
LINK_KIND = "wishlist"


# ---------- Pictures ----------

def _picture_path(name: str) -> Path:
    return settings.data_dir / "wish-images" / name


def _keep_picture(data: bytes) -> str:
    name = secrets.token_hex(16)
    path = _picture_path(name)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)
    return name


def drop_pictures(names: list[str]) -> None:
    for name in names:
        if name:
            _picture_path(name).unlink(missing_ok=True)


def picture_response(name: str) -> Response:
    path = _picture_path(name)
    if not name or not path.exists():
        raise HTTPException(404, tr("No such picture"))
    data = path.read_bytes()
    return Response(
        data,
        media_type=shop_page.picture_type(data) or "application/octet-stream",
        headers={"Cache-Control": "private, max-age=604800", "X-Content-Type-Options": "nosniff"},
    )


# ---------- Reading and saving ----------

def visible(session: Session, w: WishList) -> list[Wish]:
    """The wishes on a list: in the owner's order, or else the ones wished for the most first."""
    order = [col(Wish.favourite).desc(), col(Wish.id)]
    if w.prioritized:
        order.insert(0, col(Wish.sort_order))
    return list(session.exec(
        select(Wish).where(Wish.list_id == w.id, Wish.removed == False).order_by(*order)  # noqa: E712
    ))


def _people(session: Session, w: WishList) -> list[ChatPerson]:
    found = session.exec(
        select(User).where(WishListShare.list_id == w.id, User.id == WishListShare.user_id).order_by(col(User.username))
    )
    return [ChatPerson(id=u.id, username=u.username) for u in found]


def _read(session: Session, w: WishList) -> WishListRead:
    return WishListRead(
        **w.model_dump(),
        link=read_link(find_link(session, LINK_KIND, w.id)),
        people=_people(session, w),
        wishes=[WishRead(**x.model_dump()) for x in visible(session, w)],
    )


def _get_list(session: Session, user: User, list_id: int) -> WishList:
    w = session.get(WishList, list_id)
    if w is None or w.user_id != user.id:
        raise HTTPException(404, tr("Wish list not found"))
    return w


def _get_wish(session: Session, user: User, wish_id: int) -> tuple[WishList, Wish]:
    wish = session.get(Wish, wish_id)
    if wish is None or wish.user_id != user.id or wish.removed:
        raise HTTPException(404, tr("Wish not found"))
    return _get_list(session, user, wish.list_id), wish


def _save(session: Session, w: WishList) -> WishListRead:
    w.updated_at = utcnow()
    session.add(w)
    session.commit()
    session.refresh(w)
    return _read(session, w)


def forget_wishes(session: Session, user_id: int) -> list[str]:
    """Drop an account's wish lists. Doesn't commit; returns the pictures to drop afterwards."""
    pictures = [n for n in session.exec(select(Wish.image).where(Wish.user_id == user_id)) if n]
    lists = select(WishList.id).where(WishList.user_id == user_id)
    session.exec(delete(WishReservation).where(col(WishReservation.list_id).in_(lists)))
    session.exec(delete(WishListShare).where(col(WishListShare.list_id).in_(lists) | (WishListShare.user_id == user_id)))
    # What they were going to give is free again.
    drop(session, list(session.exec(select(WishReservation).where(WishReservation.guest == account_guest(user_id)))))
    session.exec(delete(Wish).where(Wish.user_id == user_id))
    session.exec(delete(WishList).where(WishList.user_id == user_id))
    session.exec(delete(WishShop).where(WishShop.user_id == user_id))
    return pictures


# ---------- Lists ----------

@wish_api.get("/wishlists", response_model=list[WishListRead])
def list_wishlists(session: Session = Depends(get_session), user: User = Depends(require_auth)):
    found = session.exec(select(WishList).where(WishList.user_id == user.id).order_by(col(WishList.id))).all()
    return [_read(session, w) for w in found]


@wish_api.post("/wishlists", response_model=WishListRead, status_code=201)
def create_wishlist(body: WishListFields, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    return _save(session, WishList(**body.model_dump(), user_id=user.id))


@wish_api.get("/wishlists/{list_id}", response_model=WishListRead)
def get_wishlist(list_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    return _read(session, _get_list(session, user, list_id))


@wish_api.patch("/wishlists/{list_id}", response_model=WishListRead)
def update_wishlist(list_id: int, body: WishListUpdate, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    w = _get_list(session, user, list_id)
    changes = {k: v for k, v in body.model_dump(exclude_unset=True).items() if v is not None or k == "day"}
    w.sqlmodel_update(changes)
    return _save(session, w)


@wish_api.delete("/wishlists/{list_id}", status_code=204)
def delete_wishlist(list_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    w = _get_list(session, user, list_id)
    pictures = list(session.exec(select(Wish.image).where(Wish.list_id == w.id)))
    session.exec(delete(WishReservation).where(WishReservation.list_id == w.id))
    session.exec(delete(Wish).where(Wish.list_id == w.id))
    session.exec(delete(WishListShare).where(WishListShare.list_id == w.id))
    drop_link(session, LINK_KIND, w.id)
    session.delete(w)
    session.commit()
    drop_pictures(pictures)
    return Response(status_code=204)


@wish_api.post("/wishlists/{list_id}/start-over", status_code=204)
def start_over(list_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Forget every reservation, to use the list again next year. Doesn't say whether there were any."""
    w = _get_list(session, user, list_id)
    session.exec(delete(WishReservation).where(WishReservation.list_id == w.id))
    session.exec(delete(Wish).where(Wish.list_id == w.id, Wish.removed == True))  # noqa: E712
    session.commit()
    return Response(status_code=204)


@wish_api.post("/wishlists/{list_id}/link", response_model=WishListRead)
def share_wishlist(list_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Make the link that opens this list without an account."""
    w = _get_list(session, user, list_id)
    make_link(session, user.id, LINK_KIND, w.id)
    return _save(session, w)


@wish_api.delete("/wishlists/{list_id}/link", response_model=WishListRead)
def unshare_wishlist(list_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """The link stops working. Reservations are kept, in case the list is shared again."""
    w = _get_list(session, user, list_id)
    drop_link(session, LINK_KIND, w.id)
    return _save(session, w)


@wish_api.put("/wishlists/{list_id}/order", response_model=WishListRead)
def set_order(list_id: int, body: WishOrder, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Put the wishes in order of priority. Ones that aren't mentioned come after, as they were."""
    w = _get_list(session, user, list_id)
    place = {wish_id: i for i, wish_id in enumerate(body.ids)}
    ordered = sorted(visible(session, w), key=lambda x: place.get(x.id, len(place)))
    for i, wish in enumerate(ordered, 1):
        wish.sort_order = i
        session.add(wish)
    return _save(session, w)


@wish_api.put("/wishlists/{list_id}/people", response_model=WishListRead)
def set_people(list_id: int, body: WishListPeople, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Which accounts here can see the list and reserve from it.

    What someone reserved is kept when they are taken off, just like with a link.
    """
    w = _get_list(session, user, list_id)
    wanted = set(body.user_ids) - {user.id}
    if set(session.exec(select(User.id).where(col(User.id).in_(wanted)))) != wanted:
        raise HTTPException(404, tr("There's no such account"))
    now = set(session.exec(select(WishListShare.user_id).where(WishListShare.list_id == w.id)))
    session.exec(delete(WishListShare).where(WishListShare.list_id == w.id, col(WishListShare.user_id).in_(now - wanted)))
    for uid in wanted - now:
        session.add(WishListShare(list_id=w.id, user_id=uid))
    saved = _save(session, w)
    for uid in wanted - now:
        push.send_to(session, uid, lambda: {
            "title": saved.title, "body": tr("{username} shared a wish list with you.", username=user.username),
            "tag": f"wishes-{saved.id}", "url": f"#/wishes/shared/{saved.id}",
        })
    return saved


# ---------- Wishes ----------

@wish_api.post("/wish-preview", response_model=LinkRead)
async def preview_wish(body: PreviewRequest):
    """Name, price and picture from a shop's page, to fill in a new wish."""
    try:
        return LinkRead(**(await shop_page.preview(body.url)).model_dump())
    except shop_page.PageClosed as e:
        found = await closed_shop.look_up(body.url)
        if found is None:
            raise HTTPException(422, str(e)) from None
        return found
    except shop_page.ShopError as e:
        raise HTTPException(422, str(e)) from None


@wish_api.post("/wish-pictures", response_model=list[PictureFound])
async def find_pictures(body: PictureSearch):
    """Pictures on the web to choose from, so nobody has to go and find one."""
    try:
        return await picture_search.search(body.query, body.page)
    except picture_search.SearchError as e:
        raise HTTPException(503, str(e)) from None


_PLACES = (*shop_search.COUNTRIES, "any")


def _place_name(key: str) -> str:
    c = shop_search.COUNTRIES.get(key)
    return f"{tr(c.name)} ({c.ending})" if c else tr("Anywhere")

MOST_SHOPS = 30


def _grown_up(user: User = Depends(require_auth)) -> User:
    if user.is_child:
        raise HTTPException(403, tr("This account can't search for shops"))
    return user


def _shops(session: Session, user: User) -> list[WishShop]:
    return list(session.exec(select(WishShop).where(WishShop.user_id == user.id).order_by(col(WishShop.site))))


def _choices(session: Session, user: User) -> ShopChoices:
    shops = [ShopSaved(id=s.id, site=s.site) for s in _shops(session, user)]
    place = user.shop_place if user.shop_place in _PLACES or (user.shop_place == "mine" and shops) else "dk"
    return ShopChoices(places=[ShopPlace(key=k, name=_place_name(k)) for k in _PLACES], place=place, shops=shops)


@wish_api.get("/wish-shops", response_model=ShopChoices)
def shop_choices(session: Session = Depends(get_session), user: User = Depends(_grown_up)):
    return _choices(session, user)


@wish_api.post("/wish-shops/saved", response_model=ShopChoices, status_code=201)
def save_shop(body: ShopAdd, session: Session = Depends(get_session), user: User = Depends(_grown_up)):
    """Saves the shop an address belongs to. Saving it again changes nothing."""
    site = shop_search.site_of(body.url)
    if not site:
        raise HTTPException(422, tr("That isn't a shop's web address"))
    saved = [s.site for s in _shops(session, user)]
    if site not in saved:
        if len(saved) >= MOST_SHOPS:
            raise HTTPException(409, tr("You can save {MOST_SHOPS} shops. Remove one first.", MOST_SHOPS=MOST_SHOPS))
        session.add(WishShop(user_id=user.id, site=site))
        session.commit()
    return _choices(session, user)


@wish_api.delete("/wish-shops/saved/{shop_id}", response_model=ShopChoices)
def forget_shop(shop_id: int, session: Session = Depends(get_session), user: User = Depends(_grown_up)):
    session.exec(delete(WishShop).where(WishShop.id == shop_id, WishShop.user_id == user.id))
    session.commit()
    return _choices(session, user)


@wish_api.post("/wish-shops", response_model=list[ShopFound])
async def find_shops(body: ShopSearch, session: Session = Depends(get_session), user: User = Depends(_grown_up)):
    """Shops that may sell a wish: in a country, anywhere, or only in shops this person saved."""
    sites: list[str] = []
    if body.shop_id is not None or body.place == "mine":
        sites = [s.site for s in _shops(session, user) if body.shop_id in (None, s.id)]
        if not sites:
            raise HTTPException(404, tr("That shop isn't saved any more") if body.shop_id else tr("You haven't saved any shops yet"))
    elif body.place not in _PLACES:
        raise HTTPException(422, tr("Tudu doesn't know that country"))
    if body.shop_id is None and user.shop_place != body.place:
        user.shop_place = body.place
        session.add(user)
        session.commit()
    try:
        return await shop_search.search(body.query, body.place, sites)
    except picture_search.SearchError as e:
        raise HTTPException(503, str(e)) from None


@wish_api.post("/wish-pictures/fetch")
async def fetch_picture(body: PictureFetch):
    """The picture that was chosen. The browser can't read pictures on other sites itself."""
    data = await shop_page.picture(body.url)
    if data is None:
        raise HTTPException(422, tr("That site didn't let Tudu copy the picture"))
    return Response(data, media_type=shop_page.picture_type(data), headers={"X-Content-Type-Options": "nosniff"})


@wish_api.post("/wishlists/{list_id}/wishes", response_model=WishListRead, status_code=201)
async def add_wish(list_id: int, body: WishCreate, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    w = _get_list(session, user, list_id)
    data = await shop_page.picture(body.image_url) if body.image_url else None
    wish = Wish(**body.model_dump(exclude={"image_url"}), list_id=w.id, user_id=user.id)
    if data:
        wish.image = _keep_picture(data)
    # A new wish starts at the bottom.
    wish.sort_order = session.exec(select(func.coalesce(func.max(Wish.sort_order), 0)).where(Wish.list_id == w.id)).one() + 1
    session.add(wish)
    return _save(session, w)


@wish_api.patch("/wishes/{wish_id}", response_model=WishListRead)
async def update_wish(wish_id: int, body: WishUpdate, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    w, wish = _get_wish(session, user, wish_id)
    changes = body.model_dump(exclude_unset=True, exclude={"image_url"})
    wish.sqlmodel_update({k: v for k, v in changes.items() if v is not None or k == "price"})
    old = ""
    data = await shop_page.picture(body.image_url) if body.image_url else None
    if data:
        old, wish.image = wish.image, _keep_picture(data)
    session.add(wish)
    saved = _save(session, w)
    drop_pictures([old])
    return saved


@wish_api.delete("/wishes/{wish_id}", response_model=WishListRead)
def delete_wish(wish_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Takes a wish off the list. The answer is the same whether or not someone had reserved it."""
    w, wish = _get_wish(session, user, wish_id)
    old, wish.image, wish.removed = wish.image, "", True
    session.add(wish)
    if session.exec(select(WishReservation.id).where(WishReservation.wish_id == wish.id)).first() is None:
        session.delete(wish)
    saved = _save(session, w)
    drop_pictures([old])
    return saved


@wish_api.put("/wishes/{wish_id}/picture", response_model=WishListRead)
async def set_picture(wish_id: int, request: Request, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """The picture itself is the body."""
    w, wish = _get_wish(session, user, wish_id)
    data = await request.body()
    if len(data) > shop_page.MAX_PICTURE:
        raise HTTPException(413, tr("The picture is too big (10 MB at most)"))
    if shop_page.picture_type(data) is None:
        raise HTTPException(415, tr("Send a JPEG, PNG, WebP or GIF picture"))
    old, wish.image = wish.image, _keep_picture(data)
    session.add(wish)
    saved = _save(session, w)
    drop_pictures([old])
    return saved


@wish_api.delete("/wishes/{wish_id}/picture", response_model=WishListRead)
def remove_picture(wish_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    w, wish = _get_wish(session, user, wish_id)
    old, wish.image = wish.image, ""
    session.add(wish)
    saved = _save(session, w)
    drop_pictures([old])
    return saved


@wish_api.get("/wishes/{wish_id}/picture")
def get_picture(wish_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    return picture_response(_get_wish(session, user, wish_id)[1].image)
