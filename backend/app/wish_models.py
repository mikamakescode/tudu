"""Wish lists: the tables behind the Wishes tab, and what the API takes and answers."""

from datetime import date, datetime

from pydantic import field_validator
from sqlalchemy import UniqueConstraint
from sqlmodel import Field, SQLModel

from .i18n import tr
from .models import ChatPerson, PublicLinkRead, utcnow


def _web_address(v: str | None) -> str | None:
    """Only ordinary web addresses: the link is shown to guests, so no javascript: or file:."""
    if v is None:
        return None
    v = v.strip()
    if v and "://" not in v and "." in v.split("/")[0] and ":" not in v.split("/")[0]:
        v = f"https://{v}"
    if v and not v.lower().startswith(("http://", "https://")):
        raise ValueError(tr("The link must start with http:// or https://"))
    return v


class WishListFields(SQLModel):
    title: str = Field(min_length=1, max_length=200)
    icon: str = Field(default="", max_length=32)
    # Shown to guests at the top of the list: sizes, favourite colours, "no more mugs please".
    note: str = Field(default="", max_length=4000)
    # The birthday, wedding or Christmas it is for.
    day: date | None = None
    # The wishes are in the order they are wanted, set by dragging. Off = no order is meant.
    # The apps switch it on for new lists; older ones can't show the order, so it isn't assumed.
    prioritized: bool = False


class WishList(WishListFields, table=True):
    id: int | None = Field(default=None, primary_key=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    created_at: datetime = Field(default_factory=utcnow)
    updated_at: datetime = Field(default_factory=utcnow)


class WishListShare(SQLModel, table=True):
    """Someone with an account here who can see the list and reserve from it."""
    list_id: int = Field(primary_key=True)
    user_id: int = Field(primary_key=True, foreign_key="user.id", index=True)


class WishOrder(SQLModel):
    """The ids of the wishes, the most wanted first."""
    ids: list[int] = Field(max_length=2000)


class WishListPeople(SQLModel):
    user_ids: list[int] = Field(max_length=200)


class WishListUpdate(SQLModel):
    title: str | None = Field(default=None, min_length=1, max_length=200)
    icon: str | None = Field(default=None, max_length=32)
    note: str | None = Field(default=None, max_length=4000)
    day: date | None = None
    prioritized: bool | None = None


class WishFields(SQLModel):
    title: str = Field(min_length=1, max_length=300)
    # Size, colour, or anything else a giver should know.
    note: str = Field(default="", max_length=2000)
    url: str = Field(default="", max_length=2000)
    price: float | None = Field(default=None, ge=0, le=1e12)
    currency: str = Field(default="", max_length=10)
    quantity: int = Field(default=1, ge=1, le=99)
    # Wished for the most; shown first.
    favourite: bool = False

    @field_validator("url")
    @classmethod
    def _v_url(cls, v):
        return _web_address(v)


class Wish(WishFields, table=True):
    id: int | None = Field(default=None, primary_key=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    list_id: int = Field(index=True)
    # The picture's file name; a new picture gets a new name. Empty = no picture.
    image: str = Field(default="", max_length=60)
    # The owner has it now, so guests no longer see it.
    received: bool = False
    # Deleted by the owner. Kept until its reservations are gone, so that whoever
    # reserved it can be told.
    removed: bool = False
    # Place in the order of priority; 0 = never placed, which comes first.
    sort_order: int = 0
    created_at: datetime = Field(default_factory=utcnow)


class WishCreate(WishFields):
    # A picture on the web (from /api/wish-preview) to copy to this server.
    image_url: str = Field(default="", max_length=4000)


class WishUpdate(SQLModel):
    title: str | None = Field(default=None, min_length=1, max_length=300)
    note: str | None = Field(default=None, max_length=2000)
    url: str | None = Field(default=None, max_length=2000)
    price: float | None = Field(default=None, ge=0, le=1e12)
    currency: str | None = Field(default=None, max_length=10)
    quantity: int | None = Field(default=None, ge=1, le=99)
    favourite: bool | None = None
    received: bool | None = None
    image_url: str | None = Field(default=None, max_length=4000)

    @field_validator("url")
    @classmethod
    def _v_url(cls, v):
        return _web_address(v)


class WishReservation(SQLModel, table=True):
    """A guest is giving this wish.

    The owner of the list must never find out, so nothing behind the login reads this
    table except to delete from it. It holds no name either: `guest` and `word` are hashes.
    """
    __table_args__ = (UniqueConstraint("wish_id", "guest"),)

    id: int | None = Field(default=None, primary_key=True)
    wish_id: int = Field(index=True)
    list_id: int = Field(index=True)
    # The guest's browser, so they can change their mind.
    guest: str = Field(max_length=64, index=True)
    # A word the guest chose, to undo the reservation from another device.
    word: str = Field(default="", max_length=64)
    count: int = 1
    created_at: datetime = Field(default_factory=utcnow)


class WishRead(WishFields):
    id: int
    image: str
    received: bool
    created_at: datetime


class WishListRead(WishListFields):
    id: int
    created_at: datetime
    updated_at: datetime
    # The link people open it with; None = not shared.
    link: PublicLinkRead | None = None
    # Accounts here it is shared with.
    people: list[ChatPerson] = []
    wishes: list[WishRead] = []


class PreviewRequest(SQLModel):
    url: str = Field(min_length=1, max_length=2000)

    @field_validator("url")
    @classmethod
    def _v_url(cls, v):
        return _web_address(v)


class PreviewRead(SQLModel):
    """What a shop page says about its product. Anything not found is empty."""
    url: str
    title: str = ""
    price: float | None = None
    currency: str = ""
    image_url: str = ""


class LinkRead(PreviewRead):
    """A pasted link. The hint tells the person what they still have to fill in."""
    hint: str = ""


class PictureSearch(SQLModel):
    query: str = Field(min_length=1, max_length=300)
    # The next page has other pictures for the same words.
    page: int = Field(default=1, ge=1, le=20)


class PictureFound(SQLModel):
    """A picture on the web that may show the wish."""
    image_url: str
    # A small version, to choose by.
    thumb_url: str
    title: str = ""
    site: str = ""


class WishShop(SQLModel, table=True):
    """A shop someone saved, to search it for their wishes."""
    __table_args__ = (UniqueConstraint("user_id", "site"),)
    id: int | None = Field(default=None, primary_key=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    # "shop.dk", or "ikea.com/dk" for one country's part of it.
    site: str = Field(max_length=300)


class ShopAdd(SQLModel):
    """Any address in the shop will do."""
    url: str = Field(min_length=1, max_length=2000)

    @field_validator("url")
    @classmethod
    def _v_url(cls, v):
        return _web_address(v)


class ShopSaved(SQLModel):
    id: int
    site: str


class ShopPlace(SQLModel):
    key: str
    name: str


class ShopChoices(SQLModel):
    """Where a person can search for shops."""
    places: list[ShopPlace]
    # The one used last. "mine" = all their saved shops.
    place: str
    shops: list[ShopSaved]


class ShopSearch(SQLModel):
    query: str = Field(min_length=1, max_length=300)
    # A country, "any", or "mine" for all saved shops.
    place: str = Field(default="dk", max_length=10)
    # Only this saved shop.
    shop_id: int | None = None


class ShopFound(PreviewRead):
    """A page in a shop that may sell the wish."""
    site: str = ""


class PictureFetch(SQLModel):
    url: str = Field(min_length=1, max_length=4000)
