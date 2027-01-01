"""Accounts: your own (name, password) and, for admins, everyone's."""

from datetime import timedelta

from fastapi import APIRouter, Depends, HTTPException, Response, status
from sqlalchemy import delete, func
from sqlmodel import Session, col, select

from .auth import (
    clean_username,
    hash_password,
    new_api_key,
    require_admin,
    require_auth,
    require_login,
    verify_password,
)
from .chat_routes import forget_user
from .forum_routes import forget_user as forget_forum_user
from .gather_routes import forget_user_gatherings
from .cleaning_routes import forget_user_cleaning
from .habit_routes import forget_user_habits
from .i18n import N_, tr
from .kitchen_routes import forget_user_kitchen
from .workout_routes import forget_user_workouts
from .note_routes import forget_user_notes
from .organizer_routes import drop_files, forget_user_organizer
from .dav_store import forget_user_calendars
from .db import get_session
from .project_extras import forget_extras
from .wish_routes import drop_pictures, forget_wishes
from .models import (
    ApiKeyCreate,
    ApiKeyCreated,
    ApiKeyRead,
    AuthToken,
    CalendarFeed,
    CalendarShare,
    CalendarTrash,
    EventAlarmSent,
    EventNotify,
    EventShare,
    Evening,
    EveningUpdate,
    Goal,
    GoalEntry,
    GoalEvent,
    JournalEntry,
    Label,
    PasswordChange,
    PlanTemplate,
    Plant,
    PlantLog,
    PlantHome,
    PrepHome,
    PrepItem,
    Project,
    EventGuest,
    PublicLink,
    PushSubscription,
    TabSettings,
    LanguageSetting,
    Task,
    TaskLabel,
    User,
    UserCreate,
    UserRead,
    UserUpdate,
    utcnow,
)

accounts = APIRouter(prefix="/api", dependencies=[Depends(require_auth)])


@accounts.get("/me", response_model=UserRead)
def me(user: User = Depends(require_auth)):
    return user


@accounts.post("/me/password", status_code=204)
def change_password(
    body: PasswordChange,
    user: User = Depends(require_auth),
    token: AuthToken = Depends(require_login),
    session: Session = Depends(get_session),
):
    if not verify_password(body.current_password, user.password_hash):
        raise HTTPException(status.HTTP_403_FORBIDDEN, tr("Your current password isn't right"))
    user.password_hash = hash_password(body.new_password)
    session.add(user)
    # Log out everywhere else; this device stays logged in. API keys keep working.
    session.exec(
        delete(AuthToken).where(
            AuthToken.user_id == user.id, AuthToken.token != token.token, AuthToken.kind == "login"
        )
    )
    session.commit()
    return Response(status_code=204)


@accounts.put("/me/language", status_code=204)
def put_language(body: LanguageSetting, user: User = Depends(require_auth), session: Session = Depends(get_session)):
    """The language of what Tudu sends by itself, and what a new device starts in."""
    user.language = body.language
    session.add(user)
    session.commit()
    return Response(status_code=204)


@accounts.get("/me/tabs", response_model=TabSettings)
def get_tabs(user: User = Depends(require_auth)):
    return TabSettings(hidden=[t for t in user.hidden_tabs.split(",") if t])


@accounts.put("/me/tabs", response_model=TabSettings)
def put_tabs(body: TabSettings, user: User = Depends(require_auth), session: Session = Depends(get_session)):
    """Which tabs are switched off, on all of this person's devices. Today always stays."""
    hidden = [t for t in dict.fromkeys(body.hidden) if t != "today"]
    user.hidden_tabs = ",".join(hidden)
    session.add(user)
    session.commit()
    return TabSettings(hidden=hidden)


@accounts.get("/me/evening", response_model=Evening)
def get_evening(user: User = Depends(require_auth)):
    return user


@accounts.patch("/me/evening", response_model=Evening)
def patch_evening(body: EveningUpdate, user: User = Depends(require_auth), session: Session = Depends(get_session)):
    """Change the evening close's settings, or close a day.

    A phone that was offline can send an older day late: the latest closed day stays.
    """
    if body.evening_from is not None:
        user.evening_from = body.evening_from
    if body.full_day_min is not None:
        user.full_day_min = body.full_day_min
    if body.closed_day is not None:
        # Somewhere on earth it can already be tomorrow, but no later than that.
        if body.closed_day > utcnow().date() + timedelta(days=1):
            raise HTTPException(422, tr("That day isn't here yet"))
        if user.closed_day is None or body.closed_day > user.closed_day:
            user.closed_day = body.closed_day
    session.add(user)
    session.commit()
    session.refresh(user)
    return user


# ---------- Your API keys (for scripts and AI assistants) ----------

def _key_read(row: AuthToken) -> ApiKeyRead:
    return ApiKeyRead(id=row.token[:16], name=row.name, created_at=row.created_at, last_used_at=row.last_used_at)


@accounts.get("/me/api-keys", response_model=list[ApiKeyRead])
def list_api_keys(
    user: User = Depends(require_auth), _login: AuthToken = Depends(require_login), session: Session = Depends(get_session)
):
    rows = session.exec(
        select(AuthToken).where(AuthToken.user_id == user.id, AuthToken.kind == "api").order_by(col(AuthToken.created_at))
    ).all()
    return [_key_read(r) for r in rows]


@accounts.post("/me/api-keys", response_model=ApiKeyCreated, status_code=201)
def create_api_key(
    body: ApiKeyCreate,
    user: User = Depends(require_auth),
    _login: AuthToken = Depends(require_login),
    session: Session = Depends(get_session),
):
    """Make a key that works like being logged in as you. It is only shown this once."""
    key, row = new_api_key(session, user, body.name)
    return ApiKeyCreated(key=key, **_key_read(row).model_dump())


@accounts.delete("/me/api-keys/{key_id}", status_code=204)
def delete_api_key(
    key_id: str,
    user: User = Depends(require_auth),
    _login: AuthToken = Depends(require_login),
    session: Session = Depends(get_session),
):
    rows = session.exec(select(AuthToken).where(AuthToken.user_id == user.id, AuthToken.kind == "api")).all()
    row = next((r for r in rows if r.token[:16] == key_id), None)
    if row is None:
        raise HTTPException(404, tr("API key not found"))
    session.delete(row)
    session.commit()
    return Response(status_code=204)


# ---------- Admin: everyone's accounts ----------

admin = APIRouter(prefix="/api/users", dependencies=[Depends(require_admin)])

# An admin could simply switch it off again.
CHILD_ADMIN = N_("A child's account can't be an admin")


@admin.get("", response_model=list[UserRead])
def list_users(session: Session = Depends(get_session)):
    return session.exec(select(User).order_by(col(User.created_at), col(User.id))).all()


@admin.post("", response_model=UserRead, status_code=201)
def create_user(body: UserCreate, session: Session = Depends(get_session)):
    name = clean_username(body.username)
    if session.exec(select(User).where(User.username == name)).first():
        raise HTTPException(status.HTTP_409_CONFLICT, tr("There's already an account called {name}", name=name))
    if body.is_admin and body.is_child:
        raise HTTPException(status.HTTP_409_CONFLICT, tr(CHILD_ADMIN))
    user = User(
        username=name, password_hash=hash_password(body.password), is_admin=body.is_admin, is_child=body.is_child
    )
    session.add(user)
    session.commit()
    session.refresh(user)
    return user


def _get_user(session: Session, user_id: int) -> User:
    user = session.get(User, user_id)
    if user is None:
        raise HTTPException(404, tr("Account not found"))
    return user


def _admins(session: Session) -> int:
    return session.exec(select(func.count(User.id)).where(User.is_admin == True)).one()  # noqa: E712


@admin.patch("/{user_id}", response_model=UserRead)
def update_user(user_id: int, body: UserUpdate, session: Session = Depends(get_session)):
    """Set a new password for someone (they're logged out everywhere), change admin rights, or say it's a child's."""
    user = _get_user(session, user_id)
    is_admin = user.is_admin if body.is_admin is None else body.is_admin
    is_child = user.is_child if body.is_child is None else body.is_child
    if is_admin and is_child:
        raise HTTPException(status.HTTP_409_CONFLICT, tr(CHILD_ADMIN))
    user.is_child = is_child
    if body.is_admin is not None and body.is_admin != user.is_admin:
        if not body.is_admin and user.is_owner:
            raise HTTPException(status.HTTP_409_CONFLICT, tr("The first account always stays an admin"))
        if not body.is_admin and _admins(session) <= 1:
            raise HTTPException(status.HTTP_409_CONFLICT, tr("There has to be at least one admin"))
        user.is_admin = body.is_admin
    if body.password is not None:
        user.password_hash = hash_password(body.password)
        session.exec(delete(AuthToken).where(AuthToken.user_id == user.id))
    session.add(user)
    session.commit()
    session.refresh(user)
    return user


@admin.delete("/{user_id}", status_code=204)
def delete_user(user_id: int, me: User = Depends(require_auth), session: Session = Depends(get_session)):
    """Delete an account and everything in it: tasks, projects, labels and logins."""
    user = _get_user(session, user_id)
    if user.id == me.id:
        raise HTTPException(status.HTTP_409_CONFLICT, tr("You can't delete your own account"))
    if user.is_owner:
        raise HTTPException(status.HTTP_409_CONFLICT, tr("The first account can't be deleted"))
    forget_user(session, user.id)
    forget_forum_user(session, user.id)
    forget_user_notes(session, user.id)
    forget_user_gatherings(session, user.id)
    forget_user_cleaning(session, user.id)
    forget_user_habits(session, user.id)
    forget_user_kitchen(session, user.id)
    forget_user_workouts(session, user.id)
    forget_user_calendars(session, user.id)
    pictures = forget_extras(session, user_id=user.id)
    wish_pictures = forget_wishes(session, user.id)
    home_pictures = forget_user_organizer(session, user.id)
    task_ids = select(Task.id).where(Task.user_id == user.id)
    label_ids = select(Label.id).where(Label.user_id == user.id)
    session.exec(delete(TaskLabel).where(col(TaskLabel.task_id).in_(task_ids)))
    session.exec(delete(TaskLabel).where(col(TaskLabel.label_id).in_(label_ids)))
    # Subtasks first, as they point at their parent.
    session.exec(delete(Task).where(Task.user_id == user.id, Task.parent_id != None))  # noqa: E711
    session.exec(delete(Task).where(Task.user_id == user.id))
    for model in (PublicLink, EventGuest, JournalEntry, GoalEvent, GoalEntry, Goal, PlantLog, Plant, PlantHome, PrepItem, PrepHome, Label, Project, PushSubscription, AuthToken, CalendarFeed, CalendarTrash, EventAlarmSent, EventNotify, PlanTemplate):
        session.exec(delete(model).where(model.user_id == user.id))
    for model in (CalendarShare, EventShare):
        session.exec(delete(model).where((model.owner_id == user.id) | (model.with_user_id == user.id)))
    session.delete(user)
    session.commit()
    for path in pictures:
        path.unlink(missing_ok=True)
    drop_pictures(wish_pictures)
    drop_files(home_pictures)
    return Response(status_code=204)
