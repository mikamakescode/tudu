"""Tables and bodies for the Kitchen tab (see kitchen_routes.py)."""

from datetime import date
from uuid import UUID

from pydantic import field_validator
from sqlmodel import Field, SQLModel

from .i18n import tr


class PantryLink(SQLModel, table=True):
    """Someone's PantryNanny. Its recipes, plan and list stay there; this is only the way in."""
    __tablename__ = "pantry_link"
    user_id: int = Field(foreign_key="user.id", primary_key=True)
    url: str = Field(max_length=300)
    # A device token from PantryNanny. It can be taken back there under Admin > Devices.
    token: str = Field(max_length=200)
    username: str = Field(default="", max_length=64)
    household: str = Field(default="", max_length=200)


class PantryGuest(SQLModel, table=True):
    """Someone who uses another person's PantryNanny."""
    __tablename__ = "pantry_guest"
    user_id: int = Field(foreign_key="user.id", primary_key=True)
    owner_id: int = Field(foreign_key="user.id", index=True)


class PantryLogin(SQLModel):
    url: str = Field(min_length=1, max_length=300)
    username: str = Field(min_length=1, max_length=64)
    password: str = Field(min_length=1, max_length=200)


class PantryPeople(SQLModel):
    user_ids: list[int] = Field(max_length=100)


class PantryPerson(SQLModel):
    id: int
    username: str
    # Uses this PantryNanny too.
    shared: bool
    # Has connected a PantryNanny of their own, so sharing changes nothing for them.
    own: bool


class PantryConnection(SQLModel):
    url: str = ""
    username: str = ""
    household: str = ""
    # Whose it is, when someone else shares theirs with you.
    shared_by: str = ""
    people: list[PantryPerson] = []


class ShopLine(SQLModel):
    # "2 l milk", or "milk" with the amount apart.
    text: str = Field(min_length=1, max_length=1000)
    amount: str = Field(default="", max_length=60)

    @field_validator("text")
    @classmethod
    def _written(cls, v: str) -> str:
        if not v.strip():
            raise ValueError(tr("Write what to buy"))
        return v


class ShopAdd(SQLModel):
    items: list[ShopLine] = Field(min_length=1, max_length=200)
    # What it is for, such as a project's name. PantryNanny shows it as the note.
    source: str = Field(default="", max_length=300)


class ShopChange(SQLModel):
    checked: bool | None = None
    text: str | None = Field(default=None, min_length=1, max_length=200)


class MissingAsk(SQLModel):
    start: date
    days: int = Field(default=1, ge=1, le=31)
    # Only this meal, planned on the start day.
    meal_id: UUID | None = None


# ---------- Answers ----------

class Meal(SQLModel):
    id: str
    day: date
    # breakfast, lunch, dinner, snack ...
    slot: str
    title: str
    # The recipe in PantryNanny.
    url: str = ""
    minutes: int | None = None
    note: str = ""
    cooked: bool = False
    # Ingredients that aren't in the house.
    missing: list[str] = []


class ShopItem(SQLModel):
    id: str
    name: str
    amount: str = ""
    note: str = ""
    store: str = ""
    checked: bool = False


class Kitchen(SQLModel):
    """Everything the apps show; each change answers with all of it again."""
    connected: bool = False
    # PantryNanny's own address, to open it.
    url: str = ""
    # Why the lists are empty although it's connected. The apps keep showing what they had.
    problem: str = ""
    meals: list[Meal] = []
    items: list[ShopItem] = []
    # After adding: what went on the list, and what was on it already.
    added: list[str] = []
    skipped: list[str] = []
