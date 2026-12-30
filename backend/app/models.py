import re
from datetime import date, datetime, timezone

from typing import Annotated, Any, Literal

from pydantic import BeforeValidator, StringConstraints, field_serializer, field_validator
from sqlalchemy import UniqueConstraint
from sqlmodel import Field, SQLModel

# "perweek": recur_every times a week, on whichever days (spread over what is left of the week).
RECURRENCES = ("daily", "weekdays", "weekly", "monthly", "yearly", "perweek")


def utcnow() -> datetime:
    return datetime.now(timezone.utc)


def as_utc(dt: datetime | None) -> datetime | None:
    """Times without a zone are taken to be UTC."""
    if dt is None:
        return None
    if dt.tzinfo is None:
        return dt.replace(tzinfo=timezone.utc)
    return dt.astimezone(timezone.utc)


# ---------- Projects ----------

SHOW_TASKS = ("dated", "everywhere", "project")


def _show_tasks(v: str) -> str:
    if v not in SHOW_TASKS:
        raise ValueError(f"show_tasks must be one of {', '.join(SHOW_TASKS)}")
    return v


class ProjectBase(SQLModel):
    name: str = Field(min_length=1, max_length=200)
    color: str = Field(default="#6366f1", max_length=20)
    archived: bool = False
    # "plants" for the project that holds plant care tasks: the apps show it under Plants, not Projects.
    kind: str = Field(default="", max_length=20)
    # When the project must be finished; shown in Today, Week and the Calendar.
    deadline: date | None = None
    # The time of day on that date, "HH:MM" (only means something with a deadline).
    deadline_time: str | None = Field(default=None, max_length=5)
    # An emoji shown next to the project's name, or "" for the coloured dot.
    icon: str = Field(default="", max_length=32)
    # Where the project's tasks show up besides the project itself:
    # "dated" = dated tasks in Today, Week and the Calendar (the default),
    # "everywhere" = that, and undated tasks in the Inbox too,
    # "project" = only in the project.
    show_tasks: str = Field(default="dated", max_length=12)

    @field_validator("show_tasks")
    @classmethod
    def _check_show_tasks(cls, v: str) -> str:
        return _show_tasks(v)

    @field_validator("deadline_time")
    @classmethod
    def _check_deadline_time(cls, v: str | None) -> str | None:
        return _check_time(v)


class Project(ProjectBase, table=True):
    id: int | None = Field(default=None, primary_key=True)
    user_id: int | None = Field(default=None, foreign_key="user.id", index=True)
    created_at: datetime = Field(default_factory=utcnow)
    updated_at: datetime = Field(default_factory=utcnow)


class ProjectCreate(ProjectBase):
    pass


class ProjectUpdate(SQLModel):
    name: str | None = Field(default=None, min_length=1, max_length=200)
    color: str | None = Field(default=None, max_length=20)
    archived: bool | None = None
    deadline: date | None = None
    deadline_time: str | None = Field(default=None, max_length=5)
    icon: str | None = Field(default=None, max_length=32)
    show_tasks: str | None = Field(default=None, max_length=12)

    @field_validator("show_tasks")
    @classmethod
    def _check_show_tasks(cls, v: str | None) -> str | None:
        return v if v is None else _show_tasks(v)

    @field_validator("deadline_time")
    @classmethod
    def _check_deadline_time(cls, v: str | None) -> str | None:
        return _check_time(v)


class ProjectRead(ProjectBase):
    id: int
    created_at: datetime
    updated_at: datetime
    task_count: int = 0
    done_count: int = 0


ITEM_KINDS = ("idea", "material")


class ProjectItem(SQLModel, table=True):
    """A line in a project's Ideas or Materials list."""
    id: int | None = Field(default=None, primary_key=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    project_id: int = Field(foreign_key="project.id", index=True, ondelete="CASCADE")
    kind: str = Field(max_length=12)
    text: str = Field(max_length=1000)
    # How much of a material: free text, like "3 bags" or "2 m".
    amount: str = Field(default="", max_length=60)
    # A material you have.
    done: bool = False
    created_at: datetime = Field(default_factory=utcnow)


class ProjectItemCreate(SQLModel):
    kind: str
    text: str = Field(min_length=1, max_length=1000)
    amount: str = Field(default="", max_length=60)
    done: bool = False

    @field_validator("kind")
    @classmethod
    def _check_kind(cls, v: str) -> str:
        if v not in ITEM_KINDS:
            raise ValueError(f"kind must be one of {', '.join(ITEM_KINDS)}")
        return v


class ProjectItemUpdate(SQLModel):
    text: str | None = Field(default=None, min_length=1, max_length=1000)
    amount: str | None = Field(default=None, max_length=60)
    done: bool | None = None


class ProjectItemRead(SQLModel):
    id: int
    project_id: int
    kind: str
    text: str
    amount: str
    done: bool


class ProjectImage(SQLModel, table=True):
    """A picture on a project's page; the file itself is in the data folder."""
    # Never give a deleted picture's number to a new one: apps keep pictures by number.
    __table_args__ = {"sqlite_autoincrement": True}
    id: int | None = Field(default=None, primary_key=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    project_id: int = Field(foreign_key="project.id", index=True, ondelete="CASCADE")
    mime: str = Field(max_length=40)
    caption: str = Field(default="", max_length=300)
    created_at: datetime = Field(default_factory=utcnow)


class ProjectImageUpdate(SQLModel):
    caption: str = Field(max_length=300)


class ProjectImageRead(SQLModel):
    id: int
    project_id: int
    caption: str


class ProjectExtras(SQLModel):
    items: list[ProjectItemRead]
    images: list[ProjectImageRead]


# ---------- Labels ----------

class LabelBase(SQLModel):
    name: str = Field(min_length=1, max_length=60)
    color: str = Field(default="#ffe36e", max_length=20)


class Label(LabelBase, table=True):
    id: int | None = Field(default=None, primary_key=True)
    user_id: int | None = Field(default=None, foreign_key="user.id", index=True)
    created_at: datetime = Field(default_factory=utcnow)


class LabelCreate(LabelBase):
    pass


class LabelUpdate(SQLModel):
    name: str | None = Field(default=None, min_length=1, max_length=60)
    color: str | None = Field(default=None, max_length=20)


class LabelRead(LabelBase):
    id: int


class TaskLabel(SQLModel, table=True):
    task_id: int = Field(foreign_key="task.id", primary_key=True, ondelete="CASCADE")
    label_id: int = Field(foreign_key="label.id", primary_key=True, ondelete="CASCADE")


# ---------- Tasks ----------

def _check_time(v: str | None) -> str | None:
    if v in (None, ""):
        return None
    try:
        h, m = v.split(":")
        if len(h) == 2 and len(m) == 2 and 0 <= int(h) < 24 and 0 <= int(m) < 60:
            return v
    except ValueError:
        pass
    raise ValueError("Time must look like HH:MM")


def _check_recurrence(v: str | None) -> str | None:
    if v in (None, ""):
        return None
    if v not in RECURRENCES:
        raise ValueError(f"Repeat must be one of: {', '.join(RECURRENCES)}")
    return v


class TaskFields(SQLModel):
    """Fields the person can set, shared by the table and the create/update bodies."""

    title: str = Field(min_length=1, max_length=500)
    notes: str = ""
    due_date: date | None = None
    # Time of day on the due date, "HH:MM" in the person's local time.
    due_time: str | None = Field(default=None, max_length=5)
    # How long the task takes, in minutes.
    duration_min: int | None = Field(default=None, ge=1, le=24 * 60)
    # 0 = none, 1 = low, 2 = medium, 3 = high
    priority: int = Field(default=0, ge=0, le=3)
    project_id: int | None = Field(default=None, foreign_key="project.id", ondelete="SET NULL")
    # Subtasks point at their parent task.
    parent_id: int | None = Field(default=None, foreign_key="task.id", ondelete="CASCADE")
    sort_order: float = 0
    # Repeat rule: daily, weekdays, weekly, monthly, yearly, every `recur_every` periods.
    recurrence: str | None = Field(default=None, max_length=20)
    recur_every: int = Field(default=1, ge=1, le=730)
    # When to send a reminder (UTC). The app works it out from the person's local time.
    remind_at: datetime | None = None
    # The appointment (its iCalendar UID) this task belongs to, e.g. a checklist item to get ready for it.
    event_uid: str | None = Field(default=None, max_length=300, index=True)
    # A project milestone: shown like a deadline in Today, Week and the Calendar.
    milestone: bool = False
    # For "perweek" repeats: how many times it was done this week before this copy.
    week_count: int = Field(default=0, ge=0, le=7)
    # A step towards a goal (see Goals).
    goal_id: int | None = Field(default=None, index=True)
    # Something to do for a gathering (see Gather).
    gathering_id: int | None = Field(default=None, index=True)

    @field_validator("due_time")
    @classmethod
    def _v_time(cls, v):
        return _check_time(v)

    @field_validator("recurrence")
    @classmethod
    def _v_rec(cls, v):
        return _check_recurrence(v)


class Task(TaskFields, table=True):
    id: int | None = Field(default=None, primary_key=True)
    user_id: int | None = Field(default=None, foreign_key="user.id", index=True)
    done: bool = False
    done_at: datetime | None = None
    reminder_sent_at: datetime | None = None
    # Time tracking: seconds logged so far, and when the running timer started.
    time_spent_sec: int = 0
    timer_started_at: datetime | None = None
    timer_alerted: bool = False
    # Care tasks made for a plant: which plant, and what kind of care (water, feed...).
    plant_id: int | None = Field(default=None, index=True)
    plant_care: str | None = Field(default=None, max_length=20)
    # Reminders made for a Preparedness item: which item.
    prep_item_id: int | None = Field(default=None, index=True)
    # For a gathering's plan: how many days from its first day (-14 = two weeks before). The
    # task moves when the gathering does.
    gathering_days: int | None = None
    created_at: datetime = Field(default_factory=utcnow)
    updated_at: datetime = Field(default_factory=utcnow)


class TaskCreate(TaskFields):
    label_ids: list[int] = []


class TaskUpdate(SQLModel):
    title: str | None = Field(default=None, min_length=1, max_length=500)
    notes: str | None = None
    due_date: date | None = None
    due_time: str | None = None
    duration_min: int | None = Field(default=None, ge=1, le=24 * 60)
    priority: int | None = Field(default=None, ge=0, le=3)
    project_id: int | None = None
    sort_order: float | None = None
    done: bool | None = None
    recurrence: str | None = None
    recur_every: int | None = Field(default=None, ge=1, le=730)
    remind_at: datetime | None = None
    label_ids: list[int] | None = None
    time_spent_sec: int | None = Field(default=None, ge=0)
    event_uid: str | None = Field(default=None, max_length=300)
    milestone: bool | None = None
    goal_id: int | None = None
    gathering_id: int | None = None

    @field_validator("due_time")
    @classmethod
    def _v_time(cls, v):
        return _check_time(v)

    @field_validator("recurrence")
    @classmethod
    def _v_rec(cls, v):
        return _check_recurrence(v)


class TaskRead(TaskFields):
    id: int
    done: bool
    done_at: datetime | None
    reminder_sent_at: datetime | None
    time_spent_sec: int
    timer_started_at: datetime | None
    created_at: datetime
    updated_at: datetime
    label_ids: list[int] = []
    plant_id: int | None = None
    plant_care: str | None = None
    prep_item_id: int | None = None
    gathering_days: int | None = None

    @field_serializer(
        "remind_at", "done_at", "reminder_sent_at", "timer_started_at", "created_at", "updated_at"
    )
    def _utc(self, dt: datetime | None) -> str | None:
        # Always send times as UTC with a "Z" so every device reads them the same way.
        if dt is None:
            return None
        return as_utc(dt).replace(tzinfo=None).isoformat(timespec="seconds") + "Z"


class TaskSnooze(SQLModel):
    days: int = Field(default=2, ge=1, le=60)
    # Why, for plant tasks: "wet" (soil still wet) or anything else.
    reason: str = Field(default="", max_length=40)


# ---------- Plants ----------

LIGHTS = ("", "low", "medium", "bright", "direct")


class PlantFields(SQLModel):
    name: str = Field(min_length=1, max_length=100)
    species: str = Field(default="", max_length=200)
    # Where it lives: the room or spot, and how much light it gets there.
    room: str = Field(default="", max_length=100)
    light: str = Field(default="", max_length=10)
    # Pot width in centimetres.
    pot_cm: int | None = Field(default=None, ge=1, le=500)
    notes: str = Field(default="", max_length=2000)
    acquired_on: date | None = None

    @field_validator("light")
    @classmethod
    def _v_light(cls, v):
        if v not in LIGHTS:
            raise ValueError("Light must be low, medium, bright or direct")
        return v


class Plant(PlantFields, table=True):
    id: int | None = Field(default=None, primary_key=True)
    user_id: int | None = Field(default=None, foreign_key="user.id", index=True)
    # The care advice (both plans) as JSON, and which plan is on the calendar.
    care_json: str = ""
    plan: str = Field(default="", max_length=10)
    project_id: int | None = None
    photo_version: int = 0
    # Set when the photo is a reference photo (not the person's own): who took it and where it's from.
    photo_credit: str = Field(default="", max_length=300)
    photo_credit_url: str = Field(default="", max_length=500)
    archived: bool = False
    created_at: datetime = Field(default_factory=utcnow)
    updated_at: datetime = Field(default_factory=utcnow)


class PlantHome(SQLModel, table=True):
    """A description of the person's home, for plant suggestions and fit checks."""

    user_id: int = Field(foreign_key="user.id", primary_key=True)
    # JSON: {"pets": "...", "notes": "...", "rounds": true, "rooms": [{"name", "windows", "light", "notes"}]}
    data_json: str = ""
    # The last plant suggestions, as JSON.
    suggestions_json: str = ""
    updated_at: datetime = Field(default_factory=utcnow)


class HomeRoom(SQLModel):
    name: str = Field(min_length=1, max_length=100)
    # Which way the windows face: any of N, NE, E, SE, S, SW, W, NW.
    windows: list[str] = []
    light: str = Field(default="", max_length=10)
    notes: str = Field(default="", max_length=500)

    @field_validator("light")
    @classmethod
    def _v_light(cls, v):
        if v not in LIGHTS:
            raise ValueError("Light must be low, medium, bright or direct")
        return v

    @field_validator("windows")
    @classmethod
    def _v_windows(cls, v):
        ok = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"}
        out = []
        for w in v:
            w = str(w).strip().upper()
            if w not in ok:
                raise ValueError("Windows face N, NE, E, SE, S, SW, W or NW")
            if w not in out:
                out.append(w)
        return out


class HomeData(SQLModel):
    pets: str = Field(default="", max_length=200)
    notes: str = Field(default="", max_length=2000)
    # Put care for several plants into one task ("Water the living room plants").
    rounds: bool = True
    rooms: list[HomeRoom] = Field(default=[], max_length=40)


class HomeRead(HomeData):
    suggestions: list[dict] = []


class PetCheck(SQLModel):
    name: str = Field(default="", max_length=100)
    species: str = Field(default="", max_length=200)


class SuggestRequest(SQLModel):
    # Only suggest for this room (empty: the whole home).
    room: str = Field(default="", max_length=100)
    # What the person would like, e.g. "something trailing" or "easy".
    wish: str = Field(default="", max_length=500)


class PlantCreate(PlantFields):
    pass


class PlantUpdate(SQLModel):
    name: str | None = Field(default=None, min_length=1, max_length=100)
    species: str | None = Field(default=None, max_length=200)
    room: str | None = Field(default=None, max_length=100)
    light: str | None = Field(default=None, max_length=10)
    pot_cm: int | None = Field(default=None, ge=1, le=500)
    notes: str | None = Field(default=None, max_length=2000)
    acquired_on: date | None = None
    archived: bool | None = None

    @field_validator("light")
    @classmethod
    def _v_light(cls, v):
        if v is not None and v not in LIGHTS:
            raise ValueError("Light must be low, medium, bright or direct")
        return v


class PlantLog(SQLModel, table=True):
    id: int | None = Field(default=None, primary_key=True)
    user_id: int | None = Field(default=None, foreign_key="user.id", index=True)
    plant_id: int = Field(index=True)
    # water, feed, mist, repot, prune, rotate, clean, check, snooze, note
    kind: str = Field(max_length=20)
    day: date
    note: str = Field(default="", max_length=500)
    created_at: datetime = Field(default_factory=utcnow)


class PlantLogCreate(SQLModel):
    kind: str = Field(default="water", min_length=1, max_length=20)
    day: date | None = None
    note: str = Field(default="", max_length=500)


class PlantLogRead(SQLModel):
    id: int
    plant_id: int
    kind: str
    day: date
    note: str


class PlantNext(SQLModel):
    kind: str
    task_id: int
    due_date: date | None


class PlantRead(PlantFields):
    id: int
    care: dict | None = None
    plan: str
    project_id: int | None
    has_photo: bool
    photo_version: int
    photo_credit: str = ""
    photo_credit_url: str = ""
    archived: bool
    created_at: datetime
    updated_at: datetime
    # The next open care task of each kind, and when it was last watered.
    next: list[PlantNext] = []
    last_watered: date | None = None
    # Set if the plant is poisonous to cats: {"level": "deadly"|"toxic", "why": "..."}.
    pet_warning: dict | None = None
    # Cat safety and its source: {"verdict": "safe"|"toxic"|"unknown"|"unchecked", "title", "url"}.
    cat_status: dict | None = None


class PlanChoice(SQLModel):
    plan: str = Field(regex="^(best|good)$")


# ---------- Preparedness ----------

class PrepItem(SQLModel, table=True):
    """One line of the home preparedness checklist: from the authorities' list (key set) or the person's own."""

    id: int | None = Field(default=None, primary_key=True)
    user_id: int | None = Field(default=None, foreign_key="user.id", index=True)
    # The checklist line it is (see prepare.py), or "" for the person's own item.
    key: str = Field(default="", max_length=40)
    section: str = Field(default="", max_length=20)
    title: str = Field(default="", max_length=200)
    have: bool = False
    # How much there is, in the item's unit (litres, grams, kroner).
    amount: float | None = None
    # Best-before date of the stock: a reminder to swap it comes before then.
    expires: date | None = None
    # A repeating reminder to check it (charge the power bank...), every so many months. 0 = none.
    check_months: int = 0
    note: str = Field(default="", max_length=1000)
    # "Doesn't apply to us": hidden from the checklist.
    hidden: bool = False
    created_at: datetime = Field(default_factory=utcnow)
    updated_at: datetime = Field(default_factory=utcnow)


class PrepHome(SQLModel, table=True):
    """The person's household for Preparedness: how many, reminders, own numbers and plan."""

    user_id: int = Field(foreign_key="user.id", primary_key=True)
    people: int = 1
    pets: int = 0
    # Days before a best-before date that the swap reminder comes.
    remind_days: int = 30
    # Own numbers ([{"name":..,"number":..}]), the local P4 channel and the written plan.
    contacts_json: str = ""
    p4: str = Field(default="", max_length=100)
    plan: str = Field(default="", max_length=4000)
    project_id: int | None = None


class PrepContact(SQLModel):
    name: str = Field(default="", max_length=100)
    number: str = Field(default="", max_length=100)


class PrepHomeUpdate(SQLModel):
    people: int | None = Field(default=None, ge=1, le=50)
    pets: int | None = Field(default=None, ge=0, le=50)
    remind_days: int | None = Field(default=None, ge=0, le=365)
    contacts: list[PrepContact] | None = Field(default=None, max_length=50)
    p4: str | None = Field(default=None, max_length=100)
    plan: str | None = Field(default=None, max_length=4000)


class PrepItemCreate(SQLModel):
    section: str = Field(min_length=1, max_length=20)
    title: str = Field(min_length=1, max_length=200)


class PrepItemUpdate(SQLModel):
    title: str | None = Field(default=None, min_length=1, max_length=200)
    have: bool | None = None
    amount: float | None = Field(default=None, ge=0, le=10_000_000)
    expires: date | None = None
    check_months: int | None = Field(default=None, ge=0, le=60)
    note: str | None = Field(default=None, max_length=1000)
    hidden: bool | None = None


# ---------- Push notifications ----------

class PushSubscription(SQLModel, table=True):
    endpoint: str = Field(primary_key=True)
    user_id: int | None = Field(default=None, foreign_key="user.id", index=True)
    p256dh: str
    auth: str
    created_at: datetime = Field(default_factory=utcnow)


class PushKeys(SQLModel):
    p256dh: str
    auth: str


class PushSubscribe(SQLModel):
    endpoint: str = Field(max_length=2000)
    keys: PushKeys


class PushUnsubscribe(SQLModel):
    endpoint: str


# ---------- Auth ----------

class User(SQLModel, table=True):
    id: int | None = Field(default=None, primary_key=True)
    # Stored in lower case; logins match it whatever the case typed.
    username: str = Field(max_length=60, unique=True)
    password_hash: str
    is_admin: bool = False
    # A child's account: no search for shops in Wishes. Never an admin.
    is_child: bool = False
    # The first account, made from TUDU_PASSWORD. Until it sets its own calendar in
    # Settings, it uses the calendar from the server's .env file.
    is_owner: bool = False
    created_at: datetime = Field(default_factory=utcnow)
    # Their email address, which invitations to appointments are sent in the name of.
    email: str = Field(default="", max_length=200)
    # Calendars live in TUDU itself (dav_store.py), unless the person connected another server,
    # such as Nextcloud, below. calendar_here: use TUDU's although one is connected.
    calendar_here: bool = False
    caldav_url: str = ""
    caldav_user: str = ""
    caldav_password: str = ""
    caldav_calendars: str = ""
    # Tabs this person switched off, by key, separated by commas ("plants,prepare").
    hidden_tabs: str = ""
    # Where they last searched for shops in Wishes: a country ("dk"), "any" or "mine".
    shop_place: str = Field(default="dk", max_length=10)
    # The evening close: from when Today offers it ("HH:MM", "" for never), how many minutes of
    # tasks make a full day, and the last day that was closed.
    evening_from: str = Field(default="19:00", max_length=5)
    full_day_min: int = 360
    closed_day: date | None = None
    # The language of notifications and emails, and what a new device starts in (i18n.py).
    language: str = Field(default="en", max_length=5)

    def hides(self, tab: str) -> bool:
        return tab in self.hidden_tabs.split(",")


USERNAME_PATTERN = r"^[A-Za-z0-9._@-]{1,60}$"


class UserRead(SQLModel):
    id: int
    username: str
    is_admin: bool
    is_child: bool
    is_owner: bool
    created_at: datetime
    language: str = "en"


class LanguageSetting(SQLModel):
    language: Literal["en", "da", "es", "it", "ja"]


class UserCreate(SQLModel):
    username: str = Field(min_length=1, max_length=60, regex=USERNAME_PATTERN)
    password: str = Field(min_length=6, max_length=200)
    is_admin: bool = False
    is_child: bool = False


class UserUpdate(SQLModel):
    password: str | None = Field(default=None, min_length=6, max_length=200)
    is_admin: bool | None = None
    is_child: bool | None = None


class PasswordChange(SQLModel):
    current_password: str
    new_password: str = Field(min_length=6, max_length=200)


class TabSettings(SQLModel):
    """The tabs a person switched off. The apps know which tabs there are; the server just remembers."""

    hidden: list[Annotated[str, StringConstraints(pattern=r"^[a-z]{1,30}$")]] = Field(default_factory=list, max_length=50)


class Evening(SQLModel):
    """The evening close, the same on all of a person's devices."""

    evening_from: str
    full_day_min: int
    closed_day: date | None


class EveningUpdate(SQLModel):
    # "" for never.
    evening_from: str | None = Field(default=None, max_length=5)
    full_day_min: int | None = Field(default=None, ge=30, le=24 * 60)
    closed_day: date | None = None

    @field_validator("evening_from")
    @classmethod
    def _v_from(cls, v: str | None) -> str | None:
        return v if v is None else _check_time(v) or ""


class CalendarSettings(SQLModel):
    url: str = Field(default="", max_length=1000)
    username: str = Field(default="", max_length=200)
    # Left out (or null) keeps the saved password.
    password: str | None = Field(default=None, max_length=500)
    calendars: str = Field(default="", max_length=2000)


class CalendarSettingsRead(SQLModel):
    url: str
    username: str
    has_password: bool
    calendars: str
    # True when that login comes from the server's .env file.
    from_server: bool
    # True when the calendars live in TUDU itself, whether or not a login is saved.
    here: bool


class DavCalendar(SQLModel, table=True):
    """A calendar kept in TUDU, which other calendar apps reach over CalDAV (see dav.py)."""

    __table_args__ = (UniqueConstraint("user_id", "slug"),)

    id: int | None = Field(default=None, primary_key=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    # Its part of the address; never changes, unlike the name.
    slug: str = Field(max_length=200)
    name: str = Field(max_length=200)
    color: str = Field(default="#0082c9", max_length=9)
    description: str = ""
    position: int = 0
    # What apps save as the calendar's time zone (a VTIMEZONE), only handed back to them.
    timezone: str = ""
    # Goes up with every change in the calendar. Each change notes the number it got, so an app
    # can ask what is new since the last one it saw.
    seq: int = 1
    # The address it was copied from, to bring over new appointments later.
    source_url: str = Field(default="", max_length=2000)
    created_at: datetime = Field(default_factory=utcnow)


class DavObject(SQLModel, table=True):
    """One appointment (with all its repeats), as the iCalendar text that apps exchange."""

    __table_args__ = (UniqueConstraint("calendar_id", "name"),)

    id: int | None = Field(default=None, primary_key=True)
    calendar_id: int = Field(foreign_key="davcalendar.id", index=True)
    name: str = Field(max_length=400)
    uid: str = Field(max_length=1000, index=True)
    ics: str
    etag: str = Field(max_length=64)
    seq: int
    # The days it can take place on, a little wide; None is without end.
    first_day: date | None = None
    last_day: date | None = None


class EventGuest(SQLModel, table=True):
    """Someone invited to an appointment by email, who has a link of their own to answer (see event_guests.py)."""

    __table_args__ = (UniqueConstraint("user_id", "uid", "email"),)

    id: int | None = Field(default=None, primary_key=True)
    # Whose appointment it is, and which one: its UID stays the same when it moves to another calendar.
    user_id: int = Field(foreign_key="user.id", index=True)
    uid: str = Field(max_length=1000)
    email: str = Field(max_length=200)
    created_at: datetime = Field(default_factory=utcnow)


class DavGone(SQLModel, table=True):
    """An appointment that was deleted, so that apps which still have it find out."""

    __table_args__ = (UniqueConstraint("calendar_id", "name"),)

    id: int | None = Field(default=None, primary_key=True)
    calendar_id: int = Field(foreign_key="davcalendar.id", index=True)
    name: str = Field(max_length=400)
    uid: str = Field(max_length=1000)
    seq: int


class CalendarShare(SQLModel, table=True):
    """One of a person's calendars, shown to another TUDU user, who can also change it with can_edit."""

    id: int | None = Field(default=None, primary_key=True)
    owner_id: int = Field(foreign_key="user.id", index=True)
    with_user_id: int = Field(foreign_key="user.id", index=True)
    calendar_url: str = Field(max_length=2000)
    calendar_name: str = Field(default="", max_length=200)
    # Add, change and delete appointments. The calendar itself, its guests and reminders stay the owner's.
    can_edit: bool = Field(default=False)
    created_at: datetime = Field(default_factory=utcnow)


class CalendarShareCreate(SQLModel):
    calendar_url: str = Field(max_length=2000)
    with_user_id: int
    can_edit: bool = False


class CalendarShareRead(SQLModel):
    id: int
    calendar_url: str
    calendar_name: str
    with_user_id: int
    with_username: str
    can_edit: bool


class EventShare(SQLModel, table=True):
    """Another TUDU user invited to one appointment (with all its repeats), who sees it read only."""

    id: int | None = Field(default=None, primary_key=True)
    owner_id: int = Field(foreign_key="user.id", index=True)
    with_user_id: int = Field(foreign_key="user.id", index=True)
    calendar_url: str = Field(max_length=2000)
    href: str = Field(max_length=2000, index=True)
    # waiting, yes, no or maybe: the same words as for guests invited by email.
    answer: str = Field(default="waiting", max_length=10)
    # They took it off their own calendar.
    hidden: bool = False
    # As it was when it was last shared or changed in TUDU, for the list of what is shared.
    title: str = Field(default="", max_length=500)
    created_at: datetime = Field(default_factory=utcnow)


class PlanTemplate(SQLModel, table=True):
    """A reusable appointment, or a sequence of appointments and tasks placed relative to one day."""

    id: int | None = Field(default=None, primary_key=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    name: str = Field(max_length=200)
    # JSON list of items, see templates.py.
    items_json: str = ""
    created_at: datetime = Field(default_factory=utcnow)
    updated_at: datetime = Field(default_factory=utcnow)


class CalendarTrash(SQLModel, table=True):
    """A deleted appointment, kept 30 days so it can be put back."""

    id: int | None = Field(default=None, primary_key=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    href: str = Field(max_length=2000)
    calendar_url: str = Field(max_length=2000)
    title: str = Field(default="", max_length=500)
    start: str = Field(default="", max_length=40)
    # "all", "this" (one repeat) or "following".
    scope: str = Field(default="all", max_length=10)
    ics: str = ""
    deleted_at: datetime = Field(default_factory=utcnow, index=True)


class CalendarFeed(SQLModel, table=True):
    """A calendar address (ICS / webcal) a person subscribed to in TUDU."""

    id: int | None = Field(default=None, primary_key=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    name: str = Field(max_length=200)
    url: str = Field(max_length=2000)
    color: str = Field(default="#8e6c8a", max_length=9)
    created_at: datetime = Field(default_factory=utcnow)


class CalendarFeedCreate(SQLModel):
    name: str = Field(default="", max_length=200)
    url: str = Field(min_length=1, max_length=2000)
    color: str = Field(default="#8e6c8a", max_length=9, regex=r"^#[0-9A-Fa-f]{6}$")


class CalendarFeedRead(SQLModel):
    id: int
    name: str
    url: str
    color: str


class AuthToken(SQLModel, table=True):
    # For logins this is the token itself. For API keys it is a SHA-256 hash of the
    # key, so a copy of the database can't be used to call the API.
    token: str = Field(primary_key=True)
    user_id: int | None = Field(default=None, foreign_key="user.id", index=True)
    created_at: datetime = Field(default_factory=utcnow)
    last_used_at: datetime = Field(default_factory=utcnow)
    # "login" (an app or browser that logged in), "api" (an API key from Settings) or
    # "dav" (a password for a calendar app, also stored as a hash; it opens only /dav).
    kind: str = Field(default="login", max_length=10)
    # The name the person gave an API key, such as "My assistant".
    name: str = Field(default="", max_length=100)


# ---------- API keys ----------

class ApiKeyCreate(SQLModel):
    name: str = Field(min_length=1, max_length=100)


class ApiKeyRead(SQLModel):
    id: str
    name: str
    created_at: datetime
    last_used_at: datetime

    @field_serializer("created_at", "last_used_at")
    def _utc(self, dt: datetime) -> str:
        return as_utc(dt).replace(tzinfo=None).isoformat(timespec="seconds") + "Z"


class ApiKeyCreated(ApiKeyRead):
    # Shown once, right after the key is made.
    key: str


class LoginRequest(SQLModel):
    # Older apps send only the password; that logs in to the first (owner) account.
    username: str | None = None
    password: str


class LoginResponse(SQLModel):
    token: str


class EventAlarmSent(SQLModel, table=True):
    """An appointment reminder that was pushed, so it's sent once (and can be snoozed)."""

    id: int | None = Field(default=None, primary_key=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    # uid|start|kind|minutes before
    key: str = Field(max_length=700, index=True)
    sent_at: datetime = Field(default_factory=utcnow)
    title: str = Field(default="", max_length=600)
    body: str = Field(default="", max_length=1000)
    # A random code the notification's Snooze button sends back (it has no login).
    token: str = Field(default="", max_length=64, index=True)
    snooze_until: datetime | None = None


class EventNotify(SQLModel, table=True):
    """How a person wants to hear about appointments on their devices with reminders on."""

    user_id: int = Field(foreign_key="user.id", primary_key=True)
    alarms: bool = True
    # "HH:MM" in tz for a morning agenda; empty is off.
    agenda_time: str = Field(default="", max_length=5)
    # A week-ahead message on Mondays (at agenda_time, or 08:00).
    weekly: bool = False
    tz: str = Field(default="UTC", max_length=64)
    last_agenda: str = Field(default="", max_length=10)
    last_weekly: str = Field(default="", max_length=10)


class EventNotifyBody(SQLModel):
    alarms: bool = True
    agenda_time: str = Field(default="", max_length=5)
    weekly: bool = False
    tz: str = Field(default="UTC", max_length=64)


# ---------- Goals ----------

GOAL_KINDS = ("steps", "number")
GOAL_STATUSES = ("active", "achieved", "dropped")


class GoalFields(SQLModel):
    title: str = Field(min_length=1, max_length=200)
    icon: str = Field(default="", max_length=32)
    # Why it matters, or what "done" looks like.
    why: str = Field(default="", max_length=4000)
    target_date: date | None = None
    # "steps": progress = steps ticked off; "number": progress = amounts added up to target.
    kind: str = Field(default="steps", max_length=10)
    target: float | None = Field(default=None, ge=0, le=1e12)
    unit: str = Field(default="", max_length=30)
    # Tasks in this project count as steps too.
    project_id: int | None = None
    color: str = Field(default="", max_length=20)

    @field_validator("kind")
    @classmethod
    def _v_kind(cls, v):
        if v not in GOAL_KINDS:
            raise ValueError(f"kind must be one of {', '.join(GOAL_KINDS)}")
        return v


class Goal(GoalFields, table=True):
    id: int | None = Field(default=None, primary_key=True)
    user_id: int | None = Field(default=None, foreign_key="user.id", index=True)
    status: str = Field(default="active", max_length=10)
    achieved_on: date | None = None
    sort_order: float = 0
    created_at: datetime = Field(default_factory=utcnow)
    updated_at: datetime = Field(default_factory=utcnow)


class GoalCreate(GoalFields):
    # First steps, one per line, made as tasks.
    steps: list[str] = Field(default=[], max_length=100)


class GoalUpdate(SQLModel):
    title: str | None = Field(default=None, min_length=1, max_length=200)
    icon: str | None = Field(default=None, max_length=32)
    why: str | None = Field(default=None, max_length=4000)
    target_date: date | None = None
    kind: str | None = None
    target: float | None = Field(default=None, ge=0, le=1e12)
    unit: str | None = Field(default=None, max_length=30)
    project_id: int | None = None
    color: str | None = Field(default=None, max_length=20)
    status: str | None = None
    sort_order: float | None = None

    @field_validator("kind")
    @classmethod
    def _v_kind(cls, v):
        if v is not None and v not in GOAL_KINDS:
            raise ValueError(f"kind must be one of {', '.join(GOAL_KINDS)}")
        return v

    @field_validator("status")
    @classmethod
    def _v_status(cls, v):
        if v is not None and v not in GOAL_STATUSES:
            raise ValueError(f"status must be one of {', '.join(GOAL_STATUSES)}")
        return v


class GoalRead(GoalFields):
    id: int
    status: str
    achieved_on: date | None
    sort_order: float
    created_at: datetime
    updated_at: datetime
    steps_total: int = 0
    steps_done: int = 0
    # For "number" goals: everything added so far.
    amount: float = 0
    # 0..1
    progress: float = 0


class GoalEntry(SQLModel, table=True):
    """An amount added to a "number" goal, such as "ran 5 km"."""
    id: int | None = Field(default=None, primary_key=True)
    user_id: int | None = Field(default=None, foreign_key="user.id", index=True)
    goal_id: int = Field(index=True)
    day: date
    amount: float
    note: str = Field(default="", max_length=300)
    created_at: datetime = Field(default_factory=utcnow)


class GoalEntryCreate(SQLModel):
    amount: float = Field(ge=-1e12, le=1e12)
    day: date | None = None
    note: str = Field(default="", max_length=300)


class GoalEntryRead(SQLModel):
    id: int
    goal_id: int
    day: date
    amount: float
    note: str


class GoalEvent(SQLModel, table=True):
    """A line in a goal's history (see goal_history.py)."""
    id: int | None = Field(default=None, primary_key=True)
    user_id: int | None = Field(default=None, foreign_key="user.id", index=True)
    goal_id: int = Field(index=True)
    # created, ticked, unticked, amount, amount_removed, achieved, dropped, resumed or reset
    kind: str = Field(max_length=20)
    text: str = Field(default="", max_length=1000)
    # The step or amount it is about, while that still exists.
    task_id: int | None = Field(default=None, index=True)
    entry_id: int | None = Field(default=None, index=True)
    # How things were before, as JSON, to put them back.
    data_json: str = ""
    at: datetime = Field(default_factory=utcnow)
    undone_at: datetime | None = None


class GoalEventRead(SQLModel):
    id: int
    kind: str
    text: str
    at: datetime
    undone: bool
    can_undo: bool

    @field_serializer("at")
    def _utc(self, dt: datetime) -> str:
        return as_utc(dt).replace(tzinfo=None).isoformat(timespec="seconds") + "Z"


# ---------- Pages without an account (see public_links.py) ----------

class PublicLink(SQLModel, table=True):
    """Whoever has the token can open one page: an invitation, a wish list."""
    token: str = Field(primary_key=True, max_length=64)
    user_id: int | None = Field(default=None, foreign_key="user.id", index=True)
    kind: str = Field(max_length=20)
    # The gathering, wish list... that the page shows.
    target_id: int = Field(index=True)
    created_at: datetime = Field(default_factory=utcnow)


class PublicLinkRead(SQLModel):
    token: str
    url: str


# ---------- Gather (event planning) ----------

GATHERING_KINDS = ("party", "dinner", "trip", "celebration", "meetup", "other")
GATHERING_STATUSES = ("planning", "cancelled")
GUEST_REPLIES = ("", "invited", "yes", "maybe", "no")
# What a gathering can have, each switched on or off for itself.
GATHERING_PARTS = ("todo", "lists", "guests", "invite", "supplies", "budget", "menu", "programme", "trip", "packing", "split", "notes")
VOTES = ("yes", "maybe", "no")
COURSES = ("", "snack", "starter", "main", "side", "dessert", "drink")
MOMENT_KINDS = ("", "flight", "train", "bus", "ferry", "car", "stay", "place", "food")
# What a dish can have in it that someone may not eat, and what a guest may avoid.
CONTAINS = ("gluten", "milk", "egg", "nuts", "fish", "shellfish", "soy", "sesame", "meat", "pork", "alcohol")
DIETS = ("vegetarian", "vegan", "gluten", "milk", "egg", "nuts", "fish", "shellfish", "soy", "sesame", "pork", "alcohol")


def _one_of(v: str | None, allowed: tuple[str, ...], name: str) -> str | None:
    if v is not None and v not in allowed:
        raise ValueError(f"{name} must be one of {', '.join(a or repr(a) for a in allowed)}")
    return v


def _words(allowed: tuple[str, ...], name: str):
    """A field holding some of these words, in a list; stored as "a,b"."""

    def split(v):
        if v is None:
            return None
        words = [w for w in (v.split(",") if isinstance(v, str) else v) if w]
        for w in words:
            _one_of(w, allowed, name)
        return [w for w in allowed if w in words]

    return Annotated[list[str], BeforeValidator(split)]


Parts = _words(GATHERING_PARTS, "parts")
Diet = _words(DIETS, "diet")
Contains = _words(CONTAINS, "contains")


class GatheringFields(SQLModel):
    title: str = Field(min_length=1, max_length=200)
    icon: str = Field(default="", max_length=32)
    kind: str = Field(default="party", max_length=20)
    # No dates yet = still to be decided. A one-day gathering has no end_date.
    start_date: date | None = None
    end_date: date | None = None
    start_time: str | None = Field(default=None, max_length=5)
    end_time: str | None = Field(default=None, max_length=5)
    place: str = Field(default="", max_length=300)
    notes: str = Field(default="", max_length=20000)
    budget: float | None = Field(default=None, ge=0, le=1e12)
    currency: str = Field(default="", max_length=10)
    # When the food should be on the table; empty = when it starts.
    serve_time: str | None = Field(default=None, max_length=5)
    # The invitation: a few words from the host, when to answer by, and what guests see and are asked.
    # Who is inviting, as guests see it: "Freja and Lars". Empty = the user name.
    invite_host: str = Field(default="", max_length=100)
    invite_text: str = Field(default="", max_length=5000)
    invite_question: str = Field(default="", max_length=300)
    answer_by: date | None = None
    ask_people: bool = True
    ask_diet: bool = True
    show_guests: bool = False
    show_programme: bool = False

    @field_validator("kind")
    @classmethod
    def _v_kind(cls, v):
        return _one_of(v, GATHERING_KINDS, "kind")

    @field_validator("start_time", "end_time", "serve_time")
    @classmethod
    def _v_time(cls, v):
        return _check_time(v)


class Gathering(GatheringFields, table=True):
    id: int | None = Field(default=None, primary_key=True)
    user_id: int | None = Field(default=None, foreign_key="user.id", index=True)
    status: str = Field(default="planning", max_length=10)
    # Which parts are switched on, "todo,guests,...".
    parts: str = Field(default="todo,lists,guests,supplies,budget,programme,notes", max_length=200)
    # People who share the costs, as a JSON list of names.
    sharers: str = Field(default="[]", max_length=10000)
    created_at: datetime = Field(default_factory=utcnow)
    updated_at: datetime = Field(default_factory=utcnow)


class PlanTask(SQLModel):
    title: str = Field(min_length=1, max_length=500)
    # Days from the first day: -14 is two weeks before, 1 the day after. Empty = no day.
    days: int | None = Field(default=None, ge=-1500, le=400)
    # The time of day, and how long it takes.
    time: str | None = Field(default=None, max_length=5)
    minutes: int | None = Field(default=None, ge=1, le=24 * 60)

    @field_validator("time")
    @classmethod
    def _v_time(cls, v):
        return _check_time(v)


class Proposal(SQLModel):
    """One change to a plan, which the helper suggested and the person can take or leave (see gather_helper.py)."""
    op: Literal["add", "change", "remove"] = "add"
    # "event" for the gathering itself, "tasks", or one of its lists ("moments", "checks"...).
    part: str = Field(max_length=20)
    id: int | None = None
    # The name of the checklist a line goes on.
    list: str = Field(default="", max_length=100)
    # Days from the first day, for lines in the programme.
    day: int | None = Field(default=None, ge=0, le=400)
    fields: dict[str, Any] = {}
    # What the person reads: the line itself, and when, how long, who; for a change also what it was.
    text: str = Field(default="", max_length=500)
    detail: str = Field(default="", max_length=1000)
    before: str = Field(default="", max_length=1000)


class GatheringCreate(GatheringFields):
    # First things to do, made as tasks: with a day (plan), or just a title (tasks).
    plan: list[PlanTask] = Field(default=[], max_length=200)
    tasks: list[str] = Field(default=[], max_length=100)
    # Empty = the ones that suit the kind.
    parts: Parts | None = None
    # A template to copy the rest from (menu, programme, packing list...), but not its tasks.
    template: str = Field(default="", max_length=40)
    # What the person kept of the helper's plan.
    proposals: list[Proposal] = Field(default=[], max_length=300)


class GatheringUpdate(SQLModel):
    title: str | None = Field(default=None, min_length=1, max_length=200)
    icon: str | None = Field(default=None, max_length=32)
    kind: str | None = None
    start_date: date | None = None
    end_date: date | None = None
    start_time: str | None = None
    end_time: str | None = None
    place: str | None = Field(default=None, max_length=300)
    notes: str | None = Field(default=None, max_length=20000)
    budget: float | None = Field(default=None, ge=0, le=1e12)
    currency: str | None = Field(default=None, max_length=10)
    status: str | None = None
    serve_time: str | None = None
    invite_host: str | None = Field(default=None, max_length=100)
    invite_text: str | None = Field(default=None, max_length=5000)
    invite_question: str | None = Field(default=None, max_length=300)
    answer_by: date | None = None
    ask_people: bool | None = None
    ask_diet: bool | None = None
    show_guests: bool | None = None
    show_programme: bool | None = None
    parts: Parts | None = None
    sharers: list[Annotated[str, Field(min_length=1, max_length=100)]] | None = Field(default=None, max_length=50)

    @field_validator("kind")
    @classmethod
    def _v_kind(cls, v):
        return _one_of(v, GATHERING_KINDS, "kind")

    @field_validator("status")
    @classmethod
    def _v_status(cls, v):
        return _one_of(v, GATHERING_STATUSES, "status")

    @field_validator("start_time", "end_time", "serve_time")
    @classmethod
    def _v_time(cls, v):
        return _check_time(v)


class _Part(SQLModel):
    """What every line in a gathering has besides its own fields."""
    id: int | None = Field(default=None, primary_key=True)
    # The gathering's owner, also when someone they plan with added the line.
    user_id: int | None = Field(default=None, foreign_key="user.id", index=True)
    gathering_id: int = Field(index=True)


class GuestFields(SQLModel):
    name: str = Field(min_length=1, max_length=200)
    # How many people this is: 1, or more for a couple or a family.
    people: int = Field(default=1, ge=1, le=500)
    # "" = not invited yet
    reply: str = Field(default="", max_length=10)
    # Allergies in their own words, needs a bed, brings a dog...
    note: str = Field(default="", max_length=500)

    @field_validator("reply")
    @classmethod
    def _v_reply(cls, v):
        return _one_of(v, GUEST_REPLIES, "reply")


class GuestCreate(GuestFields):
    diet: Diet = []


class GatheringGuest(GuestFields, _Part, table=True):
    diet: str = Field(default="", max_length=200)
    # What they wrote when they answered the invitation, and their answer to the host's question.
    message: str = Field(default="", max_length=1000)
    answer: str = Field(default="", max_length=500)
    answered_at: datetime | None = None
    # Lets this guest change their own answer (see public_links.py).
    key: str = Field(default="", max_length=64)


class GuestUpdate(SQLModel):
    name: str | None = Field(default=None, min_length=1, max_length=200)
    people: int | None = Field(default=None, ge=1, le=500)
    reply: str | None = None
    note: str | None = Field(default=None, max_length=500)
    diet: Diet | None = None

    @field_validator("reply")
    @classmethod
    def _v_reply(cls, v):
        return _one_of(v, GUEST_REPLIES, "reply")


class GuestRead(GuestFields):
    id: int
    diet: Diet = []
    message: str = ""
    answer: str = ""
    answered_at: datetime | None = None
    key: str = ""


class SupplyFields(SQLModel):
    """Something to buy or bring: food, drinks, decorations, a tent."""
    title: str = Field(min_length=1, max_length=300)
    # How much, in their own words: "2 kg", "3 bottles".
    amount: str = Field(default="", max_length=60)
    # Who brings it; empty = you.
    who: str = Field(default="", max_length=200)
    cost: float | None = Field(default=None, ge=0, le=1e12)
    # Guests can pick it on the invitation.
    wanted: bool = False
    # Who paid, when the costs are shared. Empty = nobody to settle with.
    paid_by: str = Field(default="", max_length=100)


class GatheringSupply(SupplyFields, _Part, table=True):
    done: bool = False
    # The guest who picked it, and the dish it is an ingredient of.
    guest_id: int | None = None
    dish_id: int | None = None


class SupplyUpdate(SQLModel):
    title: str | None = Field(default=None, min_length=1, max_length=300)
    amount: str | None = Field(default=None, max_length=60)
    who: str | None = Field(default=None, max_length=200)
    cost: float | None = Field(default=None, ge=0, le=1e12)
    done: bool | None = None
    wanted: bool | None = None
    paid_by: str | None = Field(default=None, max_length=100)


class SupplyRead(SupplyFields):
    id: int
    done: bool
    guest_id: int | None = None
    dish_id: int | None = None


class MomentFields(SQLModel):
    """A line in the programme: 18:00 dinner is served. On a trip also a flight, a hotel, a place to see."""
    title: str = Field(min_length=1, max_length=300)
    day: date | None = None
    time: str | None = Field(default=None, max_length=5)
    note: str = Field(default="", max_length=500)
    kind: str = Field(default="", max_length=10)
    # When you land, or check out.
    end_day: date | None = None
    end_time: str | None = Field(default=None, max_length=5)
    # How long it takes. Kept in step with end_time, for what starts at a time and ends the same day.
    minutes: int | None = Field(default=None, ge=1, le=24 * 60)
    # Who sees to it.
    who: str = Field(default="", max_length=200)
    place: str = Field(default="", max_length=300)
    # Booking number and link.
    ref: str = Field(default="", max_length=100)
    url: str = Field(default="", max_length=1000)
    # Something you might do, not in the programme yet.
    idea: bool = False

    @field_validator("time", "end_time")
    @classmethod
    def _v_time(cls, v):
        return _check_time(v)

    @field_validator("kind")
    @classmethod
    def _v_kind(cls, v):
        return _one_of(v, MOMENT_KINDS, "kind")


class GatheringMoment(MomentFields, _Part, table=True):
    done: bool = False


class MomentUpdate(SQLModel):
    title: str | None = Field(default=None, min_length=1, max_length=300)
    day: date | None = None
    time: str | None = None
    note: str | None = Field(default=None, max_length=500)
    kind: str | None = None
    end_day: date | None = None
    end_time: str | None = None
    minutes: int | None = Field(default=None, ge=1, le=24 * 60)
    who: str | None = Field(default=None, max_length=200)
    done: bool | None = None
    place: str | None = Field(default=None, max_length=300)
    ref: str | None = Field(default=None, max_length=100)
    url: str | None = Field(default=None, max_length=1000)
    idea: bool | None = None

    @field_validator("time", "end_time")
    @classmethod
    def _v_time(cls, v):
        return _check_time(v)

    @field_validator("kind")
    @classmethod
    def _v_kind(cls, v):
        return _one_of(v, MOMENT_KINDS, "kind")


class MomentRead(MomentFields):
    id: int
    done: bool = False


class MomentShift(SQLModel):
    """Running late (or early): this line and what comes after it that day move along."""
    minutes: int = Field(ge=-12 * 60, le=12 * 60)


class ChecklistFields(SQLModel):
    """A checklist of the person's own: "The morning of", "Ask the venue"."""
    title: str = Field(min_length=1, max_length=100)


class GatheringChecklist(ChecklistFields, _Part, table=True):
    pass


class ChecklistUpdate(SQLModel):
    title: str | None = Field(default=None, min_length=1, max_length=100)


class CheckFields(SQLModel):
    """A line on a checklist, with a time and a length if it needs them."""
    title: str = Field(min_length=1, max_length=300)
    list_id: int
    time: str | None = Field(default=None, max_length=5)
    minutes: int | None = Field(default=None, ge=1, le=24 * 60)
    who: str = Field(default="", max_length=200)
    note: str = Field(default="", max_length=500)

    @field_validator("time")
    @classmethod
    def _v_time(cls, v):
        return _check_time(v)


class GatheringCheck(CheckFields, _Part, table=True):
    list_id: int = Field(index=True)
    done: bool = False
    # The order on the list; new lines come last.
    position: float = 0


class CheckUpdate(SQLModel):
    title: str | None = Field(default=None, min_length=1, max_length=300)
    list_id: int | None = None
    time: str | None = None
    minutes: int | None = Field(default=None, ge=1, le=24 * 60)
    who: str | None = Field(default=None, max_length=200)
    note: str | None = Field(default=None, max_length=500)
    done: bool | None = None
    position: float | None = None

    @field_validator("time")
    @classmethod
    def _v_time(cls, v):
        return _check_time(v)


class CheckRead(CheckFields):
    id: int
    done: bool
    position: float


class ChecklistRead(ChecklistFields):
    id: int
    checks: list[CheckRead] = []


class CostFields(SQLModel):
    """A bigger cost: the venue, the caterer, the flights. Often something you book."""
    title: str = Field(min_length=1, max_length=200)
    category: str = Field(default="", max_length=60)
    estimate: float | None = Field(default=None, ge=0, le=1e12)
    actual: float | None = Field(default=None, ge=0, le=1e12)
    deposit: float | None = Field(default=None, ge=0, le=1e12)
    deposit_paid: bool = False
    paid: bool = False
    booked: bool = False
    # When the rest is to be paid: a task to pay it is made for that day.
    due_date: date | None = None
    contact: str = Field(default="", max_length=200)
    phone: str = Field(default="", max_length=50)
    email: str = Field(default="", max_length=200)
    url: str = Field(default="", max_length=1000)
    note: str = Field(default="", max_length=1000)
    paid_by: str = Field(default="", max_length=100)


class CostCreate(CostFields):
    # When to send a reminder to pay (UTC); the app works it out from the person's local time.
    remind_at: datetime | None = None


class GatheringCost(CostFields, _Part, table=True):
    # The task to pay it.
    task_id: int | None = Field(default=None, index=True)


class CostUpdate(SQLModel):
    title: str | None = Field(default=None, min_length=1, max_length=200)
    category: str | None = Field(default=None, max_length=60)
    estimate: float | None = Field(default=None, ge=0, le=1e12)
    actual: float | None = Field(default=None, ge=0, le=1e12)
    deposit: float | None = Field(default=None, ge=0, le=1e12)
    deposit_paid: bool | None = None
    paid: bool | None = None
    booked: bool | None = None
    due_date: date | None = None
    contact: str | None = Field(default=None, max_length=200)
    phone: str | None = Field(default=None, max_length=50)
    email: str | None = Field(default=None, max_length=200)
    url: str | None = Field(default=None, max_length=1000)
    note: str | None = Field(default=None, max_length=1000)
    paid_by: str | None = Field(default=None, max_length=100)
    remind_at: datetime | None = None


class CostRead(CostFields):
    id: int


class DishFields(SQLModel):
    title: str = Field(min_length=1, max_length=200)
    course: str = Field(default="", max_length=10)
    # One per line; they can go on the shopping list.
    ingredients: str = Field(default="", max_length=5000)
    url: str = Field(default="", max_length=1000)
    note: str = Field(default="", max_length=1000)
    # Minutes of work, minutes in the oven or on the stove, and minutes to rest or cool before serving.
    prep_min: int | None = Field(default=None, ge=0, le=2880)
    cook_min: int | None = Field(default=None, ge=0, le=2880)
    rest_min: int | None = Field(default=None, ge=0, le=2880)

    @field_validator("course")
    @classmethod
    def _v_course(cls, v):
        return _one_of(v, COURSES, "course")


class DishCreate(DishFields):
    contains: Contains = []


class GatheringDish(DishFields, _Part, table=True):
    contains: str = Field(default="", max_length=200)


class DishUpdate(SQLModel):
    title: str | None = Field(default=None, min_length=1, max_length=200)
    course: str | None = None
    ingredients: str | None = Field(default=None, max_length=5000)
    url: str | None = Field(default=None, max_length=1000)
    note: str | None = Field(default=None, max_length=1000)
    prep_min: int | None = Field(default=None, ge=0, le=2880)
    cook_min: int | None = Field(default=None, ge=0, le=2880)
    rest_min: int | None = Field(default=None, ge=0, le=2880)
    contains: Contains | None = None

    @field_validator("course")
    @classmethod
    def _v_course(cls, v):
        return _one_of(v, COURSES, "course")


class DietClash(SQLModel):
    name: str
    avoids: list[str]


class DishRead(DishFields):
    id: int
    contains: Contains = []
    # Guests who can't eat it, going by the diets ticked for them.
    clashes: list[DietClash] = []


class CookingStep(SQLModel):
    # Minutes before the food is served, and the clock time once there is one.
    before_min: int
    time: str | None
    # How many days before; 0 = the same day.
    days_before: int = 0
    text: str
    dish_id: int


class PackingFields(SQLModel):
    title: str = Field(min_length=1, max_length=200)
    # Whose bag; empty = everyone's.
    who: str = Field(default="", max_length=100)


class GatheringPack(PackingFields, _Part, table=True):
    done: bool = False


class PackingUpdate(SQLModel):
    title: str | None = Field(default=None, min_length=1, max_length=200)
    who: str | None = Field(default=None, max_length=100)
    done: bool | None = None


class PackingRead(PackingFields):
    id: int
    done: bool


class DateOptionFields(SQLModel):
    """A day guests can vote for on the invitation."""
    day: date
    time: str | None = Field(default=None, max_length=5)

    @field_validator("time")
    @classmethod
    def _v_time(cls, v):
        return _check_time(v)


class GatheringDate(DateOptionFields, _Part, table=True):
    pass


class DateOptionUpdate(SQLModel):
    day: date | None = None
    time: str | None = None

    @field_validator("time")
    @classmethod
    def _v_time(cls, v):
        return _check_time(v)


class GatheringVote(SQLModel, table=True):
    date_id: int = Field(primary_key=True)
    guest_id: int = Field(primary_key=True)
    gathering_id: int = Field(index=True)
    vote: str = Field(max_length=10)


class DateOptionRead(DateOptionFields):
    id: int
    yes: list[str] = []
    maybe: list[str] = []
    no: list[str] = []


class GatheringMember(SQLModel, table=True):
    """Someone with an account here who plans along."""
    gathering_id: int = Field(primary_key=True)
    user_id: int = Field(primary_key=True, foreign_key="user.id", index=True)


class MemberRead(SQLModel):
    user_id: int
    username: str
    owner: bool = False
    me: bool = False


class MembersBody(SQLModel):
    user_ids: list[int] = Field(max_length=200)


class GatheringTask(SQLModel):
    """A task of someone else who plans along."""
    id: int
    title: str
    done: bool
    due_date: date | None = None
    user_id: int
    username: str = ""


class GatheringTaskUpdate(SQLModel):
    done: bool | None = None
    # Give the task to someone else who plans along.
    user_id: int | None = None


class GatheringTemplate(SQLModel, table=True):
    """A plan or a packing list to use again."""
    id: int | None = Field(default=None, primary_key=True)
    user_id: int | None = Field(default=None, foreign_key="user.id", index=True)
    # "plan" or "packing"
    what: str = Field(default="plan", max_length=10)
    name: str = Field(max_length=100)
    icon: str = Field(default="", max_length=32)
    kind: str = Field(default="other", max_length=20)
    data: str = "{}"
    created_at: datetime = Field(default_factory=utcnow)


class TemplateRead(SQLModel):
    # "birthday" for the ones that come with TUDU, a number for the person's own.
    key: str
    mine: bool = False
    what: str = "plan"
    name: str
    icon: str = ""
    kind: str = "other"
    parts: Parts = []
    plan: list[PlanTask] = []
    packing: list[str] = []


class TemplateSave(SQLModel):
    name: str = Field(min_length=1, max_length=100)


class TemplateUse(SQLModel):
    key: str = Field(min_length=1, max_length=40)


class CategoryTotal(SQLModel):
    category: str
    # What it's expected to cost: the actual price where it's known, the estimate where it isn't.
    expected: float = 0
    estimate: float = 0
    actual: float = 0


class GatheringTotals(SQLModel):
    expected: float = 0
    paid: float = 0
    categories: list[CategoryTotal] = []


class Settlement(SQLModel):
    from_name: str
    to_name: str
    amount: float


class GatheringRead(GatheringFields):
    id: int
    status: str
    created_at: datetime
    updated_at: datetime
    parts: Parts = []
    sharers: list[str] = []
    # Whether it's this person's own gathering; members can do everything but delete it.
    mine: bool = True
    members: list[MemberRead] = []
    link: PublicLinkRead | None = None
    guests: list[GuestRead] = []
    supplies: list[SupplyRead] = []
    moments: list[MomentRead] = []
    lists: list[ChecklistRead] = []
    costs: list[CostRead] = []
    dishes: list[DishRead] = []
    packing: list[PackingRead] = []
    dates: list[DateOptionRead] = []
    # Worked out from the rest.
    cooking: list[CookingStep] = []
    totals: GatheringTotals = GatheringTotals()
    settle: list[Settlement] = []
    others_tasks: list[GatheringTask] = []


class InvitationAnswer(SQLModel):
    """What a guest sends from the invitation."""
    name: str = Field(min_length=1, max_length=200)
    # Empty while they only vote for a day.
    reply: str = Field(default="", max_length=10)
    people: int = Field(default=1, ge=1, le=20)
    diet: Diet = []
    note: str = Field(default="", max_length=500)
    message: str = Field(default="", max_length=1000)
    answer: str = Field(default="", max_length=500)
    votes: dict[int, str] = {}

    @field_validator("reply")
    @classmethod
    def _v_reply(cls, v):
        return _one_of(v, ("", *VOTES), "reply")

    @field_validator("votes")
    @classmethod
    def _v_votes(cls, v):
        if len(v) > 60:
            raise ValueError("Too many votes")
        for vote in v.values():
            _one_of(vote, VOTES, "vote")
        return v


class InvitationBring(SQLModel):
    supply_id: int
    bring: bool


# ---------- Chat ----------

class ChatRoom(SQLModel, table=True):
    """A chat room. "Everyone" rooms include every account, also ones made later."""
    id: int | None = Field(default=None, primary_key=True)
    name: str = Field(max_length=80)
    icon: str = Field(default="", max_length=32)
    everyone: bool = False
    # The room every server starts with; it can't be deleted.
    is_default: bool = False
    created_by: int | None = Field(default=None, foreign_key="user.id")
    created_at: datetime = Field(default_factory=utcnow)
    # Time of the newest message (or of the room's making), for sorting.
    last_at: datetime = Field(default_factory=utcnow)


class ChatMember(SQLModel, table=True):
    """Who is in a room that isn't for everyone."""
    id: int | None = Field(default=None, primary_key=True)
    room_id: int = Field(foreign_key="chatroom.id", index=True)
    user_id: int = Field(foreign_key="user.id", index=True)


class ChatRead(SQLModel, table=True):
    """How far each person has read in each room."""
    id: int | None = Field(default=None, primary_key=True)
    room_id: int = Field(foreign_key="chatroom.id", index=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    last_read_id: int = 0
    # No notifications from this room.
    muted: bool = False


class ChatMessage(SQLModel, table=True):
    id: int | None = Field(default=None, primary_key=True)
    room_id: int = Field(foreign_key="chatroom.id", index=True)
    # Empty once the account is deleted; the name stays on the message.
    user_id: int | None = Field(default=None, foreign_key="user.id", index=True)
    author: str = Field(default="", max_length=60)
    body: str = Field(default="", max_length=4000)
    created_at: datetime = Field(default_factory=utcnow)
    edited_at: datetime | None = None
    # When someone last added or removed a reaction, so open rooms fetch it again.
    reacted_at: datetime | None = None
    deleted: bool = False


class ChatReaction(SQLModel, table=True):
    """One person's emoji on a chat message."""
    __table_args__ = (UniqueConstraint("message_id", "user_id", "emoji"),)
    id: int | None = Field(default=None, primary_key=True)
    message_id: int = Field(foreign_key="chatmessage.id", index=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    emoji: str = Field(max_length=40)


class ReactionRead(SQLModel):
    """An emoji on a message or post, with everyone who put it there."""
    emoji: str
    people: list[str] = []
    mine: bool = False


class ReactionSet(SQLModel):
    """Add an emoji (on) or take yours away. An ordinary emoji, or "my:<id>" for a painted one."""
    emoji: str = Field(min_length=1, max_length=40)
    on: bool = True

    @field_validator("emoji")
    @classmethod
    def _emoji(cls, v: str) -> str:
        own = re.fullmatch(r"my:[a-z0-9_]{1,29}", v)
        # Only emoji, not words. ℹ is the one emoji that Unicode counts as a letter.
        plain = any(ord(c) >= 0xA9 for c in v) and not any(c.isspace() or (c.isalpha() and c != "ℹ") for c in v)
        if not own and not plain:
            raise ValueError("Pick an emoji")
        return v


def _chat_utc(dt: datetime | None) -> str | None:
    return None if dt is None else as_utc(dt).replace(tzinfo=None).isoformat(timespec="seconds") + "Z"


class ChatPerson(SQLModel):
    id: int
    username: str


class ChatRoomCreate(SQLModel):
    name: str = Field(min_length=1, max_length=80)
    icon: str = Field(default="", max_length=32)
    everyone: bool = False
    # Who else is in it (you always are).
    member_ids: list[int] = Field(default=[], max_length=500)


class ChatRoomUpdate(SQLModel):
    name: str | None = Field(default=None, min_length=1, max_length=80)
    icon: str | None = Field(default=None, max_length=32)
    everyone: bool | None = None
    member_ids: list[int] | None = Field(default=None, max_length=500)


class ChatMessageRead(SQLModel):
    id: int
    room_id: int
    user_id: int | None
    author: str
    body: str
    created_at: datetime
    edited_at: datetime | None
    deleted: bool
    mine: bool = False
    reactions: list[ReactionRead] = []

    @field_serializer("created_at", "edited_at")
    def _utc(self, dt: datetime | None) -> str | None:
        return _chat_utc(dt)


class ChatRoomRead(SQLModel):
    id: int
    name: str
    icon: str
    everyone: bool
    is_default: bool
    created_by: int | None
    created_at: datetime
    last_at: datetime
    members: list[ChatPerson] = []
    unread: int = 0
    last_read_id: int = 0
    last_message: ChatMessageRead | None = None
    muted: bool = False
    # Some of the unread messages @mention you.
    mentioned: bool = False
    # You made it (or are an admin): you can rename it, change who's in it and delete it.
    can_manage: bool = False

    @field_serializer("created_at", "last_at")
    def _utc(self, dt: datetime | None) -> str | None:
        return _chat_utc(dt)


class ChatMessageCreate(SQLModel):
    body: str = Field(min_length=1, max_length=4000)


class ChatReadMark(SQLModel):
    last_read_id: int | None = Field(default=None, ge=0)
    muted: bool | None = None

# ---------- Message boards (the forum part of Chat) ----------

class ForumBoard(SQLModel, table=True):
    """A message board: topics with replies, for everyone on the server."""
    id: int | None = Field(default=None, primary_key=True)
    name: str = Field(max_length=80)
    icon: str = Field(default="", max_length=32)
    description: str = Field(default="", max_length=300)
    # For everyone on the server, or private: only the people invited (see ForumBoardMember).
    everyone: bool = True
    # The board every server starts with; it can't be deleted.
    is_default: bool = False
    created_by: int | None = Field(default=None, foreign_key="user.id")
    created_at: datetime = Field(default_factory=utcnow)
    # Time of the newest post (or of the board's making), for sorting.
    last_at: datetime = Field(default_factory=utcnow)


class ForumBoardMember(SQLModel, table=True):
    """Who is invited to a private board."""
    id: int | None = Field(default=None, primary_key=True)
    board_id: int = Field(foreign_key="forumboard.id", index=True)
    user_id: int = Field(foreign_key="user.id", index=True)


class ForumTopic(SQLModel, table=True):
    id: int | None = Field(default=None, primary_key=True)
    board_id: int = Field(foreign_key="forumboard.id", index=True)
    user_id: int | None = Field(default=None, foreign_key="user.id", index=True)
    author: str = Field(default="", max_length=60)
    title: str = Field(max_length=160)
    pinned: bool = False
    # No new replies (the board's maker and admins still can).
    locked: bool = False
    created_at: datetime = Field(default_factory=utcnow)
    last_at: datetime = Field(default_factory=utcnow)


class ForumPost(SQLModel, table=True):
    """A post in a topic. The first one is what the topic starter wrote."""
    id: int | None = Field(default=None, primary_key=True)
    topic_id: int = Field(foreign_key="forumtopic.id", index=True)
    user_id: int | None = Field(default=None, foreign_key="user.id", index=True)
    author: str = Field(default="", max_length=60)
    body: str = Field(default="", max_length=10000)
    # The post this one answers (shown as a quote).
    reply_to: int | None = None
    created_at: datetime = Field(default_factory=utcnow)
    edited_at: datetime | None = None
    # When someone last added or removed a reaction, so open topics fetch it again.
    reacted_at: datetime | None = None
    deleted: bool = False


class ForumReaction(SQLModel, table=True):
    """One person's emoji on a post."""
    __table_args__ = (UniqueConstraint("post_id", "user_id", "emoji"),)
    id: int | None = Field(default=None, primary_key=True)
    post_id: int = Field(foreign_key="forumpost.id", index=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    emoji: str = Field(max_length=40)


class ForumRead(SQLModel, table=True):
    """How far each person has read in each topic."""
    id: int | None = Field(default=None, primary_key=True)
    topic_id: int = Field(foreign_key="forumtopic.id", index=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    last_read_id: int = 0
    # No notifications about replies here (an @mention still comes through).
    muted: bool = False
    # Hear about every reply, also without having written here.
    following: bool = False


# How much a person hears from a board:
#   all     every new topic and every reply
#   topics  new topics, and replies in topics you follow (started, wrote in or followed) -- the default
#   mine    only replies in topics you follow
#   off     nothing (an @mention still comes through)
FORUM_NOTIFY_LEVELS = ("all", "topics", "mine", "off")
FORUM_NOTIFY_DEFAULT = "topics"


class ForumBoardNotify(SQLModel, table=True):
    """A person's notification setting for a board (no row: the default)."""
    id: int | None = Field(default=None, primary_key=True)
    board_id: int = Field(foreign_key="forumboard.id", index=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    level: str = Field(default=FORUM_NOTIFY_DEFAULT, max_length=10)


class ForumMention(SQLModel, table=True):
    """Someone was @mentioned in a post."""
    id: int | None = Field(default=None, primary_key=True)
    post_id: int = Field(foreign_key="forumpost.id", index=True)
    topic_id: int = Field(foreign_key="forumtopic.id", index=True)
    user_id: int = Field(foreign_key="user.id", index=True)


class ForumQuote(SQLModel):
    id: int
    author: str
    body: str
    deleted: bool = False


class ForumPostRead(SQLModel):
    id: int
    topic_id: int
    user_id: int | None
    author: str
    body: str
    reply_to: ForumQuote | None = None
    created_at: datetime
    edited_at: datetime | None
    deleted: bool
    mine: bool = False
    reactions: list[ReactionRead] = []

    @field_serializer("created_at", "edited_at")
    def _utc(self, dt: datetime | None) -> str | None:
        return _chat_utc(dt)


class ForumLast(SQLModel):
    """The newest post somewhere, for lists."""
    topic_id: int
    topic_title: str
    post_id: int
    author: str
    mine: bool = False
    created_at: datetime

    @field_serializer("created_at")
    def _utc(self, dt: datetime | None) -> str | None:
        return _chat_utc(dt)


class ForumTopicRead(SQLModel):
    id: int
    board_id: int
    user_id: int | None
    author: str
    title: str
    pinned: bool
    locked: bool
    created_at: datetime
    last_at: datetime
    replies: int = 0
    unread: int = 0
    last_read_id: int = 0
    last: ForumLast | None = None
    # The start of the first post, for the topic list.
    excerpt: str = ""
    muted: bool = False
    mine: bool = False
    # You started it (or manage the board): you can rename it.
    can_edit: bool = False
    # You manage the board (or are an admin): pin, lock, delete, remove posts.
    can_moderate: bool = False
    following: bool = False
    # In the news list: why it's there ("mention", "new_topic" or "reply").
    reason: str = ""

    @field_serializer("created_at", "last_at")
    def _utc(self, dt: datetime | None) -> str | None:
        return _chat_utc(dt)


class ForumBoardRead(SQLModel):
    id: int
    name: str
    icon: str
    description: str
    everyone: bool = True
    is_default: bool
    created_by: int | None
    created_at: datetime
    last_at: datetime
    # Who can see a private board.
    members: list[ChatPerson] = []
    topics: int = 0
    posts: int = 0
    # Topics with posts you haven't read.
    unread_topics: int = 0
    last: ForumLast | None = None
    can_manage: bool = False
    # Your notification setting here: all, topics, mine or off.
    notify: str = "topics"

    @field_serializer("created_at", "last_at")
    def _utc(self, dt: datetime | None) -> str | None:
        return _chat_utc(dt)


class ForumBoardCreate(SQLModel):
    name: str = Field(min_length=1, max_length=80)
    icon: str = Field(default="", max_length=32)
    description: str = Field(default="", max_length=300)
    everyone: bool = True
    # Who is invited to a private board (you always are).
    member_ids: list[int] = Field(default=[], max_length=500)


class ForumBoardUpdate(SQLModel):
    name: str | None = Field(default=None, min_length=1, max_length=80)
    icon: str | None = Field(default=None, max_length=32)
    description: str | None = Field(default=None, max_length=300)
    everyone: bool | None = None
    member_ids: list[int] | None = Field(default=None, max_length=500)


class ForumTopicCreate(SQLModel):
    title: str = Field(min_length=1, max_length=160)
    body: str = Field(min_length=1, max_length=10000)


class ForumTopicUpdate(SQLModel):
    title: str | None = Field(default=None, min_length=1, max_length=160)
    pinned: bool | None = None
    locked: bool | None = None
    # Move it to another board (board managers only).
    board_id: int | None = None


class ForumPostCreate(SQLModel):
    body: str = Field(min_length=1, max_length=10000)
    reply_to: int | None = None


class ForumPostUpdate(SQLModel):
    body: str = Field(min_length=1, max_length=10000)


class ForumReadMark(SQLModel):
    last_read_id: int | None = Field(default=None, ge=0)
    muted: bool | None = None
    following: bool | None = None


class ForumNotifySet(SQLModel):
    level: str

    @field_validator("level")
    @classmethod
    def _level(cls, v: str) -> str:
        if v not in FORUM_NOTIFY_LEVELS:
            raise ValueError(f"level must be one of {', '.join(FORUM_NOTIFY_LEVELS)}")
        return v


# ---------- Journal ----------

class JournalEntry(SQLModel, table=True):
    """One diary page: what the person wrote on a day, and how the day felt."""
    id: int | None = Field(default=None, primary_key=True)
    user_id: int | None = Field(default=None, foreign_key="user.id", index=True)
    day: date = Field(index=True)
    # An emoji (or "my:<id>" for the person's own painted ones); empty = not set.
    mood: str = Field(default="", max_length=32)
    text: str = Field(default="", max_length=100_000)
    created_at: datetime = Field(default_factory=utcnow)
    updated_at: datetime = Field(default_factory=utcnow)


class JournalWrite(SQLModel):
    mood: str = Field(default="", max_length=32)
    text: str = Field(default="", max_length=100_000)


class JournalRead(SQLModel):
    day: date
    mood: str
    text: str
    created_at: datetime
    updated_at: datetime

    @field_serializer("created_at", "updated_at")
    def _utc(self, dt: datetime) -> str:
        return as_utc(dt).replace(tzinfo=None).isoformat(timespec="seconds") + "Z"


# ---------- Notes ----------

class Note(SQLModel, table=True):
    """A note: a page of Markdown. Private to its owner unless shared (NoteShare)."""
    id: int | None = Field(default=None, primary_key=True)
    user_id: int | None = Field(default=None, foreign_key="user.id", index=True)
    # Made by the app that wrote the note first, so a phone can make notes offline
    # and send them later without making them twice.
    uid: str = Field(default="", max_length=64, index=True)
    title: str = Field(default="", max_length=300)
    body: str = Field(default="", max_length=500_000)
    # An emoji (or "my:<id>"); empty = the plain page mark.
    icon: str = Field(default="", max_length=32)
    # The folder it is kept in, like "Home/Garden" (folders inside folders); empty = the top.
    notebook: str = Field(default="", max_length=300)
    # "" = a Markdown note, "canvas" = a canvas board (the body is Obsidian's JSON Canvas).
    kind: str = Field(default="", max_length=12)
    pinned: bool = False
    # Keep the text out of sight (in lists, previews and when opened) until someone
    # asks to see it. Only the apps' display: the text itself is stored as usual.
    hidden: bool = False
    # A project the note belongs to (shown on the project's page too). No foreign
    # key: deleting the project just leaves the note on its own.
    project_id: int | None = None
    # Counts every change to the title or the text, so two people writing at once
    # can be merged (see notes.merge3).
    version: int = 1
    trashed_at: datetime | None = None
    updated_by: int | None = None
    created_at: datetime = Field(default_factory=utcnow)
    updated_at: datetime = Field(default_factory=utcnow)


class NoteShare(SQLModel, table=True):
    """Someone a note is shared with: to read, or to write in too."""
    id: int | None = Field(default=None, primary_key=True)
    note_id: int = Field(foreign_key="note.id", index=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    can_edit: bool = False


class NoteRevision(SQLModel, table=True):
    """The note's title and text as they were at one version: for History and merging."""
    id: int | None = Field(default=None, primary_key=True)
    note_id: int = Field(foreign_key="note.id", index=True)
    version: int
    title: str = ""
    body: str = ""
    user_id: int | None = None
    at: datetime = Field(default_factory=utcnow)
    # Which run of typing saved this (see NoteUpdate.writer), and what it sent, where
    # merging made that differ from what was saved.
    writer: str = ""
    sent_title: str | None = None
    sent_body: str | None = None


class NoteCreate(SQLModel):
    uid: str = Field(default="", max_length=64)
    title: str = Field(default="", max_length=300)
    body: str = Field(default="", max_length=500_000)
    icon: str = Field(default="", max_length=32)
    notebook: str = Field(default="", max_length=300)
    kind: str = Field(default="", max_length=12)
    pinned: bool = False
    hidden: bool = False
    project_id: int | None = None
    writer: str = Field(default="", max_length=64)


class NoteUpdate(SQLModel):
    title: str | None = Field(default=None, max_length=300)
    body: str | None = Field(default=None, max_length=500_000)
    # The version the writer started from. When the note has moved on since,
    # both people's changes are merged instead of one replacing the other.
    base_version: int | None = None
    # One id for a run of saves that build on each other. An app that keeps typing while a
    # save is on its way (or never hears back) sends the next one from the same base_version;
    # this tells the server that it continues the earlier save rather than clashing with it.
    writer: str = Field(default="", max_length=64)
    icon: str | None = Field(default=None, max_length=32)
    notebook: str | None = Field(default=None, max_length=300)
    pinned: bool | None = None
    hidden: bool | None = None
    project_id: int | None = None
    # project_id can't say "no project" with null (null = unchanged), so 0 means none.


class NoteShareItem(SQLModel):
    user_id: int
    username: str = ""
    can_edit: bool = False


class NoteRead(SQLModel):
    id: int
    uid: str
    title: str
    body: str
    icon: str
    notebook: str
    kind: str = ""
    pinned: bool
    hidden: bool = False
    project_id: int | None
    version: int
    trashed: bool
    owner_id: int
    owner: str
    mine: bool
    can_edit: bool
    shares: list[NoteShareItem] = []
    updated_by: str = ""
    created_at: datetime
    updated_at: datetime
    # Set on the answer to a save when someone else's changes were merged in
    # ("merged"), or couldn't be and are kept in History instead ("conflict").
    merge: str = ""
    # Who else wrote in the note meanwhile, when there was a merge.
    merged_with: str = ""

    @field_serializer("created_at", "updated_at")
    def _utc(self, dt: datetime) -> str:
        return as_utc(dt).replace(tzinfo=None).isoformat(timespec="seconds") + "Z"


class NoteRevisionRead(SQLModel):
    version: int
    title: str
    body: str
    by: str
    at: datetime

    @field_serializer("at")
    def _utc(self, dt: datetime) -> str:
        return as_utc(dt).replace(tzinfo=None).isoformat(timespec="seconds") + "Z"


class NoteFolder(SQLModel, table=True):
    """A folder of notes, kept even while it is empty. Paths use "/" between folders."""
    id: int | None = Field(default=None, primary_key=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    path: str = Field(max_length=300)


class NoteFile(SQLModel, table=True):
    """A picture or other file in someone's notes, linked from them as ![[name]] or [[name]]."""
    id: int | None = Field(default=None, primary_key=True)
    user_id: int = Field(foreign_key="user.id", index=True)
    name: str = Field(max_length=255, index=True)
    mime: str = Field(default="application/octet-stream", max_length=120)
    size: int = 0
    created_at: datetime = Field(default_factory=utcnow)


class NoteFileRead(SQLModel):
    id: int
    name: str
    mime: str
    size: int
    owner_id: int
