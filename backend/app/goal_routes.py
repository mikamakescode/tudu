"""The /api/goals endpoints: goals with steps (tasks) or a number to reach.

A goal's steps are ordinary tasks with goal_id set, so they show up in Today,
Week and the Calendar once they get a date. Tasks in a linked project count as
steps too. "Number" goals add up entries such as "ran 5 km".
"""

from fastapi import APIRouter, Depends, HTTPException, Response
from sqlalchemy import case
from sqlmodel import Session, col, func, select

from . import goal_history
from .auth import require_auth
from .db import get_session
from .i18n import tr
from .models import (
    Goal,
    GoalCreate,
    GoalEntry,
    GoalEntryCreate,
    GoalEntryRead,
    GoalEventRead,
    GoalRead,
    GoalUpdate,
    Project,
    Task,
    User,
    utcnow,
)
from .routes import LocalDate, _local_today

goals_api = APIRouter(prefix="/api", dependencies=[Depends(require_auth)])


def _steps_query(goal: Goal):
    return select(func.count(), func.sum(case((col(Task.done), 1), else_=0))).where(
        Task.user_id == goal.user_id, Task.parent_id == None, goal_history.linked(goal)  # noqa: E711
    )


def _read(session: Session, goal: Goal) -> GoalRead:
    total, done = session.exec(_steps_query(goal)).one()
    total, done = int(total or 0), int(done or 0)
    amount = float(
        session.exec(select(func.coalesce(func.sum(GoalEntry.amount), 0)).where(GoalEntry.goal_id == goal.id)).one()
    )
    if goal.status == "achieved":
        progress = 1.0
    elif goal.kind == "number":
        progress = min(1.0, max(0.0, amount / goal.target)) if goal.target else 0.0
    else:
        progress = done / total if total else 0.0
    return GoalRead(
        **goal.model_dump(), steps_total=total, steps_done=done, amount=amount, progress=round(progress, 4)
    )


def _get(session: Session, user: User, goal_id: int) -> Goal:
    goal = session.get(Goal, goal_id)
    if goal is None or goal.user_id != user.id:
        raise HTTPException(404, tr("Goal not found"))
    return goal


def _save(session: Session, goal: Goal) -> GoalRead:
    goal.updated_at = utcnow()
    session.add(goal)
    session.commit()
    session.refresh(goal)
    return _read(session, goal)


def _check_project(session: Session, user: User, project_id: int | None) -> None:
    if project_id is None:
        return
    project = session.get(Project, project_id)
    if project is None or project.user_id != user.id:
        raise HTTPException(404, tr("Project not found"))


@goals_api.get("/goals", response_model=list[GoalRead])
def list_goals(session: Session = Depends(get_session), user: User = Depends(require_auth)):
    goals = session.exec(
        select(Goal).where(Goal.user_id == user.id).order_by(col(Goal.sort_order), col(Goal.id))
    ).all()
    return [_read(session, g) for g in goals]


@goals_api.post("/goals", response_model=GoalRead, status_code=201)
def create_goal(body: GoalCreate, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    _check_project(session, user, body.project_id)
    goal = Goal.model_validate(body.model_dump(exclude={"steps"}), update={"user_id": user.id})
    # New goals go to the top.
    lowest = session.exec(select(func.min(Goal.sort_order)).where(Goal.user_id == user.id)).one()
    goal.sort_order = (lowest or 0) - 1
    session.add(goal)
    session.flush()
    goal_history.log(session, goal, "created", tr("Goal started"))
    for i, title in enumerate(t.strip() for t in body.steps):
        if title:
            session.add(Task(title=title[:500], goal_id=goal.id, user_id=user.id, sort_order=i + 1))
    session.commit()
    session.refresh(goal)
    return _read(session, goal)


@goals_api.get("/goals/{goal_id}", response_model=GoalRead)
def get_goal(goal_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    return _read(session, _get(session, user, goal_id))


@goals_api.patch("/goals/{goal_id}", response_model=GoalRead)
def update_goal(
    goal_id: int,
    body: GoalUpdate,
    session: Session = Depends(get_session),
    user: User = Depends(require_auth),
    x_local_date: str | None = LocalDate,
):
    goal = _get(session, user, goal_id)
    changes = body.model_dump(exclude_unset=True)
    if changes.get("project_id") is not None:
        _check_project(session, user, changes["project_id"])
    before, achieved_on = goal.status, goal.achieved_on
    if "status" in changes and changes["status"] != goal.status:
        goal.achieved_on = _local_today(x_local_date) if changes["status"] == "achieved" else None
    goal.sqlmodel_update(changes)
    if goal.status != before:
        goal_history.status_changed(session, goal, before, achieved_on)
    goal.updated_at = utcnow()
    session.add(goal)
    session.commit()
    session.refresh(goal)
    return _read(session, goal)


@goals_api.delete("/goals/{goal_id}", status_code=204)
def delete_goal(
    goal_id: int,
    keep_steps: bool = False,
    session: Session = Depends(get_session),
    user: User = Depends(require_auth),
):
    """Deletes the goal, its entries and its steps (or, with keep_steps, moves the steps to the inbox)."""
    goal = _get(session, user, goal_id)
    for task in session.exec(select(Task).where(Task.goal_id == goal.id)):
        if keep_steps:
            task.goal_id = None
            task.updated_at = utcnow()
            session.add(task)
        else:
            session.delete(task)
    for entry in session.exec(select(GoalEntry).where(GoalEntry.goal_id == goal.id)):
        session.delete(entry)
    goal_history.forget(session, goal)
    session.delete(goal)
    session.commit()
    return Response(status_code=204)


# ---------- History and undo ----------

@goals_api.get("/goals/{goal_id}/history", response_model=list[GoalEventRead])
def goal_history_list(goal_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """What happened to the goal, newest first, and which of it can be undone."""
    return goal_history.history(session, _get(session, user, goal_id))


@goals_api.post("/goals/{goal_id}/history/{event_id}/undo", response_model=GoalRead)
def undo_event(goal_id: int, event_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    goal = _get(session, user, goal_id)
    goal_history.undo(session, goal, event_id)
    return _save(session, goal)


@goals_api.post("/goals/{goal_id}/reset", response_model=GoalRead)
def reset_goal(goal_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Back to the start: steps unticked, amounts removed, not achieved. Can be undone from the history."""
    goal = _get(session, user, goal_id)
    goal_history.reset(session, goal)
    return _save(session, goal)


# ---------- Amounts for "number" goals ----------

@goals_api.get("/goals/{goal_id}/entries", response_model=list[GoalEntryRead])
def list_entries(goal_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    goal = _get(session, user, goal_id)
    return session.exec(
        select(GoalEntry).where(GoalEntry.goal_id == goal.id)
        .order_by(col(GoalEntry.day).desc(), col(GoalEntry.id).desc()).limit(500)
    ).all()


@goals_api.post("/goals/{goal_id}/entries", response_model=GoalRead, status_code=201)
def add_entry(
    goal_id: int,
    body: GoalEntryCreate,
    session: Session = Depends(get_session),
    user: User = Depends(require_auth),
    x_local_date: str | None = LocalDate,
):
    goal = _get(session, user, goal_id)
    if body.amount == 0:
        raise HTTPException(422, tr("Add an amount other than 0"))
    entry = GoalEntry(
        user_id=user.id, goal_id=goal.id, amount=body.amount,
        day=body.day or _local_today(x_local_date), note=body.note,
    )
    session.add(entry)
    session.flush()
    goal_history.amount_added(session, goal, entry)
    goal.updated_at = utcnow()
    session.add(goal)
    session.commit()
    session.refresh(goal)
    return _read(session, goal)


@goals_api.delete("/goals/{goal_id}/entries/{entry_id}", response_model=GoalRead)
def delete_entry(goal_id: int, entry_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    goal = _get(session, user, goal_id)
    entry = session.get(GoalEntry, entry_id)
    if entry is None or entry.goal_id != goal.id:
        raise HTTPException(404, tr("Entry not found"))
    goal_history.remove_amount(session, goal, entry)
    session.commit()
    session.refresh(goal)
    return _read(session, goal)
