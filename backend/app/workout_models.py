"""Tables and bodies for the Workouts tab (see workout_routes.py)."""

from datetime import date, datetime
from typing import Literal

from pydantic import field_validator
from sqlalchemy import JSON, Column
from sqlmodel import Field, SQLModel, UniqueConstraint

from .i18n import tr
from .models import utcnow

Kind = Literal["strength", "run", "swim", "vr", "yoga", "video", "rebounder", "other"]
# What a set is counted in: kilos and repetitions, repetitions alone, or seconds.
Measure = Literal["weight", "reps", "time"]
Status = Literal["planned", "started", "done", "skipped"]
# What a suggested plan can take into account.
Goal = Literal["strength", "stamina", "flexibility", "weight", "energy", "moving"]
Level = Literal["new", "some", "experienced"]
Equipment = Literal["dumbbells", "kettlebell", "bands", "mat", "pullup", "gym", "none"]
EasyOn = Literal["knees", "back", "shoulders", "wrists", "impact"]
Effort = Literal["", "gentle", "moderate", "hard"]


def _check_link(v: str | None) -> str | None:
    if v and not v.startswith(("https://", "http://")):
        raise ValueError(tr("The link must start with https://"))
    return v


def _check_days(v: str | None) -> str | None:
    if v is not None and any(c not in "0123456" for c in v):
        raise ValueError(tr("days must be some of 0 (Monday) to 6 (Sunday)"))
    return v if v is None else "".join(sorted(set(v)))


# ---------- Routines ----------

class Exercise(SQLModel):
    """One line of a routine. The same name in two routines is the same exercise in Progress."""
    name: str = Field(min_length=1, max_length=80)
    measure: Measure = "weight"
    sets: int = Field(default=3, ge=1, le=20)
    reps: int = Field(default=0, ge=0, le=1000)
    # The weight to begin with. After the first time, last time's weights are used.
    weight: float = Field(default=0, ge=0, le=1000)
    seconds: int = Field(default=0, ge=0, le=7200)
    note: str = Field(default="", max_length=300)


class RoutineFields(SQLModel):
    name: str = Field(min_length=1, max_length=80)
    icon: str = Field(default="", max_length=32)
    kind: Kind = "strength"
    # Weekdays, 0 = Monday. Empty: no fixed day, done when it suits.
    days: str = Field(default="", max_length=7)
    # What to aim for. 0: nothing in particular.
    minutes: int = Field(default=0, ge=0, le=1440)
    metres: int = Field(default=0, ge=0, le=500_000)
    link: str = Field(default="", max_length=500)
    note: str = Field(default="", max_length=2000)
    exercises: list[Exercise] = Field(default_factory=list, max_length=40)

    @field_validator("days")
    @classmethod
    def _v_days(cls, v):
        return _check_days(v)

    @field_validator("link")
    @classmethod
    def _v_link(cls, v):
        return _check_link(v)


class Routine(SQLModel, table=True):
    id: int | None = Field(default=None, primary_key=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    name: str
    icon: str = ""
    kind: str = "strength"
    days: str = ""
    minutes: int = 0
    metres: int = 0
    link: str = ""
    note: str = ""
    exercises: list = Field(default_factory=list, sa_column=Column(JSON, nullable=False))
    # The first day the weekdays above count from, so changing them doesn't invent missed days.
    planned_from: date
    created_at: datetime = Field(default_factory=utcnow)


class RoutineRead(RoutineFields):
    id: int


# ---------- Workouts ----------

class WorkoutSet(SQLModel):
    reps: int = Field(default=0, ge=0, le=1000)
    weight: float = Field(default=0, ge=0, le=1000)
    seconds: int = Field(default=0, ge=0, le=7200)
    done: bool = False


class WorkoutExercise(SQLModel):
    name: str = Field(min_length=1, max_length=80)
    measure: Measure = "weight"
    note: str = Field(default="", max_length=300)
    sets: list[WorkoutSet] = Field(default_factory=list, max_length=40)


class WorkoutFields(SQLModel):
    """A workout on a day. The apps send all of it each time, so sending it twice is harmless."""
    # The routine and the weekday it was planned for; both empty for something extra.
    routine_id: int | None = None
    planned_day: date | None = None
    # The day it is on now: another than planned_day once it has been moved.
    day: date
    status: Status = "planned"
    name: str = Field(min_length=1, max_length=80)
    icon: str = Field(default="", max_length=32)
    kind: Kind = "strength"
    seconds: int = Field(default=0, ge=0, le=86_400)
    metres: int = Field(default=0, ge=0, le=500_000)
    # How it felt: 1 easy, 2 just right, 3 hard. 0: not said.
    feeling: int = Field(default=0, ge=0, le=3)
    note: str = Field(default="", max_length=2000)
    exercises: list[WorkoutExercise] = Field(default_factory=list, max_length=40)


class Workout(SQLModel, table=True):
    __table_args__ = (UniqueConstraint("user_id", "uid"),)
    id: int | None = Field(default=None, primary_key=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    # Made by the apps, so a workout can be logged offline. A planned one is always
    # "<routine>-<planned day>", which is what keeps two devices on the same workout.
    uid: str = Field(max_length=64)
    routine_id: int | None = Field(default=None, index=True)
    planned_day: date | None = None
    day: date = Field(index=True)
    status: str = "planned"
    name: str
    icon: str = ""
    kind: str = "strength"
    seconds: int = 0
    metres: int = 0
    feeling: int = 0
    note: str = ""
    exercises: list = Field(default_factory=list, sa_column=Column(JSON, nullable=False))
    created_at: datetime = Field(default_factory=utcnow)


class WorkoutRead(WorkoutFields):
    uid: str


# ---------- Suggested plans ----------

class AboutMe(SQLModel):
    """What stays the same from one suggestion to the next, so it is only filled in once."""
    levels: dict[Kind, Level] = Field(default_factory=dict)
    # Empty: not said. "none" is said, and stands alone.
    equipment: list[Equipment] = Field(default_factory=list, max_length=10)
    easy_on: list[EasyOn] = Field(default_factory=list, max_length=10)


class WorkoutAbout(SQLModel, table=True):
    user_id: int = Field(foreign_key="user.id", primary_key=True)
    levels: dict = Field(default_factory=dict, sa_column=Column(JSON, nullable=False))
    equipment: list = Field(default_factory=list, sa_column=Column(JSON, nullable=False))
    easy_on: list = Field(default_factory=list, sa_column=Column(JSON, nullable=False))


# ---------- Answers ----------

class PlanItem(SQLModel):
    """A place in the week: a routine on one of its days, or a workout already moved or done."""
    uid: str
    routine_id: int | None
    planned_day: date | None
    day: date
    status: Status
    name: str
    icon: str
    kind: Kind
    # Not done, its day is over, and the same routine hasn't come round again.
    missed: bool = False


class LastTime(SQLModel):
    uid: str
    day: date
    seconds: int = 0
    metres: int = 0
    sets: list[WorkoutSet] = []


class Workouts(SQLModel):
    routines: list[RoutineRead]
    plan: list[PlanItem]
    # The workouts something was written in, within the plan's weeks.
    workouts: list[WorkoutRead]
    # The latest two times for each exercise (by lower-case name) and each routine (by id):
    # two, so the last time is still there while today's is being written.
    last_exercises: dict[str, list[LastTime]]
    last_routines: dict[str, list[LastTime]]
    # Whether an AI server is set up to suggest a plan.
    ai: bool
    about: AboutMe


class ExercisePoint(SQLModel):
    day: date
    # The best set that day.
    weight: float = 0
    reps: int = 0
    seconds: int = 0


class ExerciseProgress(SQLModel):
    name: str
    measure: Measure
    points: list[ExercisePoint]


class KindWeek(SQLModel):
    monday: date
    count: int = 0
    seconds: int = 0
    metres: int = 0


class KindProgress(SQLModel):
    kind: Kind
    count: int
    seconds: int
    metres: int
    # The last twelve weeks, oldest first, this week included.
    weeks: list[KindWeek]


class Progress(SQLModel):
    exercises: list[ExerciseProgress]
    kinds: list[KindProgress]


class SuggestAsk(SQLModel):
    kinds: list[Kind] = Field(default_factory=list, max_length=8)
    days: str = Field(default="024", min_length=1, max_length=7)
    minutes: int = Field(default=30, ge=5, le=240)
    goals: list[Goal] = Field(default_factory=list, max_length=6)
    effort: Effort = ""
    # Remembered when sent; when left out, what was said before counts.
    about: AboutMe | None = None
    # In the person's own words.
    wishes: str = Field(default="", max_length=2000)

    @field_validator("days")
    @classmethod
    def _v_days(cls, v):
        return _check_days(v)


class Suggestion(SQLModel):
    summary: str
    routines: list[RoutineFields]


class SwapAsk(SuggestAsk):
    """Another idea for one routine of a suggested plan."""
    routines: list[RoutineFields] = Field(min_length=1, max_length=14)
    index: int = Field(ge=0)
    # Names already turned down in this place.
    turned_down: list[str] = Field(default_factory=list, max_length=20)
