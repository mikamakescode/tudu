"""Tables and bodies for the cleaning schedule (see cleaning_routes.py)."""

from datetime import date, datetime

from pydantic import field_validator
from sqlmodel import Field, SQLModel, UniqueConstraint

from .models import ChatPerson, _check_time, utcnow

MAX_DAYS = 730


class RoomFields(SQLModel):
    name: str = Field(min_length=1, max_length=60)
    icon: str = Field(default="", max_length=32)
    # Which of the ready-made rooms it started from ("kitchen"), for more ideas later. Empty: none.
    kind: str = Field(default="", max_length=20)


class Room(RoomFields, table=True):
    __tablename__ = "cleaning_room"
    id: int | None = Field(default=None, primary_key=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    sort_order: int = 0
    created_at: datetime = Field(default_factory=utcnow)


class ChoreFields(SQLModel):
    title: str = Field(min_length=1, max_length=120)
    # Due again this many days after it was last done.
    every_days: int = Field(default=7, ge=1, le=MAX_DAYS)
    # What a tick puts in the jar.
    stars: int = Field(default=1, ge=0, le=5)


class Chore(ChoreFields, table=True):
    id: int | None = Field(default=None, primary_key=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    room_id: int = Field(index=True)
    # A day picked by hand: the first time, or "not today". It counts for as long as the chore was
    # last done on moved_after (None: never), so ticking puts it aside and unticking brings it back.
    moved_to: date | None = None
    moved_after: date | None = None
    # A time of day and a length in minutes for the coming time only. They count for as long as
    # the chore was last done on once_after, like moved_to.
    once_time: str | None = Field(default=None, max_length=5)
    once_minutes: int | None = None
    once_after: date | None = None
    added_on: date
    created_at: datetime = Field(default_factory=utcnow)


class ChoreDone(SQLModel, table=True):
    __tablename__ = "chore_done"
    __table_args__ = (UniqueConstraint("chore_id", "day"),)
    id: int | None = Field(default=None, primary_key=True)
    # Who did it, which in a shared chore needn't be its owner. They got the stars.
    user_id: int = Field(foreign_key="user.id", index=True)
    chore_id: int = Field(index=True)
    day: date


class RoomShare(SQLModel, table=True):
    """Someone with an account here who shares all chores in a room, also those added later."""
    __tablename__ = "cleaning_room_share"
    room_id: int = Field(primary_key=True)
    user_id: int = Field(primary_key=True, foreign_key="user.id", index=True)


class ChoreShare(SQLModel, table=True):
    """Someone with an account here who shares this one chore."""
    __tablename__ = "chore_share"
    chore_id: int = Field(primary_key=True)
    user_id: int = Field(primary_key=True, foreign_key="user.id", index=True)


class SharePeople(SQLModel):
    user_ids: list[int] = Field(max_length=200)


class RoomCreate(RoomFields):
    # Chores to start with. Their first days are spread out, so they don't all land on today.
    chores: list[ChoreFields] = Field(default_factory=list, max_length=40)


class RoomUpdate(SQLModel):
    name: str | None = Field(default=None, min_length=1, max_length=60)
    icon: str | None = Field(default=None, max_length=32)


class ChoreOnce(SQLModel):
    """What counts for the coming time only, and is gone once the chore is done."""
    time: str | None = Field(default=None, max_length=5)
    minutes: int | None = Field(default=None, ge=1, le=24 * 60)

    @field_validator("time")
    @classmethod
    def _v_time(cls, v):
        return _check_time(v)


class ChoreCreate(ChoreFields, ChoreOnce):
    room_id: int
    # The first time. Today when left out.
    due: date | None = None


class ChoreUpdate(ChoreOnce):
    """Leave out what stays the same. A time or minutes of null takes it away."""
    title: str | None = Field(default=None, min_length=1, max_length=120)
    every_days: int | None = Field(default=None, ge=1, le=MAX_DAYS)
    stars: int | None = Field(default=None, ge=0, le=5)
    room_id: int | None = None
    # Move the next time to this day. After that it follows its rhythm again.
    due: date | None = None


class ChoreDaySet(SQLModel):
    done: bool


# ---------- Answers ----------

class ChoreRead(ChoreFields):
    id: int
    room_id: int
    due: date
    # For the coming time only, HH:MM and how long it takes.
    time: str | None = None
    minutes: int | None = None
    # The latest days it was done, newest first.
    done: list[date]
    # Who did it on those days, when that wasn't you.
    done_by: dict[date, str] = {}
    # Accounts it is shared with by itself. Those the whole room is shared with are on the room.
    people: list[ChatPerson] = []


class RoomRead(RoomFields):
    id: int
    # Whose room it is, when someone shares it (or some of its chores) with you. Empty: your own.
    owner: str = ""
    # Accounts it is shared with. Only its owner sees them.
    people: list[ChatPerson] = []
    chores: list[ChoreRead]


class Cleaning(SQLModel):
    """Everything the apps show; each change answers with all of it again."""
    rooms: list[RoomRead]
    # The jar the stars go into: your own, the same as for habits.
    stars: int


class RoomIdea(RoomFields):
    chores: list[ChoreFields]
