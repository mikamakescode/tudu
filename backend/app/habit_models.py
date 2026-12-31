"""Tables and bodies for habits, stars, rewards and trophies (see habit_routes.py)."""

import re
from datetime import date, datetime

from pydantic import field_validator
from sqlalchemy import JSON, Column
from sqlmodel import Field, SQLModel, UniqueConstraint

from .event_props import zone_ok
from .i18n import tr
from .models import utcnow

LEVELS = ("target", "floor")


class PersonFields(SQLModel):
    """Someone in the family. They need no account of their own."""
    name: str = Field(min_length=1, max_length=60)
    icon: str = Field(default="", max_length=32)


class Person(PersonFields, table=True):
    id: int | None = Field(default=None, primary_key=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    # The person whose account this is. Made by itself; can't be removed.
    is_me: bool = False
    sort_order: int = 0
    created_at: datetime = Field(default_factory=utcnow)


class PersonUpdate(SQLModel):
    name: str | None = Field(default=None, min_length=1, max_length=60)
    icon: str | None = Field(default=None, max_length=32)


def _check_days(v: str | None) -> str | None:
    if v is None:
        return v
    if not v or any(c not in "0123456" for c in v):
        raise ValueError("days must be some of 0 (Monday) to 6 (Sunday)")
    return "".join(sorted(set(v)))


def _check_link(v: str | None) -> str | None:
    if v and not v.startswith(("https://", "http://")):
        raise ValueError(tr("The link must start with https://"))
    return v


def _check_time(v: str | None) -> str | None:
    if v and not re.fullmatch(r"([01]\d|2[0-3]):[0-5]\d", v):
        raise ValueError(tr("The time must look like 07:30"))
    return v


def _check_zone(v: str | None) -> str | None:
    if v and not zone_ok(v):
        raise ValueError(tr("Unknown time zone"))
    return v


class HabitStep(SQLModel):
    """A part of a timed habit, such as "Body scan", with a bell when it is over."""
    name: str = Field(min_length=1, max_length=80)
    minutes: int = Field(ge=1, le=240)


class HabitFields(SQLModel):
    title: str = Field(min_length=1, max_length=120)
    icon: str = Field(default="", max_length=32)
    # What counts on a good day ("15 minutes"), and the least that still counts ("one page").
    # Without a floor there is just one way to tick it.
    target: str = Field(default="", max_length=120)
    floor: str = Field(default="", max_length=120)
    # Which weekdays, 0 = Monday. With per_week, any day will do, that many times a week.
    days: str = Field(default="0123456", max_length=7)
    per_week: int = Field(default=0, ge=0, le=7)
    # Done with a Start button and a timer, such as meditation. 0: just ticked. With steps, this is
    # their sum (see habit_routes.py). Stopping early after floor_minutes counts as a bad day.
    minutes: int = Field(default=0, ge=0, le=1440)
    floor_minutes: int = Field(default=0, ge=0, le=1440)
    steps: list[HabitStep] = Field(default_factory=list, max_length=20)
    # A guided recording or video. The timer rings no bells then.
    link: str = Field(default="", max_length=500)
    # "07:30" to be reminded on the days it is planned, by the clock of this time zone. "": not.
    remind_at: str = Field(default="", max_length=5)
    remind_tz: str = Field(default="", max_length=60)

    _v_days = field_validator("days")(_check_days)
    _v_link = field_validator("link")(_check_link)
    _v_time = field_validator("remind_at")(_check_time)
    _v_zone = field_validator("remind_tz")(_check_zone)


class Habit(HabitFields, table=True):
    id: int | None = Field(default=None, primary_key=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    person_id: int = Field(index=True)
    # The default is what habits from before there were steps get (see db.upgrade).
    steps: list = Field(default_factory=list, sa_column=Column(JSON, nullable=False, default="[]"))
    # The last day a reminder was sent to the browsers.
    reminded_on: date | None = None
    started_on: date
    # Set while the habit is taking a break. Breaks don't count in the statistics.
    paused_on: date | None = None
    sort_order: int = 0
    created_at: datetime = Field(default_factory=utcnow)


class HabitCreate(HabitFields):
    person_id: int


class HabitUpdate(SQLModel):
    title: str | None = Field(default=None, min_length=1, max_length=120)
    icon: str | None = Field(default=None, max_length=32)
    target: str | None = Field(default=None, max_length=120)
    floor: str | None = Field(default=None, max_length=120)
    days: str | None = Field(default=None, max_length=7)
    per_week: int | None = Field(default=None, ge=0, le=7)
    minutes: int | None = Field(default=None, ge=0, le=1440)
    floor_minutes: int | None = Field(default=None, ge=0, le=1440)
    steps: list[HabitStep] | None = Field(default=None, max_length=20)
    link: str | None = Field(default=None, max_length=500)
    remind_at: str | None = Field(default=None, max_length=5)
    remind_tz: str | None = Field(default=None, max_length=60)
    paused: bool | None = None

    _v_days = field_validator("days")(_check_days)
    _v_link = field_validator("link")(_check_link)
    _v_time = field_validator("remind_at")(_check_time)
    _v_zone = field_validator("remind_tz")(_check_zone)


class HabitBreak(SQLModel, table=True):
    """A break that is over: first and last day without the habit."""
    id: int | None = Field(default=None, primary_key=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    habit_id: int = Field(index=True)
    first: date
    last: date


class HabitDay(SQLModel, table=True):
    """A day somebody showed up: reached the target, or at least the bad-day floor."""
    __table_args__ = (UniqueConstraint("habit_id", "day"),)
    id: int | None = Field(default=None, primary_key=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    habit_id: int = Field(index=True)
    day: date
    level: str = Field(max_length=10)


class HabitDaySet(SQLModel):
    # None: not done after all.
    level: str | None = None

    @field_validator("level")
    @classmethod
    def _v_level(cls, v):
        if v is not None and v not in LEVELS:
            raise ValueError("level must be target or floor")
        return v


class Star(SQLModel, table=True):
    """Stars coming in (+1 for a habit day or a chore) or spent (-20 for a reward). The jar is their sum."""
    id: int | None = Field(default=None, primary_key=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    person_id: int = Field(index=True)
    amount: int
    day: date
    text: str = Field(max_length=200)
    # The habit it was earned with, while that exists. Deleting a habit keeps its stars.
    habit_id: int | None = Field(default=None, index=True)
    # The chore it was earned with (see cleaning_models.py), likewise.
    chore_id: int | None = Field(default=None, index=True)
    trophy_id: int | None = Field(default=None, index=True)
    created_at: datetime = Field(default_factory=utcnow)


class RewardFields(SQLModel):
    title: str = Field(min_length=1, max_length=120)
    icon: str = Field(default="", max_length=32)
    price: int = Field(default=20, ge=1, le=10_000)
    # What the trophy says, such as "Cat Keeper". Empty uses the reward's title.
    trophy: str = Field(default="", max_length=120)


class Reward(RewardFields, table=True):
    id: int | None = Field(default=None, primary_key=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    person_id: int = Field(index=True)
    created_at: datetime = Field(default_factory=utcnow)


class RewardCreate(RewardFields):
    person_id: int


class RewardUpdate(SQLModel):
    title: str | None = Field(default=None, min_length=1, max_length=120)
    icon: str | None = Field(default=None, max_length=32)
    price: int | None = Field(default=None, ge=1, le=10_000)
    trophy: str | None = Field(default=None, max_length=120)


class Trophy(SQLModel, table=True):
    """Won with stars, and kept when the stars are spent."""
    id: int | None = Field(default=None, primary_key=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    person_id: int = Field(index=True)
    title: str = Field(max_length=120)
    icon: str = Field(default="", max_length=32)
    # The reward it came with, and the day.
    reward: str = Field(default="", max_length=120)
    day: date
    created_at: datetime = Field(default_factory=utcnow)


# ---------- Answers ----------

class Rate(SQLModel):
    """"24 of 30 days": days shown up, out of the days it was planned."""
    shown: int
    due: int


class HabitRead(HabitFields):
    id: int
    person_id: int
    started_on: date
    paused: bool
    # The last 30 days.
    rate: Rate
    # The last 100 days: day -> "target" or "floor".
    recent: dict[str, str]


class PersonRead(PersonFields):
    id: int
    is_me: bool
    stars: int


class RewardRead(RewardFields):
    id: int
    person_id: int


class TrophyRead(SQLModel):
    id: int
    person_id: int
    title: str
    icon: str
    reward: str
    day: date


class Family(SQLModel):
    """Everything the apps show; each change answers with all of it again."""
    people: list[PersonRead]
    habits: list[HabitRead]
    rewards: list[RewardRead]
    trophies: list[TrophyRead]


class MonthRate(Rate):
    month: str


class HabitStats(SQLModel):
    total: int
    # How many of those reached the target, not just the floor.
    target: int
    # The last 12 months, oldest first, from when it started.
    months: list[MonthRate]
    # Monday to Sunday, the last year. For "N times a week" there's no planned day, so due is 0.
    weekdays: list[Rate]


class StarRead(SQLModel):
    id: int
    amount: int
    day: date
    text: str
    # Set on a reward that can still be handed back.
    trophy_id: int | None = None
