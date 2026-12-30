from datetime import date, timedelta

from fastapi import APIRouter, Depends, Header, HTTPException, Query, Response, status
from sqlalchemy import delete, func
from sqlmodel import Session, SQLModel, col, select

from .auth import authenticate, new_token, require_auth, require_token
from .db import get_session
from .i18n import tr
from .models import (
    AuthToken,
    User,
    Label,
    LabelCreate,
    LabelRead,
    LabelUpdate,
    LoginRequest,
    LoginResponse,
    Project,
    ProjectCreate,
    ProjectRead,
    ProjectUpdate,
    PushSubscribe,
    PushSubscription,
    PushUnsubscribe,
    Task,
    TaskCreate,
    TaskLabel,
    TaskRead,
    TaskUpdate,
    as_utc,
    utcnow,
)
from .recurrence import next_due, per_week
from . import goal_history, push

public = APIRouter(prefix="/api")
api = APIRouter(prefix="/api", dependencies=[Depends(require_auth)])


# ---------- Auth ----------

@public.post("/login", response_model=LoginResponse)
def login(body: LoginRequest, session: Session = Depends(get_session)):
    user = authenticate(session, body.username, body.password)
    if user is None:
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, tr("Wrong user name or password"))
    return LoginResponse(token=new_token(session, user))


@public.get("/health")
def health():
    return {"ok": True}


@api.post("/logout", status_code=204)
def logout(token: AuthToken = Depends(require_token), session: Session = Depends(get_session)):
    row = session.get(AuthToken, token.token)
    if row:
        session.delete(row)
        session.commit()
    return Response(status_code=204)


# ---------- Projects ----------

def _project_read(session: Session, project: Project) -> ProjectRead:
    total, done = session.exec(
        select(func.count(Task.id), func.coalesce(func.sum(Task.done), 0)).where(
            Task.project_id == project.id, Task.parent_id == None  # noqa: E711
        )
    ).one()
    return ProjectRead(**project.model_dump(), task_count=total, done_count=int(done))


def outside_project(user_id: int):
    """Where clause: tasks that may show outside their project (Today, Week, Calendar).

    Tasks of a project set to "only in the project" are left out.
    """
    hidden = select(Project.id).where(Project.user_id == user_id, Project.show_tasks == "project")
    return (Task.project_id == None) | col(Task.project_id).not_in(hidden)  # noqa: E711


def in_inbox(user_id: int):
    """Where clause for the Inbox: top-level tasks with no date, goal or gathering, and no
    project unless that project asks for its undated tasks to show in the Inbox."""
    everywhere = select(Project.id).where(Project.user_id == user_id, Project.show_tasks == "everywhere")
    return (
        (Task.due_date == None)  # noqa: E711
        & (Task.parent_id == None)  # noqa: E711
        & (Task.goal_id == None)  # noqa: E711
        & (Task.gathering_id == None)  # noqa: E711
        & ((Task.project_id == None) | col(Task.project_id).in_(everywhere))  # noqa: E711
    )


@api.get("/projects", response_model=list[ProjectRead])
def list_projects(include_archived: bool = False, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    q = select(Project).where(Project.user_id == user.id).order_by(col(Project.created_at))
    if not include_archived:
        q = q.where(Project.archived == False)  # noqa: E712
    return [_project_read(session, p) for p in session.exec(q)]


@api.post("/projects", response_model=ProjectRead, status_code=201)
def create_project(body: ProjectCreate, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    project = Project.model_validate(body, update={"user_id": user.id})
    session.add(project)
    session.commit()
    session.refresh(project)
    return _project_read(session, project)


def _get_project(session: Session, user: User, project_id: int) -> Project:
    project = session.get(Project, project_id)
    if project is None or project.user_id != user.id:
        raise HTTPException(404, tr("Project not found"))
    return project


@api.get("/projects/{project_id}", response_model=ProjectRead)
def get_project(project_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    return _project_read(session, _get_project(session, user, project_id))


@api.patch("/projects/{project_id}", response_model=ProjectRead)
def update_project(project_id: int, body: ProjectUpdate, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    project = _get_project(session, user, project_id)
    project.sqlmodel_update(body.model_dump(exclude_unset=True))
    if project.deadline is None:
        project.deadline_time = None
    project.updated_at = utcnow()
    session.add(project)
    session.commit()
    session.refresh(project)
    return _project_read(session, project)


@api.delete("/projects/{project_id}", status_code=204)
def delete_project(project_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Deletes the project. Its tasks are kept and move back to the inbox."""
    from .project_extras import forget_extras

    project = _get_project(session, user, project_id)
    files = forget_extras(session, project_id=project_id)
    for task in session.exec(select(Task).where(Task.project_id == project_id)):
        task.project_id = None
        task.updated_at = utcnow()
        session.add(task)
    session.delete(project)
    session.commit()
    for path in files:
        path.unlink(missing_ok=True)
    return Response(status_code=204)


# ---------- Labels ----------

@api.get("/labels", response_model=list[LabelRead])
def list_labels(session: Session = Depends(get_session), user: User = Depends(require_auth)):
    return session.exec(select(Label).where(Label.user_id == user.id).order_by(func.lower(Label.name))).all()


@api.post("/labels", response_model=LabelRead, status_code=201)
def create_label(body: LabelCreate, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    label = Label.model_validate(body, update={"user_id": user.id})
    session.add(label)
    session.commit()
    session.refresh(label)
    return label


def _get_label(session: Session, user: User, label_id: int) -> Label:
    label = session.get(Label, label_id)
    if label is None or label.user_id != user.id:
        raise HTTPException(404, tr("Label not found"))
    return label


@api.patch("/labels/{label_id}", response_model=LabelRead)
def update_label(label_id: int, body: LabelUpdate, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    label = _get_label(session, user, label_id)
    label.sqlmodel_update(body.model_dump(exclude_unset=True))
    session.add(label)
    session.commit()
    session.refresh(label)
    return label


@api.delete("/labels/{label_id}", status_code=204)
def delete_label(label_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Deletes the label. Tasks keep everything else."""
    label = _get_label(session, user, label_id)
    session.exec(delete(TaskLabel).where(TaskLabel.label_id == label_id))
    session.delete(label)
    session.commit()
    return Response(status_code=204)


# ---------- Tasks ----------

def _labels_for(session: Session, task_ids: list[int]) -> dict[int, list[int]]:
    out: dict[int, list[int]] = {i: [] for i in task_ids}
    if task_ids:
        rows = session.exec(select(TaskLabel).where(col(TaskLabel.task_id).in_(task_ids)))
        for link in rows:
            out[link.task_id].append(link.label_id)
    return out


def _read(session: Session, tasks: list[Task]) -> list[TaskRead]:
    labels = _labels_for(session, [t.id for t in tasks])
    return [TaskRead(**t.model_dump(), label_ids=sorted(labels[t.id])) for t in tasks]


def _read_one(session: Session, task: Task) -> TaskRead:
    return _read(session, [task])[0]


def _set_labels(session: Session, user: User, task_id: int, label_ids: list[int]) -> None:
    wanted = set(label_ids)
    for label_id in wanted:
        _get_label(session, user, label_id)
    for link in session.exec(select(TaskLabel).where(TaskLabel.task_id == task_id)):
        if link.label_id in wanted:
            wanted.discard(link.label_id)
        else:
            session.delete(link)
    for label_id in wanted:
        session.add(TaskLabel(task_id=task_id, label_id=label_id))


def _local_today(x_local_date: str | None) -> date:
    """The person's own date, sent by the app, so "today" matches their clock."""
    if x_local_date:
        try:
            return date.fromisoformat(x_local_date)
        except ValueError:
            pass
    return date.today()


LocalDate = Header(None, alias="X-Local-Date")


@api.get("/tasks", response_model=list[TaskRead])
def list_tasks(
    session: Session = Depends(get_session),
    user: User = Depends(require_auth),
    inbox: bool = Query(False, description="Only Inbox tasks: no date, and no project unless it shows its tasks everywhere"),
    project_id: int | None = None,
    parent_id: int | None = Query(None, description="Only the subtasks of this task"),
    label_id: int | None = None,
    start: date | None = Query(None, description="Due on or after this date"),
    end: date | None = Query(None, description="Due on or before this date"),
    done: bool | None = None,
):
    q = select(Task).where(Task.user_id == user.id)
    if inbox:
        q = q.where(in_inbox(user.id))
    if project_id is not None:
        q = q.where(Task.project_id == project_id)
    if parent_id is not None:
        q = q.where(Task.parent_id == parent_id)
    if label_id is not None:
        q = q.where(col(Task.id).in_(select(TaskLabel.task_id).where(TaskLabel.label_id == label_id)))
    if start is not None:
        q = q.where(Task.due_date >= start)
    if end is not None:
        q = q.where(Task.due_date <= end)
    if done is not None:
        q = q.where(Task.done == done)
    q = q.order_by(
        col(Task.done),
        col(Task.sort_order),
        col(Task.due_time).is_(None),
        col(Task.due_time),
        col(Task.priority).desc(),
        col(Task.id),
    )
    return _read(session, list(session.exec(q).all()))


def _check_goal(session: Session, user: User, goal_id: int | None) -> None:
    if goal_id is None:
        return
    from .models import Goal

    goal = session.get(Goal, goal_id)
    if goal is None or goal.user_id != user.id:
        raise HTTPException(404, tr("Goal not found"))


def _check_gathering(session: Session, user: User, gathering_id: int | None) -> None:
    if gathering_id is None:
        return
    from .gather_routes import can_plan

    if can_plan(session, gathering_id, user) is None:
        raise HTTPException(404, tr("Gathering not found"))


def _check_parent(session: Session, user: User, parent_id: int | None, task_id: int | None = None) -> None:
    if parent_id is None:
        return
    parent = session.get(Task, parent_id)
    if parent is None or parent.user_id != user.id:
        raise HTTPException(404, tr("Parent task not found"))
    if parent.parent_id is not None or parent_id == task_id:
        raise HTTPException(422, tr("Subtasks can't have their own subtasks"))


@api.post("/tasks", response_model=TaskRead, status_code=201)
def create_task(body: TaskCreate, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    if body.project_id is not None:
        _get_project(session, user, body.project_id)
    _check_parent(session, user, body.parent_id)
    _check_goal(session, user, body.goal_id)
    _check_gathering(session, user, body.gathering_id)
    data = body.model_dump(exclude={"label_ids"})
    data["user_id"] = user.id
    data["remind_at"] = as_utc(data.get("remind_at"))
    task = Task.model_validate(data)
    session.add(task)
    session.flush()
    _set_labels(session, user, task.id, body.label_ids)
    session.commit()
    session.refresh(task)
    return _read_one(session, task)


class Reorder(SQLModel):
    ids: list[int]


@api.post("/tasks/reorder", response_model=list[TaskRead])
def reorder_tasks(body: Reorder, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Put tasks in this order (top first). Only tasks whose place changes are touched."""
    tasks = {t.id: t for t in session.exec(select(Task).where(Task.user_id == user.id, col(Task.id).in_(body.ids)))}
    if len(tasks) != len(set(body.ids)):
        raise HTTPException(404, tr("Task not found"))
    changed = []
    for i, tid in enumerate(body.ids, start=1):
        t = tasks[tid]
        if t.sort_order != i:
            t.sort_order = i
            t.updated_at = utcnow()
            session.add(t)
            changed.append(t)
    session.commit()
    for t in changed:
        session.refresh(t)
    return _read(session, changed)


def _get_task(session: Session, user: User, task_id: int) -> Task:
    task = session.get(Task, task_id)
    if task is None or task.user_id != user.id:
        raise HTTPException(404, tr("Task not found"))
    return task


@api.get("/tasks/{task_id}", response_model=TaskRead)
def get_task(task_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    return _read_one(session, _get_task(session, user, task_id))


def _stop_timer(task: Task) -> None:
    if task.timer_started_at is not None:
        elapsed = (utcnow() - as_utc(task.timer_started_at)).total_seconds()
        task.time_spent_sec += max(0, int(elapsed))
        task.timer_started_at = None
        task.updated_at = utcnow()


def _repeat(session: Session, user: User, task: Task, today: date) -> Task:
    """Make the next copy of a repeating task that was just ticked off."""
    base = task.due_date or today
    week_count = 0
    if task.recurrence == "perweek":
        due, week_count = per_week(task.due_date, task.recur_every, task.week_count, today)
    else:
        due = next_due(base, task.recurrence, task.recur_every, today)
    every = task.recur_every
    if task.plant_id:
        # Plant care counts from the day it was done, with longer gaps in winter.
        from .plant_routes import on_done

        plant_next = on_done(session, task, today)
        if plant_next:
            due, every = plant_next
    nxt = Task.model_validate(
        task.model_dump(
            include={
                "title", "notes", "due_time", "duration_min", "priority", "project_id",
                "sort_order", "recurrence", "recur_every", "user_id", "plant_id", "plant_care", "prep_item_id",
                "goal_id", "gathering_id",
            }
        )
    )
    nxt.due_date = due
    nxt.recur_every = every
    nxt.week_count = week_count
    if task.remind_at is not None:
        nxt.remind_at = as_utc(task.remind_at) + timedelta(days=(due - base).days)
    session.add(nxt)
    session.flush()
    labels = _labels_for(session, [task.id])[task.id]
    _set_labels(session, user, nxt.id, labels)
    for sub in session.exec(select(Task).where(Task.parent_id == task.id).order_by(col(Task.sort_order), col(Task.id))):
        session.add(Task(title=sub.title, notes=sub.notes, parent_id=nxt.id, sort_order=sub.sort_order, user_id=task.user_id))
    # The finished one stays in the history but no longer repeats.
    task.recurrence = None
    return nxt


@api.patch("/tasks/{task_id}", response_model=TaskRead)
def update_task(
    task_id: int,
    body: TaskUpdate,
    session: Session = Depends(get_session),
    x_local_date: str | None = LocalDate,
    user: User = Depends(require_auth),
):
    task = _get_task(session, user, task_id)
    changes = body.model_dump(exclude_unset=True)
    label_ids = changes.pop("label_ids", None)
    if changes.get("project_id") is not None:
        _get_project(session, user, changes["project_id"])
    _check_goal(session, user, changes.get("goal_id"))
    _check_gathering(session, user, changes.get("gathering_id"))
    if "remind_at" in changes:
        changes["remind_at"] = as_utc(changes["remind_at"])
        if changes["remind_at"] != as_utc(task.remind_at):
            task.reminder_sent_at = None
    if "duration_min" in changes:
        task.timer_alerted = False
    was_done = task.done
    finishing = changes.get("done") is True and not was_done
    if "done" in changes and changes["done"] != task.done:
        task.done_at = utcnow() if changes["done"] else None
    from . import plant_routes

    is_round = plant_routes.is_round(task)
    if is_round and changes.get("due_date") and changes["due_date"] != task.due_date:
        # Moving a round moves every plant in it.
        for child in session.exec(select(Task).where(Task.parent_id == task.id, Task.done == False)):  # noqa: E712
            child.due_date = changes["due_date"]
            session.add(child)
    task.sqlmodel_update(changes)
    if task.gathering_id is not None:
        from . import gather_routes

        if "due_date" in changes:
            gather_routes.task_moved(session, task)
        if "done" in changes:
            gather_routes.task_ticked(session, task)
    if task.done != was_done:
        goal_history.task_ticked(session, task)
    if finishing:
        _stop_timer(task)
        if task.recurrence:
            _repeat(session, user, task, _local_today(x_local_date))
        if is_round:
            plant_routes.finish_round(session, user, task, _local_today(x_local_date))
    if label_ids is not None:
        _set_labels(session, user, task.id, label_ids)
    task.updated_at = utcnow()
    session.add(task)
    if task.plant_id or is_round:
        plant_routes.regroup(session, user)
    session.commit()
    session.refresh(task)
    return _read_one(session, task)


@api.post("/tasks/{task_id}/to-project", response_model=ProjectRead, status_code=201)
def task_to_project(task_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Turn a task into a project: its subtasks become the project's tasks, its notes a "Notes" task."""
    task = _get_task(session, user, task_id)
    if task.parent_id is not None:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, tr("A subtask can't become a project"))
    project = Project(name=task.title[:200], user_id=user.id, deadline=task.due_date)
    session.add(project)
    session.flush()
    for sub in session.exec(select(Task).where(Task.parent_id == task.id, Task.user_id == user.id)).all():
        sub.parent_id = None
        sub.project_id = project.id
        sub.updated_at = utcnow()
        session.add(sub)
    if task.notes.strip():
        session.add(Task(title=tr("Notes"), notes=task.notes, project_id=project.id, user_id=user.id))
    session.flush()
    session.delete(task)
    session.commit()
    session.refresh(project)
    return _project_read(session, project)


@api.delete("/tasks/{task_id}", status_code=204)
def delete_task(task_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    task = _get_task(session, user, task_id)
    if task.plant_care and task.plant_care.startswith("round-"):
        # Deleting a round keeps the plants' own care tasks.
        for child in session.exec(select(Task).where(Task.parent_id == task_id)):
            child.parent_id = None
            child.updated_at = utcnow()
            session.add(child)
        session.flush()
    if task.gathering_id is not None:
        from . import gather_routes

        gather_routes.task_gone(session, task_id)
    goal_history.task_gone(session, task_id)
    ids = [task_id, *session.exec(select(Task.id).where(Task.parent_id == task_id))]
    session.exec(delete(TaskLabel).where(col(TaskLabel.task_id).in_(ids)))
    session.exec(delete(Task).where(Task.parent_id == task_id))
    session.delete(task)
    session.commit()
    return Response(status_code=204)


# ---------- Timers ----------

@api.post("/tasks/{task_id}/timer/start", response_model=list[TaskRead])
def start_timer(task_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Start the timer on a task. Only one timer runs at a time, so any other one stops.

    Returns every task that changed.
    """
    task = _get_task(session, user, task_id)
    changed = []
    for other in session.exec(select(Task).where(Task.user_id == user.id, Task.timer_started_at != None, Task.id != task_id)):  # noqa: E711
        _stop_timer(other)
        session.add(other)
        changed.append(other)
    if task.timer_started_at is None:
        task.timer_started_at = utcnow()
        task.timer_alerted = False
        task.updated_at = utcnow()
        session.add(task)
    changed.append(task)
    session.commit()
    for t in changed:
        session.refresh(t)
    return _read(session, changed)


@api.post("/tasks/{task_id}/timer/stop", response_model=TaskRead)
def stop_timer(task_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    task = _get_task(session, user, task_id)
    _stop_timer(task)
    session.add(task)
    session.commit()
    session.refresh(task)
    return _read_one(session, task)


# ---------- Push notifications (reminders) ----------

@api.get("/push/key")
def push_key():
    """The server's public key, which the browser needs to subscribe."""
    return {"key": push.public_key()}


@api.post("/push/subscribe", status_code=204)
def push_subscribe(body: PushSubscribe, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    sub = session.get(PushSubscription, body.endpoint) or PushSubscription(
        endpoint=body.endpoint, p256dh=body.keys.p256dh, auth=body.keys.auth
    )
    sub.p256dh, sub.auth = body.keys.p256dh, body.keys.auth
    # A device gets the reminders of whoever is logged in on it.
    sub.user_id = user.id
    session.add(sub)
    session.commit()
    return Response(status_code=204)


@api.post("/push/unsubscribe", status_code=204)
def push_unsubscribe(body: PushUnsubscribe, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    sub = session.get(PushSubscription, body.endpoint)
    if sub and sub.user_id == user.id:
        session.delete(sub)
        session.commit()
    return Response(status_code=204)


@api.post("/push/test", status_code=204)
def push_test(body: PushUnsubscribe, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Send a test notification to one device."""
    sub = session.get(PushSubscription, body.endpoint)
    if sub is None or sub.user_id != user.id:
        raise HTTPException(404, tr("This device isn't signed up for notifications"))
    if not push.send(session, sub, {"title": "TUDU", "body": tr("Notifications are working on this device.")}):
        raise HTTPException(502, tr("The notification couldn't be delivered"))
    return Response(status_code=204)
