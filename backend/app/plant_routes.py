"""The /api/plants endpoints: plants, their care plans, photos and care log."""

import json
from datetime import date, timedelta

from fastapi import APIRouter, Depends, HTTPException, Request, Response
from fastapi.responses import FileResponse
from sqlalchemy import delete
from sqlmodel import Session, col, func, select

from . import pet_safety
from . import plant_sources as sources
from . import plants as care
from .auth import require_auth
from .config import settings
from .db import get_session
from .i18n import N_, tr
from .models import (
    PetCheck,
    HomeData,
    HomeRead,
    Plant,
    PlantHome,
    SuggestRequest,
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
        pet_warning=pet_safety.plant_warning(plant.name, plant.species, _care(plant)),
        cat_status=pet_safety.cat_status(_care(plant)),
    )


def _get(session: Session, user: User, plant_id: int) -> Plant:
    plant = session.get(Plant, plant_id)
    if plant is None or plant.user_id != user.id:
        raise HTTPException(404, tr("Plant not found"))
    return plant


def _plants_project(session: Session, user: User, plant: Plant) -> int:
    """The person's "Plants" project, made the first time it's needed."""
    if plant.project_id:
        p = session.get(Project, plant.project_id)
        if p and p.user_id == user.id and not p.archived:
            if p.kind != "plants":
                p.kind = "plants"
                session.add(p)
            return p.id
    for p in session.exec(select(Project).where(Project.user_id == user.id, Project.archived == False)):  # noqa: E712
        if p.kind == "plants" or p.name.strip().lower() == "plants":
            if p.kind != "plants":
                p.kind = "plants"
                session.add(p)
            return p.id
    p = Project(name="Plants", color=PLANTS_GREEN, user_id=user.id, kind="plants")
    session.add(p)
    session.flush()
    return p.id


def _title(kind: str, plant: Plant) -> str:
    return tr(care.VERBS[kind], name=plant.name) if kind in care.VERBS else f"{kind.title()} {plant.name}"


def _clear_tasks(session: Session, plant: Plant) -> None:
    """Remove the plant's open care tasks. Finished ones stay as history."""
    for t in session.exec(select(Task).where(Task.plant_id == plant.id, Task.user_id == plant.user_id, Task.done == False)):  # noqa: E712
        session.delete(t)
    session.flush()


# ---------- The home ----------

def home_of(session: Session, user: User) -> dict:
    row = session.get(PlantHome, user.id)
    data = HomeData()
    if row and row.data_json:
        try:
            data = HomeData.model_validate_json(row.data_json)
        except ValueError:
            pass
    return data.model_dump()


def _suggestions(session: Session, user: User) -> list[dict]:
    row = session.get(PlantHome, user.id)
    if row and row.suggestions_json:
        try:
            return json.loads(row.suggestions_json)
        except ValueError:
            pass
    return []


# ---------- Care rounds ----------

# Which care is grouped, how (per room or for the whole home) and how many days apart
# tasks can be and still share one round.
ROUNDS = {
    "water": ("room", 1),
    "mist": ("room", 1),
    "rotate": ("home", 3),
    "check": ("home", 3),
    "clean": ("home", 7),
    "feed": ("home", 7),
    "prune": ("home", 14),
    "repot": ("home", 31),
}
# What the round is called: for one room, and for the whole home.
ROUND_TITLES = {
    "water": (N_("Water the {room} plants"), N_("Water the plants")),
    "feed": (N_("Feed the {room} plants"), N_("Feed the plants")),
    "mist": (N_("Mist the {room} plants"), N_("Mist the plants")),
    "rotate": (N_("Turn the {room} plants"), N_("Turn the plants")),
    "clean": (N_("Dust the {room} plants"), N_("Dust the plants")),
    "prune": (N_("Prune the {room} plants"), N_("Prune the plants")),
    "repot": (N_("Repot the {room} plants"), N_("Repot the plants")),
    "check": (N_("Check the {room} plants"), N_("Check the plants")),
}


def is_round(task: Task) -> bool:
    return bool(task.plant_care and task.plant_care.startswith("round-"))


def _round_title(kind: str, scope: str) -> str:
    one, every = ROUND_TITLES.get(kind, (kind.title() + " the {room} plants", kind.title() + " the plants"))
    if scope:
        # "Living room" reads "the living room plants", but "TV room" stays as it is.
        name = scope[0].lower() + scope[1:] if scope[1:2].islower() else scope
        return tr(one, room=name)
    return tr(every)


def regroup(session: Session, user: User) -> None:
    """Gather care that's due around the same time into rounds.

    A round is a task whose subtasks are the plants' own care tasks, so "Water the
    living room plants" shows once, and ticking it ticks them all. Run after any change
    to plant care.
    """
    session.flush()
    rounds = {r.id: r for r in session.exec(
        select(Task).where(Task.user_id == user.id, Task.done == False, col(Task.plant_care).startswith("round-"))  # noqa: E712
    )}
    members = list(session.exec(
        select(Task).where(Task.user_id == user.id, Task.done == False, Task.plant_id != None, Task.due_date != None)  # noqa: E711, E712
    ))
    rooms = {p.id: p.room for p in session.exec(select(Plant).where(Plant.user_id == user.id))}
    names = {p.id: p.name for p in session.exec(select(Plant).where(Plant.user_id == user.id))}

    wanted: list[tuple[str, str, list[Task]]] = []
    if home_of(session, user)["rounds"]:
        groups: dict[tuple[str, str], list[Task]] = {}
        for t in members:
            how = ROUNDS.get(t.plant_care or "")
            if how is None:
                continue
            scope = rooms.get(t.plant_id, "") if how[0] == "room" else ""
            groups.setdefault((t.plant_care, scope), []).append(t)
        for (kind, scope), tasks in groups.items():
            tasks.sort(key=lambda t: (t.due_date, t.id))
            window = ROUNDS[kind][1]
            cluster: list[Task] = []
            for t in tasks + [None]:
                if t is not None and cluster and (t.due_date - cluster[0].due_date).days <= window:
                    cluster.append(t)
                    continue
                if len(cluster) >= 2:
                    wanted.append((kind, scope, cluster))
                cluster = [t] if t is not None else []

    used: set[int] = set()
    in_round: dict[int, int] = {}
    for kind, scope, tasks in wanted:
        ids = {t.id for t in tasks}
        # Keep the round that already holds most of these plants, so its id stays the same.
        best, overlap = None, 0
        for r in rounds.values():
            if r.id in used or r.plant_care != f"round-{kind}":
                continue
            n = sum(1 for t in tasks if t.parent_id == r.id)
            if n > overlap:
                best, overlap = r, n
        if best is None:
            best = Task(title="", user_id=user.id, plant_care=f"round-{kind}")
            session.add(best)
            session.flush()
        used.add(best.id)
        best.title = _round_title(kind, scope)
        best.due_date = min(t.due_date for t in tasks)
        best.project_id = tasks[0].project_id
        best.notes = ", ".join(names.get(t.plant_id, "?") for t in tasks)
        best.updated_at = utcnow()
        session.add(best)
        for t in tasks:
            in_round[t.id] = best.id
    for t in members:
        target = in_round.get(t.id)
        if t.parent_id != target and (target is not None or (t.parent_id in rounds)):
            t.parent_id = target
            t.updated_at = utcnow()
            session.add(t)
    for r in rounds.values():
        if r.id not in used:
            # Keep finished plant tasks as history: detach them before the round goes.
            for child in session.exec(select(Task).where(Task.parent_id == r.id)):
                child.parent_id = None
                child.updated_at = utcnow()
                session.add(child)
            session.flush()
            session.delete(r)
    session.flush()


def finish_round(session: Session, user: User, task: Task, today: date) -> None:
    """A round was ticked off: tick each plant in it (logging it and planning the next)."""
    for child in session.exec(select(Task).where(Task.parent_id == task.id, Task.done == False)).all():  # noqa: E712
        child.done = True
        child.done_at = utcnow()
        child.updated_at = utcnow()
        if child.recurrence:
            routes._repeat(session, user, child, today)
        session.add(child)


def schedule(session: Session, user: User, plant: Plant, plan: str, today: date) -> None:
    """Put the chosen plan on the calendar: one repeating task per kind of care."""
    data = _care(plant)
    if not data:
        raise HTTPException(409, tr("This plant has no care plan yet"))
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
    session.flush()
    regroup(session, user)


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


# ---------- Home and suggestions ----------

@plants_api.get("/plants/home", response_model=HomeRead)
def get_home(session: Session = Depends(get_session), user: User = Depends(require_auth)):
    return HomeRead(**home_of(session, user), suggestions=_suggestions(session, user))


@plants_api.put("/plants/home", response_model=HomeRead)
def put_home(body: HomeData, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    row = session.get(PlantHome, user.id) or PlantHome(user_id=user.id)
    row.data_json = body.model_dump_json()
    row.updated_at = utcnow()
    session.add(row)
    regroup(session, user)
    session.commit()
    return get_home(session=session, user=user)


@plants_api.post("/plants/suggest", response_model=HomeRead)
async def suggest(body: SuggestRequest, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Ask the AI which plants would suit the home (or one room), and how to set them up."""
    home = home_of(session, user)
    plants = list(session.exec(select(Plant).where(Plant.user_id == user.id, Plant.archived == False)))  # noqa: E712
    try:
        items = await care.suggest(home, plants, body.room, body.wish)
    except care.AIError as e:
        raise HTTPException(502, str(e))
    row = session.get(PlantHome, user.id) or PlantHome(user_id=user.id, data_json=HomeData().model_dump_json())
    row.suggestions_json = json.dumps(items)
    session.add(row)
    session.commit()
    return get_home(session=session, user=user)


# ---------- Plants ----------

@plants_api.get("/plants/ai")
async def ai_status():
    """Whether an AI server is set up for care advice and identifying photos."""
    model = ""
    if care.ai_configured():
        try:
            model = await care.model_name()
        except care.AIError:
            model = tr("your AI")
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
        regroup(session, user)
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
    regroup(session, user)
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
    # Always look the plant up in real sources first (iNaturalist, Wikipedia, ASPCA, a web search).
    found = await sources.research(plant.name, plant.species)
    if basic or not care.ai_configured():
        data = care.basic_care(plant.light, plant.pot_cm)
    else:
        try:
            others = list(session.exec(select(Plant).where(Plant.user_id == user.id, Plant.archived == False)))  # noqa: E712
            data = await care.ai_care(plant, home_of(session, user), others, found)
        except care.AIError as e:
            raise HTTPException(502, str(e))
    data = care.add_research(data, found)
    if plant.photo_version == 0 and found.get("photo"):
        await _reference_photo(plant, found["photo"])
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
    regroup(session, user)
    session.commit()
    session.refresh(plant)
    return _read(session, plant)


# ---------- Photos ----------

async def _photo_body(request: Request) -> tuple[bytes, str]:
    mime = request.headers.get("content-type", "").split(";")[0].strip().lower()
    if mime not in PHOTO_TYPES:
        raise HTTPException(415, tr("Send a JPEG, PNG or WebP picture"))
    data = await request.body()
    if not data:
        raise HTTPException(422, tr("The picture is empty"))
    if len(data) > MAX_PHOTO:
        raise HTTPException(413, tr("The picture is too big (8 MB at most)"))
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
    plant.photo_credit = plant.photo_credit_url = ""
    plant.updated_at = utcnow()
    session.add(plant)
    session.commit()
    session.refresh(plant)
    return _read(session, plant)


async def _reference_photo(plant: Plant, photo: dict) -> None:
    """No photo of their own yet: use a real photo of the species, with its credit."""
    got = await sources.photo_bytes(photo["url"])
    if not got:
        return
    data, mime = got
    path = _photo_path(plant)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)
    path.with_suffix(".type").write_text(mime)
    plant.photo_version += 1
    lic = f", {photo['license']}" if photo.get("license") else ""
    plant.photo_credit = f"{photo['credit']}{lic} · iNaturalist"[:300]
    plant.photo_credit_url = photo.get("page", "")[:500]


@plants_api.get("/plants/{plant_id}/photo")
def get_photo(plant_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    plant = _get(session, user, plant_id)
    path = _photo_path(plant)
    if not path.is_file():
        raise HTTPException(404, tr("No photo"))
    kind = path.with_suffix(".type")
    mime = kind.read_text() if kind.is_file() else "image/jpeg"
    return FileResponse(path, media_type=mime, headers={"Cache-Control": "private, max-age=31536000"})


@plants_api.post("/plants/pet-check")
async def pet_check(body: PetCheck):
    """Is a plant poisonous to cats? Checked while adding one, before it's saved."""
    return {"pet_warning": await pet_safety.warning_for(body.name, body.species)}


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
    latest = session.exec(
        select(func.max(PlantLog.day)).where(PlantLog.plant_id == plant.id, PlantLog.kind == body.kind)
    ).one()
    if task is not None and day <= today and (latest is None or day >= latest):
        # Ticking it logs it too. Care noted for an earlier day (forgot to tick it)
        # counts from that day, so the next one is due when it really is.
        routes.update_task(task.id, routes.TaskUpdate(done=True), session=session, x_local_date=day.isoformat(), user=user)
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
        raise HTTPException(404, tr("Log entry not found"))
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
        note = tr("Soil still wet") if body.reason == "wet" else body.reason
        session.add(PlantLog(user_id=user.id, plant_id=task.plant_id, kind="snooze",
                             day=today, note=tr("{note}: moved {n} days on", note=note, n=body.days).strip(": ")))
    session.add(task)
    if task.plant_id or is_round(task):
        if is_round(task):
            # Snoozing a round snoozes every plant in it.
            for child in session.exec(select(Task).where(Task.parent_id == task.id, Task.done == False)):  # noqa: E712
                child.due_date = task.due_date
                child.updated_at = utcnow()
                session.add(child)
        session.flush()
        before = routes._read_one(session, task)
        regroup(session, user)
        session.commit()
        if session.get(Task, task_id) is None:
            # The round was split up; the app reloads its tasks anyway.
            return before
    session.commit()
    session.refresh(task)
    return routes._read_one(session, task)
