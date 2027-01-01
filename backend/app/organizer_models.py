"""Tables and bodies for the home organizer (see organizer_routes.py)."""

from datetime import date, datetime
from typing import Literal, get_args

from pydantic import field_validator, model_validator
from sqlmodel import Field, SQLModel

from .models import utcnow

# What matters about a place when choosing what to keep there.
Trait = Literal["damp", "cold", "hot", "far", "safe"]
TRAITS = get_args(Trait)
# Where a room is in the house. Empty: not chosen, so its name decides (see organizer_routes.floor_of).
Floor = Literal["", "attic", "upstairs", "ground", "basement", "outside"]
# A thing on its way out of the house. Empty: it stays.
Leaving = Literal["", "sell", "give", "toss"]
MAX_PLAN = 200


class PlaceFields(SQLModel):
    name: str = Field(min_length=1, max_length=80)
    icon: str = Field(default="", max_length=32)
    note: str = Field(default="", max_length=1000)
    # The space inside, in whole centimetres.
    width_cm: int | None = Field(default=None, ge=1, le=5000)
    height_cm: int | None = Field(default=None, ge=1, le=5000)
    depth_cm: int | None = Field(default=None, ge=1, le=5000)


class StoragePlace(PlaceFields, table=True):
    """A room, or a spot inside a room or another spot: a closet, a shelf, a box on the shelf."""
    __tablename__ = "storage_place"
    id: int | None = Field(default=None, primary_key=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    # None: a room.
    parent_id: int | None = Field(default=None, index=True)
    # Comma-separated.
    traits: str = Field(default="", max_length=60)
    floor: str = Field(default="", max_length=10)
    # A room's spot on its floor, see RoomSpot. wide 0: not arranged, so it goes where there is space.
    at_col: int = 0
    at_row: int = 0
    wide: int = 0
    high: int = 0
    # The overhaul: the day it was last gone through, and the task that plans it.
    tidied_on: date | None = None
    task_id: int | None = None
    created_at: datetime = Field(default_factory=utcnow)


class ThingFields(SQLModel):
    name: str = Field(min_length=1, max_length=120)
    note: str = Field(default="", max_length=1000)
    leaving: Leaving = Field(default="", max_length=10)
    lent_to: str = Field(default="", max_length=80)
    lent_on: date | None = None


class StoredThing(SQLModel, table=True):
    __tablename__ = "stored_thing"
    id: int | None = Field(default=None, primary_key=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    # None: it has no place yet.
    place_id: int | None = Field(default=None, index=True)
    name: str = Field(max_length=120)
    note: str = Field(default="", max_length=1000)
    leaving: str = Field(default="", max_length=10)
    lent_to: str = Field(default="", max_length=80)
    lent_on: date | None = None
    # The day it left the house. It is only kept to count.
    gone_on: date | None = None
    created_at: datetime = Field(default_factory=utcnow)


class StoragePicture(SQLModel, table=True):
    """A picture of a place; the file itself is in the data folder."""
    __tablename__ = "storage_picture"
    # Never give a deleted picture's number to a new one: apps keep pictures by number.
    __table_args__ = {"sqlite_autoincrement": True}
    id: int | None = Field(default=None, primary_key=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    place_id: int = Field(index=True)
    mime: str = Field(max_length=40)
    caption: str = Field(default="", max_length=300)
    created_at: datetime = Field(default_factory=utcnow)


class IdeaFields(SQLModel):
    title: str = Field(min_length=1, max_length=120)
    text: str = Field(default="", max_length=2000)
    # What to get for it. Empty: nothing.
    buy: str = Field(default="", max_length=300)


class StorageIdea(IdeaFields, table=True):
    """A storage idea the person kept."""
    __tablename__ = "storage_idea"
    id: int | None = Field(default=None, primary_key=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    place_id: int = Field(index=True)
    done: bool = False
    created_at: datetime = Field(default_factory=utcnow)


# ---------- Bodies ----------

def _each_once(v):
    return None if v is None else [t for t in TRAITS if t in v]


def _named(v):
    if v is not None and not v.strip():
        raise ValueError("it needs a name")
    return v.strip() if v else v


class PlaceCreate(PlaceFields):
    parent_id: int | None = None
    traits: list[Trait] = []
    floor: Floor = ""

    _name = field_validator("name")(_named)
    _traits = field_validator("traits")(_each_once)


class PlaceUpdate(SQLModel):
    """Leave out what stays the same. A parent_id of null makes it a room; a size of null takes it away."""
    name: str | None = Field(default=None, min_length=1, max_length=80)
    icon: str | None = Field(default=None, max_length=32)
    note: str | None = Field(default=None, max_length=1000)
    width_cm: int | None = Field(default=None, ge=1, le=5000)
    height_cm: int | None = Field(default=None, ge=1, le=5000)
    depth_cm: int | None = Field(default=None, ge=1, le=5000)
    parent_id: int | None = None
    traits: list[Trait] | None = None
    floor: Floor | None = None

    _name = field_validator("name")(_named)
    _traits = field_validator("traits")(_each_once)


# A floor is this many columns wide; a room takes at least two.
COLUMNS = 6


class RoomSpot(SQLModel):
    """Where a room is drawn in the house, and how big: columns from the left, rows from the top."""
    id: int
    floor: Literal["attic", "upstairs", "ground", "basement", "outside"]
    at_col: int = Field(ge=0, le=COLUMNS - 2)
    at_row: int = Field(ge=0, le=500)
    wide: int = Field(ge=2, le=COLUMNS)
    high: int = Field(ge=1, le=3)

    @model_validator(mode="after")
    def _fits(self):
        if self.at_col + self.wide > COLUMNS:
            raise ValueError("it sticks out of the house")
        return self


class HouseUpdate(SQLModel):
    rooms: list[RoomSpot] = Field(min_length=1, max_length=300)


class ThingsCreate(SQLModel):
    """One thing or several at once."""
    names: list[str] = Field(min_length=1, max_length=100)
    place_id: int | None = None
    # For what goes straight on the pile to sell, give away or toss.
    leaving: Leaving = ""

    @field_validator("names")
    @classmethod
    def _v_names(cls, v):
        names = [n.strip()[:120] for n in v if n.strip()]
        if not names:
            raise ValueError("it needs a name")
        return names


class ThingUpdate(SQLModel):
    """Leave out what stays the same. A place_id of null means it has no place."""
    name: str | None = Field(default=None, min_length=1, max_length=120)
    note: str | None = Field(default=None, max_length=1000)
    leaving: Leaving | None = None
    lent_to: str | None = Field(default=None, max_length=80)
    lent_on: date | None = None
    place_id: int | None = None

    _name = field_validator("name")(_named)


class GoneUpdate(SQLModel):
    """These things have left the house, or came back after all."""
    thing_ids: list[int] = Field(min_length=1, max_length=300)
    gone: bool = True


class TidiedUpdate(SQLModel):
    done: bool


class OverhaulPlan(SQLModel):
    """One place after the other, each as a task on its own day."""
    place_ids: list[int] = Field(min_length=1, max_length=MAX_PLAN)
    start: date
    every_days: int = Field(default=7, ge=1, le=60)


class DecideAsk(SQLModel):
    thing_ids: list[int] = Field(min_length=1, max_length=300)
    wish: str = Field(default="", max_length=1000)


class Pack(SQLModel):
    """Put things together: into a place that is there, or into a new box."""
    thing_ids: list[int] = Field(min_length=1, max_length=300)
    into: int | None = None
    # For a new box: its name, and the place it goes in.
    name: str = Field(default="", max_length=80)
    icon: str = Field(default="📦", max_length=32)
    note: str = Field(default="", max_length=1000)
    parent_id: int | None = None


class IdeaCreate(IdeaFields):
    place_id: int


class IdeaUpdate(SQLModel):
    done: bool


class CaptionUpdate(SQLModel):
    caption: str = Field(max_length=300)


class SortAsk(SQLModel):
    """Which things to sort into boxes. Left empty: those without a place."""
    thing_ids: list[int] = Field(default_factory=list, max_length=300)
    wish: str = Field(default="", max_length=1000)


class IdeasAsk(SQLModel):
    place_id: int
    wish: str = Field(default="", max_length=1000)
    budget: Literal["free", "little", "any"] = "little"
    # Let the AI look at the newest picture of the place.
    look: bool = False


# ---------- Answers ----------

class PlaceRead(PlaceFields):
    id: int
    parent_id: int | None = None
    traits: list[str] = []
    # Always known for a room; empty for what is inside one.
    floor: str = ""
    # A room's place in the drawing of the house, always without overlaps; all 0 for what is inside one.
    at_col: int = 0
    at_row: int = 0
    wide: int = 0
    high: int = 0
    # The day it was last gone through: marked here, or by ticking its task.
    tidied_on: date | None = None
    # The day it is planned for, and that task, while it isn't done.
    planned_on: date | None = None
    task_id: int | None = None


class ThingRead(ThingFields):
    id: int
    place_id: int | None = None


class PictureRead(SQLModel):
    id: int
    place_id: int
    caption: str = ""


class IdeaRead(IdeaFields):
    id: int
    place_id: int
    done: bool = False


class Gone(SQLModel):
    """How many things left the house in a year."""
    year: int
    sell: int = 0
    give: int = 0
    toss: int = 0


class Organizer(SQLModel):
    """Everything the apps show; each change answers with all of it again."""
    places: list[PlaceRead]
    things: list[ThingRead]
    pictures: list[PictureRead]
    ideas: list[IdeaRead]
    # This year.
    gone: Gone
    # Whether an AI server is set up for sorting and storage ideas.
    ai: bool


class NewPlace(SQLModel):
    name: str
    icon: str
    # For a room.
    floor: str = ""


class Starters(SQLModel):
    """Names to start from: rooms (those in Cleaning first), and spots inside them."""
    rooms: list[NewPlace]
    spots: list[NewPlace]


class Box(SQLModel):
    """Things that belong together, and where they go."""
    name: str
    icon: str = "📦"
    thing_ids: list[int]
    # A place that is there already: the one to put them in, or the one the new box goes in.
    place_id: int | None = None
    # Put them straight into place_id, without a new box.
    straight: bool = False
    why: str = ""
    # How to pack or label it.
    tip: str = ""


class BoxPlan(SQLModel):
    summary: str
    boxes: list[Box]
    # Things the AI left out.
    left: list[int]


class Verdict(SQLModel):
    thing_id: int
    # Empty: keep it.
    leaving: Leaving = ""
    why: str = ""


class Verdicts(SQLModel):
    verdicts: list[Verdict]


class Ideas(SQLModel):
    summary: str
    ideas: list[IdeaFields]
