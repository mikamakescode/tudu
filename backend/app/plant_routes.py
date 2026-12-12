"""The /api/plants endpoints: plants, their care plans, photos and care log."""

import json
from datetime import date, timedelta

from fastapi import APIRouter, Depends, HTTPException, Request, Response
from fastapi.responses import FileResponse
from sqlalchemy import delete
from sqlmodel import Session, col, select

from . import plants as care
from .auth import require_auth
from .config import settings
from .db import get_session
from .models import (
    Plant,
    PlantCreate,
    PlantLog,
    PlantLogCreate,
    PlantLogRead,
    PlantNext,
    PlantRead,
    PlantUpdate,
    PlanChoice,
    Project,
    Task,
    TaskRead,
    TaskSnooze,
    User,
    utcnow,
)
from . import routes

plants_api = APIRouter(prefix="/api", dependencies=[Depends(require_auth)])

PHOTO_TYPES = {"image/jpeg": "jpg", "image/png": "png", "image/webp": "webp"}
MAX_PHOTO = 8 * 1024 * 1024
PLANTS_GREEN = "#4f8a4b"


# ---------- Helpers ----------

def _care(plant: Plant) -> dict | None:
    if not plant.care_json:
        return None
    try:
        return json.loads(plant.care_json)
    except ValueError:
        return None


def _photo_path(plant: Plant):
    return settings.data_dir / "plants" / f"{plant.user_id}-{plant.id}.img"


def _read(session: Session, plant: Plant) -> PlantRead:
    open_tasks = session.exec(
        select(Task).where(Task.plant_id == plant.id, Task.user_id == plant.user_id, Task.done == False)  # noqa: E712
        .order_by(col(Task.due_date))
    ).all()
    nxt, seen = [], set()
    for t in open_tasks:
        if t.plant_care and t.plant_care not in seen:
            seen.add(t.plant_care)
            nxt.append(PlantNext(kind=t.plant_care, task_id=t.id, due_date=t.due_date))
    nxt.sort(key=lambda n: care.CARE_KINDS.index(n.kind) if n.kind in care.CARE_KINDS else 99)
    last = session.exec(
        select(PlantLog.day).where(PlantLog.plant_id == plant.id, PlantLog.kind == "water")
        .order_by(col(PlantLog.day).desc()).limit(1)
    ).first()
    return PlantRead(
        **plant.model_dump(exclude={"care_json"}),
        care=_care(plant),
        has_photo=plant.photo_version > 0,
        next=nxt,
        last_watered=last,
    )


def _get(session: Session, user: User, plant_id: int) -> Plant:
    plant = session.get(Plant, plant_id)
    if plant is None or plant.user_id != user.id:
        raise HTTPException(404, "Plant not found")
    return plant


def _plants_project(session: Session, user: User, plant: Plant) -> int:
    """The person's "Plants" project, made the first time it's needed."""
    if plant.project_id:
        p = session.get(Project, plant.project_id)
        if p and p.user_id == user.id and not p.archived:
            return p.id
    for p in session.exec(select(Project).where(Project.user_id == user.id, Project.archived == False)):  # noqa: E712
        if p.name.strip().lower() == "plants":
            return p.id
    p = Project(name="Plants", color=PLANTS_GREEN, user_id=user.id)
    session.add(p)
    session.flush()
    return p.id


def _title(kind: str, plant: Plant) -> str:
    return f"{care.VERBS.get(kind, kind.title())} {plant.name}"


def _clear_tasks(session: Session, plant: Plant) -> None:
    """Remove the plant's open care tasks. Finished ones stay as history."""
    for t in session.exec(select(Task).where(Task.plant_id == plant.id, Task.user_id == plant.user_id, Task.done == False)):  # noqa: E712
        session.delete(t)


def schedule(session: Session, user: User, plant: Plant, plan: str, today: date) -> None:
    """Put the chosen plan on the calendar: one repeating task per kind of care."""
    data = _care(plant)
    if not data:
        raise HTTPException(409, "This plant has no care plan yet")
    _clear_tasks(session, plant)
    plant.plan = plan
    plant.project_id = _plants_project(session, user, plant)
    for t in data["plans"][plan]["tasks"]:
        due = care.first_due(t, today)
        session.add(Task(
            title=_title(t["kind"], plant),
            notes=t.get("how", ""),
            due_date=due,
            project_id=plant.project_id,
            recurrence="daily",
            recur_every=care.interval(t, due),
            plant_id=plant.id,
            plant_care=t["kind"],
            user_id=user.id,
        ))
    plant.updated_at = utcnow()
    session.add(plant)


def plan_task(session: Session, task: Task) -> dict | None:
    """The care plan entry behind a plant task, or None."""
    plant = session.get(Plant, task.plant_id) if task.plant_id else None
    if plant is None or not plant.plan:
        return None
    data = _care(plant)
    if not data:
        return None
    for t in data["plans"].get(plant.plan, {}).get("tasks", []):
        if t["kind"] == task.plant_care:
            return t
    return None


def on_done(session: Session, task: Task, today: date) -> tuple[date, int] | None:
    """A plant task was ticked off: log it, and say when it's next due.

    Care is counted from the day it was really done, and the gap follows the season.
    """
    session.add(PlantLog(user_id=task.user_id, plant_id=task.plant_id, kind=task.plant_care or "check", day=today))
    t = plan_task(session, task)
    if t is None:
        return None
    due = care.next_due(t, today)
    return due, care.interval(t, due)


# ---------- Plants ----------

@plants_api.get("/plants/ai")
async def ai_status():
    """Whether an AI server is set up for care advice and identifying photos."""
    model = ""
    if care.ai_configured():
        try:
            model = await care.model_name()
        except care.AIError:
            model = "your AI"
    return {
        "configured": care.ai_configured(),
        "model": model,
        "winter_months": settings.plant_winter_months,
    }


@plants_api.get("/plants", response_model=list[PlantRead])
def list_plants(include_archived: bool = False, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    q = select(Plant).where(Plant.user_id == user.id)
    if not include_archived:
        q = q.where(Plant.archived == False)  # noqa: E712
    return [_read(session, p) for p in session.exec(q.order_by(col(Plant.room), col(Plant.name)))]


@plants_api.post("/plants", response_model=PlantRead, status_code=201)
def create_plant(body: PlantCreate, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    plant = Plant.model_validate(body, update={"user_id": user.id})
    if plant.acquired_on is None:
        plant.acquired_on = date.today()
    session.add(plant)
    session.commit()
    session.refresh(plant)
    return _read(session, plant)


@plants_api.get("/plants/{plant_id}", response_model=PlantRead)
def get_plant(plant_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    return _read(session, _get(session, user, plant_id))


@plants_api.patch("/plants/{plant_id}", response_model=PlantRead)
def update_plant(plant_id: int, body: PlantUpdate, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    plant = _get(session, user, plant_id)
    changes = body.model_dump(exclude_unset=True)
    renamed = "name" in changes and changes["name"] != plant.name
    plant.sqlmodel_update(changes)
    plant.updated_at = utcnow()
    if changes.get("archived"):
        # A plant that's gone needs no more care.
        _clear_tasks(session, plant)
        plant.plan = ""
    elif renamed:
        for t in session.exec(select(Task).where(Task.plant_id == plant.id, Task.done == False)):  # noqa: E712
            t.title = _title(t.plant_care or "check", plant)
            t.updated_at = utcnow()
            session.add(t)
    session.add(plant)
    session.commit()
    session.refresh(plant)
    return _read(session, plant)


@plants_api.delete("/plants/{plant_id}", status_code=204)
def delete_plant(plant_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Delete a plant, its care log and its open care tasks. Finished tasks stay."""
    plant = _get(session, user, plant_id)
    _clear_tasks(session, plant)
    for t in session.exec(select(Task).where(Task.plant_id == plant.id)):
        t.plant_id = None
        session.add(t)
    session.exec(delete(PlantLog).where(PlantLog.plant_id == plant.id))
    _photo_path(plant).unlink(missing_ok=True)
    session.delete(plant)
    session.commit()
    return Response(status_code=204)


# ---------- Care plans ----------

@plants_api.post("/plants/{plant_id}/care", response_model=PlantRead)
async def make_care(
    plant_id: int,
    basic: bool = False,
    session: Session = Depends(get_session),
    user: User = Depends(require_auth),
    x_local_date: str | None = routes.LocalDate,
):
    """Write (or rewrite) both care plans, with the AI if there is one.

    If a plan is already on the calendar, it's rescheduled with the new advice.
    """
    plant = _get(session, user, plant_id)
    if basic or not care.ai_configured():
        data = care.basic_care(plant.light, plant.pot_cm)
    else:
        try:
            data = await care.ai_care(plant)
        except care.AIError as e:
            raise HTTPException(502, str(e))
    plant.care_json = json.dumps(data)
    if not plant.species and data.get("species"):
        plant.species = data["species"]
    if plant.plan:
        schedule(session, user, plant, plant.plan, routes._local_today(x_local_date))
    plant.updated_at = utcnow()
    session.add(plant)
    session.commit()
    session.refresh(plant)
    return _read(session, plant)


@plants_api.put("/plants/{plant_id}/care", response_model=PlantRead)
def edit_care(
    plant_id: int,
    body: dict,
    session: Session = Depends(get_session),
    user: User = Depends(require_auth),
    x_local_date: str | None = routes.LocalDate,
):
    """Save a care plan the person changed (for example how often to water)."""
    plant = _get(session, user, plant_id)
    old = _care(plant) or {}
    try:
        data = care.clean_care(body, old.get("source", "edited"), old.get("model", ""))
    except care.AIError as e:
        raise HTTPException(422, str(e))
    plant.care_json = json.dumps(data)
    if plant.plan:
        schedule(session, user, plant, plant.plan, routes._local_today(x_local_date))
    session.add(plant)
    session.commit()
    session.refresh(plant)
    return _read(session, plant)


@plants_api.post("/plants/{plant_id}/plan", response_model=PlantRead)
def choose_plan(
    plant_id: int,
    body: PlanChoice,
    session: Session = Depends(get_session),
    user: User = Depends(require_auth),
    x_local_date: str | None = routes.LocalDate,
):
    """Put the Best or Good enough plan on the calendar, replacing the other one."""
    plant = _get(session, user, plant_id)
    schedule(session, user, plant, body.plan, routes._local_today(x_local_date))
    session.commit()
    session.refresh(plant)
    return _read(session, plant)


@plants_api.delete("/plants/{plant_id}/plan", response_model=PlantRead)
def stop_plan(plant_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Take the plant's care tasks off the calendar."""
    plant = _get(session, user, plant_id)
    _clear_tasks(session, plant)
    plant.plan = ""
    session.add(plant)
    session.commit()
    session.refresh(plant)
    return _read(session, plant)


# ---------- Photos ----------

async def _photo_body(request: Request) -> tuple[bytes, str]:
    mime = request.headers.get("content-type", "").split(";")[0].strip().lower()
    if mime not in PHOTO_TYPES:
        raise HTTPException(415, "Send a JPEG, PNG or WebP picture")
    data = await request.body()
    if not data:
        raise HTTPException(422, "The picture is empty")
    if len(data) > MAX_PHOTO:
        raise HTTPException(413, "The picture is too big (8 MB at most)")
    return data, mime


@plants_api.put("/plants/{plant_id}/photo", response_model=PlantRead)
async def put_photo(plant_id: int, request: Request, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Upload the plant's photo: the picture itself as the body, with its Content-Type."""
    plant = _get(session, user, plant_id)
    data, mime = await _photo_body(request)
    path = _photo_path(plant)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)
    path.with_suffix(".type").write_text(mime)
    plant.photo_version += 1
    plant.updated_at = utcnow()
    session.add(plant)
    session.commit()
    session.refresh(plant)
    return _read(session, plant)


@plants_api.get("/plants/{plant_id}/photo")
def get_photo(plant_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    plant = _get(session, user, plant_id)
    path = _photo_path(plant)
    if not path.is_file():
        raise HTTPException(404, "No photo")
    kind = path.with_suffix(".type")
    mime = kind.read_text() if kind.is_file() else "image/jpeg"
    return FileResponse(path, media_type=mime, headers={"Cache-Control": "private, max-age=31536000"})


@plants_api.post("/plants/identify")
async def identify(request: Request):
    """Guess the species from a photo (the picture itself as the body)."""
    data, mime = await _photo_body(request)
    try:
        return await care.identify(data, mime)
    except care.AIError as e:
        raise HTTPException(502, str(e))


# ---------- Care log ----------

@plants_api.get("/plants/{plant_id}/log", response_model=list[PlantLogRead])
def get_log(plant_id: int, limit: int = 100, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    plant = _get(session, user, plant_id)
    return session.exec(
        select(PlantLog).where(PlantLog.plant_id == plant.id)
        .order_by(col(PlantLog.day).desc(), col(PlantLog.id).desc()).limit(max(1, min(limit, 1000)))
    ).all()


@plants_api.post("/plants/{plant_id}/log", response_model=PlantRead)
def add_log(
    plant_id: int,
    body: PlantLogCreate,
    session: Session = Depends(get_session),
    user: User = Depends(require_auth),
    x_local_date: str | None = routes.LocalDate,
):
    """Note care that was done, such as "watered". If that care is on the calendar,
    its task is ticked off, so the next one moves on from today."""
    plant = _get(session, user, plant_id)
    today = routes._local_today(x_local_date)
    day = body.day or today
    task = session.exec(
        select(Task).where(Task.plant_id == plant.id, Task.plant_care == body.kind, Task.done == False)  # noqa: E712
        .order_by(col(Task.due_date))
    ).first()
    if task is not None and day == today:
        # Ticking it logs it too.
        routes.update_task(task.id, routes.TaskUpdate(done=True), session=session, x_local_date=x_local_date, user=user)
        if body.note:
            entry = session.exec(select(PlantLog).where(PlantLog.plant_id == plant.id).order_by(col(PlantLog.id).desc())).first()
            if entry:
                entry.note = body.note
                session.add(entry)
                session.commit()
    else:
        session.add(PlantLog(user_id=user.id, plant_id=plant.id, kind=body.kind, day=day, note=body.note))
        session.commit()
    session.refresh(plant)
    return _read(session, plant)


@plants_api.delete("/plants/{plant_id}/log/{log_id}", status_code=204)
def delete_log(plant_id: int, log_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    plant = _get(session, user, plant_id)
    entry = session.get(PlantLog, log_id)
    if entry is None or entry.plant_id != plant.id:
        raise HTTPException(404, "Log entry not found")
    session.delete(entry)
    session.commit()
    return Response(status_code=204)


# ---------- Snooze ----------

@plants_api.post("/tasks/{task_id}/snooze", response_model=TaskRead)
def snooze(
    task_id: int,
    body: TaskSnooze,
    session: Session = Depends(get_session),
    user: User = Depends(require_auth),
    x_local_date: str | None = routes.LocalDate,
):
    """Move a task a few days on, from today. For plants: "the soil is still wet"."""
    task = routes._get_task(session, user, task_id)
    today = routes._local_today(x_local_date)
    task.due_date = max(task.due_date or today, today) + timedelta(days=body.days)
    task.updated_at = utcnow()
    if task.plant_id:
        note = "Soil still wet" if body.reason == "wet" else body.reason
        session.add(PlantLog(user_id=user.id, plant_id=task.plant_id, kind="snooze",
                             day=today, note=f"{note}: {task.plant_care or 'care'} moved {body.days} days on".strip(": ")))
    session.add(task)
    session.commit()
    session.refresh(task)
    return routes._read_one(session, task)
