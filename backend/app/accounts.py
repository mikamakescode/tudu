"""Accounts: your own (name, password) and, for admins, everyone's."""

from fastapi import APIRouter, Depends, HTTPException, Response, status
from sqlalchemy import delete, func
from sqlmodel import Session, col, select

from .auth import clean_username, hash_password, require_admin, require_auth, require_token, verify_password
from .db import get_session
from .models import (
    AuthToken,
    Label,
    PasswordChange,
    Project,
    PushSubscription,
    Task,
    TaskLabel,
    User,
    UserCreate,
    UserRead,
    UserUpdate,
)

accounts = APIRouter(prefix="/api", dependencies=[Depends(require_auth)])


@accounts.get("/me", response_model=UserRead)
def me(user: User = Depends(require_auth)):
    return user


@accounts.post("/me/password", status_code=204)
def change_password(
    body: PasswordChange,
    user: User = Depends(require_auth),
    token: AuthToken = Depends(require_token),
    session: Session = Depends(get_session),
):
    if not verify_password(body.current_password, user.password_hash):
        raise HTTPException(status.HTTP_403_FORBIDDEN, "Your current password isn't right")
    user.password_hash = hash_password(body.new_password)
    session.add(user)
    # Log out everywhere else; this device stays logged in.
    session.exec(delete(AuthToken).where(AuthToken.user_id == user.id, AuthToken.token != token.token))
    session.commit()
    return Response(status_code=204)


# ---------- Admin: everyone's accounts ----------

admin = APIRouter(prefix="/api/users", dependencies=[Depends(require_admin)])


@admin.get("", response_model=list[UserRead])
def list_users(session: Session = Depends(get_session)):
    return session.exec(select(User).order_by(col(User.created_at), col(User.id))).all()


@admin.post("", response_model=UserRead, status_code=201)
def create_user(body: UserCreate, session: Session = Depends(get_session)):
    name = clean_username(body.username)
    if session.exec(select(User).where(User.username == name)).first():
        raise HTTPException(status.HTTP_409_CONFLICT, f"There's already an account called {name}")
    user = User(username=name, password_hash=hash_password(body.password), is_admin=body.is_admin)
    session.add(user)
    session.commit()
    session.refresh(user)
    return user


def _get_user(session: Session, user_id: int) -> User:
    user = session.get(User, user_id)
    if user is None:
        raise HTTPException(404, "Account not found")
    return user


def _admins(session: Session) -> int:
    return session.exec(select(func.count(User.id)).where(User.is_admin == True)).one()  # noqa: E712


@admin.patch("/{user_id}", response_model=UserRead)
def update_user(user_id: int, body: UserUpdate, session: Session = Depends(get_session)):
    """Set a new password for someone (they're logged out everywhere) or change admin rights."""
    user = _get_user(session, user_id)
    if body.is_admin is not None and body.is_admin != user.is_admin:
        if not body.is_admin and user.is_owner:
            raise HTTPException(status.HTTP_409_CONFLICT, "The first account always stays an admin")
        if not body.is_admin and _admins(session) <= 1:
            raise HTTPException(status.HTTP_409_CONFLICT, "There has to be at least one admin")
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
        raise HTTPException(status.HTTP_409_CONFLICT, "You can't delete your own account")
    if user.is_owner:
        raise HTTPException(status.HTTP_409_CONFLICT, "The first account can't be deleted")
    task_ids = select(Task.id).where(Task.user_id == user.id)
    label_ids = select(Label.id).where(Label.user_id == user.id)
    session.exec(delete(TaskLabel).where(col(TaskLabel.task_id).in_(task_ids)))
    session.exec(delete(TaskLabel).where(col(TaskLabel.label_id).in_(label_ids)))
    # Subtasks first, as they point at their parent.
    session.exec(delete(Task).where(Task.user_id == user.id, Task.parent_id != None))  # noqa: E711
    session.exec(delete(Task).where(Task.user_id == user.id))
    for model in (Label, Project, PushSubscription, AuthToken):
        session.exec(delete(model).where(model.user_id == user.id))
    session.delete(user)
    session.commit()
    return Response(status_code=204)
