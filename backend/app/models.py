from datetime import date, datetime, timezone

from sqlmodel import Field, SQLModel


def utcnow() -> datetime:
    return datetime.now(timezone.utc)


# ---------- Projects ----------

class ProjectBase(SQLModel):
    name: str = Field(min_length=1, max_length=200)
    color: str = Field(default="#6366f1", max_length=20)
    archived: bool = False


class Project(ProjectBase, table=True):
    id: int | None = Field(default=None, primary_key=True)
    created_at: datetime = Field(default_factory=utcnow)
    updated_at: datetime = Field(default_factory=utcnow)


class ProjectCreate(ProjectBase):
    pass


class ProjectUpdate(SQLModel):
    name: str | None = Field(default=None, min_length=1, max_length=200)
    color: str | None = Field(default=None, max_length=20)
    archived: bool | None = None


class ProjectRead(ProjectBase):
    id: int
    created_at: datetime
    updated_at: datetime
    task_count: int = 0
    done_count: int = 0


# ---------- Tasks ----------

class TaskBase(SQLModel):
    title: str = Field(min_length=1, max_length=500)
    notes: str = ""
    due_date: date | None = None
    # 0 = none, 1 = low, 2 = medium, 3 = high
    priority: int = Field(default=0, ge=0, le=3)
    project_id: int | None = Field(default=None, foreign_key="project.id", ondelete="SET NULL")
    sort_order: float = 0


class Task(TaskBase, table=True):
    id: int | None = Field(default=None, primary_key=True)
    done: bool = False
    done_at: datetime | None = None
    created_at: datetime = Field(default_factory=utcnow)
    updated_at: datetime = Field(default_factory=utcnow)


class TaskCreate(TaskBase):
    pass


class TaskUpdate(SQLModel):
    title: str | None = Field(default=None, min_length=1, max_length=500)
    notes: str | None = None
    due_date: date | None = None
    priority: int | None = Field(default=None, ge=0, le=3)
    project_id: int | None = None
    sort_order: float | None = None
    done: bool | None = None


class TaskRead(TaskBase):
    id: int
    done: bool
    done_at: datetime | None
    created_at: datetime
    updated_at: datetime


# ---------- Auth ----------

class AuthToken(SQLModel, table=True):
    token: str = Field(primary_key=True)
    created_at: datetime = Field(default_factory=utcnow)
    last_used_at: datetime = Field(default_factory=utcnow)


class LoginRequest(SQLModel):
    password: str


class LoginResponse(SQLModel):
    token: str
