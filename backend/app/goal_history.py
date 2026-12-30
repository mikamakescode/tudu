"""What happened to a goal, and how to undo it.

Every tick, amount and change of status is written down as a GoalEvent. Undoing
one puts things back the way they were and marks the event as undone, so the
list stays an honest record.
"""

import json
from datetime import datetime, time, timezone

from fastapi import HTTPException
from sqlmodel import Session, col, delete, select, update

from .i18n import tr
from .models import Goal, GoalEntry, GoalEvent, GoalEventRead, Task, as_utc, utcnow

TICKS = ("ticked", "unticked")
STATUSES = ("achieved", "dropped", "resumed", "reset")


def _amount(goal: Goal, amount: float) -> str:
    number = f"{amount:.2f}".rstrip("0").rstrip(".")
    return f"{number} {goal.unit}".strip()


def log(session: Session, goal: Goal, kind: str, text: str, **more) -> GoalEvent:
    event = GoalEvent(user_id=goal.user_id, goal_id=goal.id, kind=kind, text=text, **more)
    session.add(event)
    return event


# ---------- Steps ----------

def linked(goal: Goal):
    """Where clause: tasks that count as steps of this goal."""
    own = Task.goal_id == goal.id
    return own | (Task.project_id == goal.project_id) if goal.project_id is not None else own


def _is_step(goal: Goal, task: Task | None) -> bool:
    return (
        task is not None
        and task.user_id == goal.user_id
        and (task.goal_id == goal.id or (goal.project_id is not None and task.project_id == goal.project_id))
    )


def _set_done(session: Session, task: Task, done: bool, at: datetime | None = None) -> None:
    task.done = done
    task.done_at = (at or utcnow()) if done else None
    task.updated_at = utcnow()
    session.add(task)
    if task.gathering_id is not None:
        from . import gather_routes

        gather_routes.task_ticked(session, task)


def task_ticked(session: Session, task: Task) -> None:
    """A task was ticked off or opened again: note it on the goals it counts towards."""
    if task.parent_id is not None or (task.goal_id is None and task.project_id is None):
        return
    mine = Goal.id == task.goal_id
    if task.project_id is not None:
        mine = mine | (Goal.project_id == task.project_id)
    for goal in session.exec(select(Goal).where(Goal.user_id == task.user_id, mine)).all():
        if task.done:
            log(session, goal, "ticked", tr("Ticked off “{title}”", title=task.title), task_id=task.id)
        else:
            log(session, goal, "unticked", tr("Unticked “{title}”", title=task.title), task_id=task.id)


def task_gone(session: Session, task_id: int) -> None:
    """SQLite can hand out a deleted task's id again, so let go of it."""
    session.exec(update(GoalEvent).where(col(GoalEvent.task_id) == task_id).values(task_id=None))


# ---------- Amounts ----------

def amount_added(session: Session, goal: Goal, entry: GoalEntry) -> None:
    note = f" ({entry.note})" if entry.note else ""
    log(session, goal, "amount", tr("Added {goal}{note}", goal=_amount(goal, entry.amount), note=note), entry_id=entry.id)


def _drop_entry(session: Session, entry: GoalEntry) -> dict:
    """Delete an amount; returns what's needed to put it back."""
    event = session.exec(select(GoalEvent).where(GoalEvent.entry_id == entry.id)).first()
    if event is not None:
        event.entry_id = None
        session.add(event)
    kept = {"day": entry.day.isoformat(), "amount": entry.amount, "note": entry.note, "event": event.id if event else None}
    session.delete(entry)
    return kept


def _put_entry_back(session: Session, goal: Goal, kept: dict) -> None:
    entry = GoalEntry(
        user_id=goal.user_id, goal_id=goal.id, day=datetime.fromisoformat(kept["day"]).date(),
        amount=kept["amount"], note=kept["note"],
    )
    session.add(entry)
    session.flush()
    event = session.get(GoalEvent, kept["event"]) if kept["event"] else None
    if event is not None and event.goal_id == goal.id:
        event.entry_id = entry.id
        session.add(event)


def remove_amount(session: Session, goal: Goal, entry: GoalEntry) -> None:
    text = tr("Removed {goal}", goal=_amount(goal, entry.amount))
    log(session, goal, "amount_removed", text, data_json=json.dumps(_drop_entry(session, entry)))


# ---------- Status ----------

def status_changed(session: Session, goal: Goal, before: str, achieved_on) -> None:
    kind = {"achieved": "achieved", "dropped": "dropped"}.get(goal.status, "resumed")
    text = {
        "achieved": tr("Goal achieved"),
        "dropped": tr("Set aside"),
        "resumed": tr("Undid “Achieved”") if before == "achieved" else tr("Started working on it again"),
    }[kind]
    data = {"status": before, "achieved_on": achieved_on.isoformat() if achieved_on else None}
    log(session, goal, kind, text, data_json=json.dumps(data))


def _put_status_back(goal: Goal, data: dict) -> None:
    goal.status = data["status"]
    goal.achieved_on = datetime.fromisoformat(data["achieved_on"]).date() if data["achieved_on"] else None


def reset(session: Session, goal: Goal) -> None:
    """Start over: every step unticked, every amount removed, and no longer achieved or set aside."""
    steps = session.exec(select(Task).where(Task.user_id == goal.user_id, Task.parent_id == None, linked(goal))).all()  # noqa: E711
    repeating = {t.title for t in steps if not t.done and t.recurrence}
    unticked, let_go = [], []

    def untick(task: Task) -> None:
        unticked.append({"id": task.id, "made": as_utc(task.created_at).isoformat(), "at": as_utc(task.done_at or utcnow()).isoformat()})
        _set_done(session, task, False)

    for task in steps:
        if task.done and task.title in repeating:
            # An earlier round of a repeating step, whose next round is already there:
            # opening it again would double the step, so it just stops counting.
            if task.goal_id == goal.id:
                let_go.append({"id": task.id, "made": as_utc(task.created_at).isoformat()})
                task.goal_id = None
                task.updated_at = utcnow()
                session.add(task)
            continue
        if task.done:
            untick(task)
        for sub in session.exec(select(Task).where(Task.parent_id == task.id, Task.done == True)).all():  # noqa: E712
            untick(sub)
    entries = [_drop_entry(session, e) for e in session.exec(select(GoalEntry).where(GoalEntry.goal_id == goal.id)).all()]
    data = {
        "status": goal.status,
        "achieved_on": goal.achieved_on.isoformat() if goal.achieved_on else None,
        "unticked": unticked, "let_go": let_go, "entries": entries,
    }
    goal.status, goal.achieved_on = "active", None
    log(session, goal, "reset", tr("Reset the goal"), data_json=json.dumps(data))


def _undo_reset(session: Session, goal: Goal, data: dict) -> None:
    def find(kept: dict) -> Task | None:
        task = session.get(Task, kept["id"])
        same = task is not None and task.user_id == goal.user_id and as_utc(task.created_at).isoformat() == kept["made"]
        return task if same else None

    for kept in data["unticked"]:
        task = find(kept)
        if task is not None and not task.done:
            _set_done(session, task, True, datetime.fromisoformat(kept["at"]))
    for kept in data["let_go"]:
        task = find(kept)
        if task is not None and task.goal_id is None:
            task.goal_id = goal.id
            task.updated_at = utcnow()
            session.add(task)
    for kept in data["entries"]:
        _put_entry_back(session, goal, kept)


# ---------- The list, and undoing from it ----------

def _events(session: Session, goal: Goal) -> list[GoalEvent]:
    return list(session.exec(
        select(GoalEvent).where(GoalEvent.goal_id == goal.id).order_by(col(GoalEvent.at).desc(), col(GoalEvent.id).desc())
    ).all())


def _undoable(session: Session, goal: Goal, events: list[GoalEvent]) -> set[int]:
    """Only the newest thing that happened to each step, and to the goal's status, can be undone."""
    can: set[int] = set()
    seen_tasks: set[int] = set()
    seen_status = False
    for e in events:
        if e.undone_at is not None:
            continue
        if e.kind in TICKS and e.task_id is not None and e.task_id not in seen_tasks:
            seen_tasks.add(e.task_id)
            task = session.get(Task, e.task_id)
            if _is_step(goal, task) and task.done == (e.kind == "ticked"):
                can.add(e.id)
        elif e.kind in STATUSES:
            now = {"achieved": "achieved", "dropped": "dropped"}.get(e.kind, "active")
            if e.kind == "reset" or (not seen_status and goal.status == now):
                can.add(e.id)
            seen_status = True
        elif e.kind == "amount" and e.entry_id is not None:
            can.add(e.id)
        elif e.kind == "amount_removed":
            can.add(e.id)
    return can


def history(session: Session, goal: Goal, limit: int = 300) -> list[GoalEventRead]:
    events = _events(session, goal)
    can = _undoable(session, goal, events)
    return [
        GoalEventRead(id=e.id, kind=e.kind, text=e.text, at=e.at, undone=e.undone_at is not None, can_undo=e.id in can)
        for e in events[:limit]
    ]


def undo(session: Session, goal: Goal, event_id: int) -> None:
    events = _events(session, goal)
    event = next((e for e in events if e.id == event_id), None)
    if event is None:
        raise HTTPException(404, tr("Not in this goal's history"))
    if event.id not in _undoable(session, goal, events):
        raise HTTPException(409, tr("This can't be undone any more"))
    data = json.loads(event.data_json) if event.data_json else {}
    if event.kind in TICKS:
        _set_done(session, session.get(Task, event.task_id), event.kind == "unticked")
    elif event.kind == "amount":
        _drop_entry(session, session.get(GoalEntry, event.entry_id))
    elif event.kind == "amount_removed":
        _put_entry_back(session, goal, data)
    else:
        if event.kind == "reset":
            _undo_reset(session, goal, data)
        # Leave the status alone if it was changed again after a reset.
        newest = next(e for e in events if e.kind in STATUSES and e.undone_at is None)
        if newest.id == event.id:
            _put_status_back(goal, data)
    event.undone_at = utcnow()
    session.add(event)


def seed(session: Session) -> None:
    """Goals from before there was a history: write down what is already known about them."""
    known = select(GoalEvent.goal_id).where(GoalEvent.kind == "created")
    for goal in session.exec(select(Goal).where(col(Goal.id).not_in(known))).all():
        log(session, goal, "created", tr("Goal started"), at=goal.created_at)
        for task in session.exec(select(Task).where(Task.user_id == goal.user_id, Task.parent_id == None, Task.done == True, linked(goal))).all():  # noqa: E711, E712
            log(session, goal, "ticked", tr("Ticked off “{title}”", title=task.title), task_id=task.id, at=task.done_at or task.updated_at)
        for entry in session.exec(select(GoalEntry).where(GoalEntry.goal_id == goal.id)).all():
            log(session, goal, "amount", tr("Added {goal}{n}", goal=_amount(goal, entry.amount), n=f' ({entry.note})' if entry.note else ''), entry_id=entry.id, at=entry.created_at)
        if goal.status == "achieved":
            at = as_utc(goal.updated_at)
            if goal.achieved_on and at.date() != goal.achieved_on:
                at = datetime.combine(goal.achieved_on, time(12), timezone.utc)
            log(session, goal, "achieved", tr(tr("Goal achieved")), at=at, data_json=json.dumps({"status": "active", "achieved_on": None}))
        elif goal.status == "dropped":
            log(session, goal, "dropped", tr(tr("Set aside")), at=goal.updated_at, data_json=json.dumps({"status": "active", "achieved_on": None}))
    session.commit()


def forget(session: Session, goal: Goal) -> None:
    session.exec(delete(GoalEvent).where(col(GoalEvent.goal_id) == goal.id))
