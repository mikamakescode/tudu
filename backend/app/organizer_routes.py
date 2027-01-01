"""The home organizer: where everything is, and where it could go.

Places sit inside each other as deep as needed: a room, the closet in it, a box on its shelf. A
thing is in one place, or in none yet. Moving a box moves what is in it. Deleting a place never
deletes things: they, and the spots inside it, move up to where the place was.

The overhaul goes through the home place by place: each thing stays, or is sold, given away or
tossed. A place counts as done for the calendar year, so every year starts afresh. Its task and
the place agree: ticking one ticks the other.
"""

import re
from collections import Counter
from datetime import date, timedelta
from pathlib import Path

from fastapi import APIRouter, Depends, HTTPException, Query, Request, Response
from sqlmodel import Session, col, delete, select

from . import organizer_ai
from . import plants as ai
from .auth import require_auth
from .cleaning_ideas import IDEAS
from .cleaning_models import Room
from .config import settings
from .habit_routes import Context as HabitContext
from .i18n import N_, tr
from .models import Task, TaskCreate, TaskUpdate, User
from .organizer_models import (
    COLUMNS,
    BoxPlan,
    CaptionUpdate,
    DecideAsk,
    Gone,
    GoneUpdate,
    HouseUpdate,
    IdeaCreate,
    IdeaRead,
    Ideas,
    IdeasAsk,
    IdeaUpdate,
    NewPlace,
    Organizer,
    OverhaulPlan,
    Pack,
    PictureRead,
    PlaceCreate,
    PlaceRead,
    PlaceUpdate,
    SortAsk,
    Starters,
    StorageIdea,
    StoragePicture,
    StoragePlace,
    StoredThing,
    ThingRead,
    ThingsCreate,
    ThingUpdate,
    TidiedUpdate,
    Verdicts,
)
from .project_extras import IMAGE_TYPES, MAX_IMAGE
from .routes import create_task, update_task

organizer_api = APIRouter(prefix="/api/organizer", dependencies=[Depends(require_auth)])

# More than this at once is too much for a small model to keep apart.
MOST_TO_SORT = 120

MORE_ROOMS = [(N_("Attic"), "🏠"), (N_("Basement"), "🔦"), (N_("Garage"), "🚗"), (N_("Shed"), "🛠️"), (N_("Balcony"), "🌿")]
SPOTS = [
    (N_("Closet"), "🚪"), (N_("Wardrobe"), "👗"), (N_("Chest of drawers"), "🗄️"), (N_("Drawer"), "🗃️"), (N_("Cupboard"), "🚪"),
    (N_("Shelf"), "📚"), (N_("Box"), "📦"), (N_("Basket"), "🧺"), (N_("Under the bed"), "🛏️"), (N_("Bag"), "👜"),
]


# What a room is called when it isn't on the ground floor, in Tudu's languages.
FLOOR_WORDS = {
    "attic": ("attic", "loft", "desván", "ático", "altillo", "soffitta", "mansarda", "屋根裏", "ロフト"),
    "basement": ("basement", "cellar", "kælder", "sótano", "bodega", "cantina", "seminterrato", "地下"),
    "upstairs": ("upstairs", "first floor", "1. sal", "1.sal", "ovenpå", "planta alta", "piso de arriba", "piano di sopra", "2階", "二階"),
    "outside": ("garage", "carport", "shed", "balcony", "garden", "terrace", "udhus", "skur", "altan", "have", "garaje", "cobertizo", "balcón", "jardín",
                "terraza", "capanno", "balcone", "giardino", "ガレージ", "物置", "ベランダ", "庭"),
}


def floor_of(name: str) -> str:
    """The floor a room is on, going by its name."""
    low = name.lower()
    words = re.split(r"[^\w]+", low)
    for floor, names in FLOOR_WORDS.items():
        # Japanese and names of two words are looked for anywhere, other words only as a whole.
        if any(n in low if not n.isascii() and len(n) < 5 or " " in n else n in words for n in names):
            return floor
    return "ground"


def lay_out(rooms: list[PlaceRead]) -> None:
    """Give every room a spot on its floor. Arranged rooms keep theirs, and move up when nothing is above
    them; the others fill the first free half row, and a last one on its own gets the whole row (a shed doesn't)."""
    for floor in {r.floor for r in rooms}:
        taken: set[tuple[int, int]] = set()

        def cells(col: int, row: int, wide: int, high: int) -> set[tuple[int, int]]:
            return {(x, y) for x in range(col, col + wide) for y in range(row, row + high)}

        here = [r for r in rooms if r.floor == floor]
        for r in sorted((r for r in here if r.wide), key=lambda r: (r.at_row, r.at_col)):
            r.at_row = next(y for y in range(10_000) if not taken & cells(r.at_col, y, r.wide, r.high))
            taken |= cells(r.at_col, r.at_row, r.wide, r.high)
        loose = [r for r in here if not r.wide]
        for r in loose:
            r.wide, r.high = COLUMNS // 2, 1
            r.at_row, r.at_col = next((y, x) for y in range(10_000) for x in range(COLUMNS - r.wide + 1) if not taken & cells(x, y, r.wide, 1))
            if r is loose[-1] and floor != "outside" and r.at_col == 0 and not taken & cells(r.wide, r.at_row, COLUMNS - r.wide, 1):
                r.wide = COLUMNS
            taken |= cells(r.at_col, r.at_row, r.wide, 1)


def _all(session: Session, model, user: User) -> list:
    return list(session.exec(select(model).where(model.user_id == user.id).order_by(col(model.id))).all())


def _things(session: Session, user: User) -> list[StoredThing]:
    """What is in the house."""
    return [t for t in _all(session, StoredThing, user) if t.gone_on is None]


def _place_read(p: StoragePlace, task: Task | None) -> PlaceRead:
    tidied = p.tidied_on
    if task is not None and task.done and task.done_at is not None:
        tidied = max(tidied or date.min, task.done_at.date())
    planned = task if task is not None and not task.done else None
    inside = {"at_col", "at_row", "wide", "high"} if p.parent_id is not None else set()
    return PlaceRead(
        **p.model_dump(exclude={"traits", "floor", "tidied_on", "task_id", *inside}), traits=[t for t in p.traits.split(",") if t], tidied_on=tidied,
        floor=(p.floor or floor_of(p.name)) if p.parent_id is None else "",
        planned_on=planned.due_date if planned else None, task_id=planned.id if planned else None,
    )


def _organizer(session: Session, user: User, today: date) -> Organizer:
    places = _all(session, StoragePlace, user)
    planned = {p.task_id for p in places if p.task_id is not None}
    tasks = {t.id: t for t in session.exec(select(Task).where(Task.user_id == user.id, col(Task.id).in_(planned)))} if planned else {}
    things = _all(session, StoredThing, user)
    left = Counter(t.leaving for t in things if t.gone_on is not None and t.gone_on.year == today.year)
    read = [_place_read(p, tasks.get(p.task_id)) for p in places]
    lay_out([p for p in read if p.parent_id is None])
    return Organizer(
        places=read,
        things=[ThingRead(**t.model_dump()) for t in things if t.gone_on is None],
        gone=Gone(year=today.year, sell=left["sell"], give=left["give"], toss=left["toss"]),
        pictures=[PictureRead(**p.model_dump()) for p in _all(session, StoragePicture, user)],
        ideas=[IdeaRead(**i.model_dump()) for i in _all(session, StorageIdea, user)],
        ai=ai.ai_configured(),
    )


class Context(HabitContext):
    def saved(self) -> Organizer:
        self.session.commit()
        return _organizer(self.session, self.user, self.today)

    def place(self, place_id: int) -> StoragePlace:
        return self.get(StoragePlace, place_id, N_("Place"))

    def things(self, ids: list[int]) -> list[StoredThing]:
        wanted = set(ids)
        found = [t for t in _all(self.session, StoredThing, self.user) if t.id in wanted]
        if len(found) != len(wanted):
            raise HTTPException(404, tr("{what} not found", what=tr(N_("Thing"))))
        return found


@organizer_api.get("", response_model=Organizer)
def organizer(c: Context = Depends()):
    return _organizer(c.session, c.user, c.today)


@organizer_api.get("/starters", response_model=Starters)
def starters(c: Context = Depends()):
    """Names for rooms and spots to start from. Rooms already in the Cleaning tab come first."""
    own = c.session.exec(select(Room).where(Room.user_id == c.user.id).order_by(col(Room.sort_order), col(Room.id))).all()
    rooms = [NewPlace(name=r.name, icon=r.icon) for r in own]
    # A cleaning "room" such as Cats is no place to keep things.
    rooms += [NewPlace(name=tr(i.name), icon=i.icon) for i in IDEAS if i.kind not in {"cats", "outside", *(r.kind for r in own)}]
    rooms += [NewPlace(name=tr(name), icon=icon) for name, icon in MORE_ROOMS]
    for room in rooms:
        room.floor = floor_of(room.name)
    once = {r.name.strip().lower(): r for r in reversed(rooms)}
    return Starters(
        rooms=[r for r in rooms if once.get(r.name.strip().lower()) is r],
        spots=[NewPlace(name=tr(name), icon=icon) for name, icon in SPOTS],
    )


# ---------- Places ----------

@organizer_api.post("/places", response_model=Organizer, status_code=201)
def add_place(body: PlaceCreate, c: Context = Depends()):
    """Add a room, or with parent_id a spot inside another place."""
    if body.parent_id is not None:
        c.place(body.parent_id)
    c.session.add(StoragePlace(**body.model_dump(exclude={"traits"}), traits=",".join(body.traits), user_id=c.user.id))
    return c.saved()


@organizer_api.patch("/places/{place_id}", response_model=Organizer)
def update_place(place_id: int, body: PlaceUpdate, c: Context = Depends()):
    place = c.place(place_id)
    changes = body.model_dump(exclude_unset=True)
    parent = changes.get("parent_id")
    # A box can't go inside itself, nor inside something it holds.
    seen = set()
    while parent is not None and parent not in seen:
        if parent == place.id:
            raise HTTPException(422, tr("A place can't go inside itself"))
        seen.add(parent)
        parent = c.place(parent).parent_id
    for key in ("name", "icon", "note", "traits", "floor"):
        if key in changes and changes[key] is None:
            del changes[key]
    if "traits" in changes:
        changes["traits"] = ",".join(changes["traits"])
    before = (place.parent_id, place.floor or floor_of(place.name))
    place.sqlmodel_update(changes)
    if before != (place.parent_id, place.floor or floor_of(place.name)):
        # On another floor its old spot means nothing.
        place.wide = 0
    c.session.add(place)
    return c.saved()


@organizer_api.put("/house", response_model=Organizer)
def arrange_house(body: HouseUpdate, c: Context = Depends()):
    """Where the rooms are in the drawing of the house, and how big. Rooms left out stay as they are."""
    for spot in body.rooms:
        room = c.place(spot.id)
        if room.parent_id is not None:
            raise HTTPException(422, tr("Only rooms have a spot in the house"))
        room.sqlmodel_update(spot.model_dump(exclude={"id"}))
        c.session.add(room)
    return c.saved()


@organizer_api.delete("/places/{place_id}", response_model=Organizer)
def delete_place(place_id: int, c: Context = Depends()):
    """Deletes the place with its pictures and ideas. What is in it moves up to where the place was."""
    place = c.place(place_id)
    for model, key in ((StoragePlace, "parent_id"), (StoredThing, "place_id")):
        for row in c.session.exec(select(model).where(getattr(model, key) == place.id)).all():
            setattr(row, key, place.parent_id)
            c.session.add(row)
    files = [picture_path(i) for i in c.session.exec(select(StoragePicture.id).where(StoragePicture.place_id == place.id)).all()]
    for model in (StoragePicture, StorageIdea):
        c.session.exec(delete(model).where(col(model.place_id) == place.id))
    c.session.delete(place)
    answer = c.saved()
    drop_files(files)
    return answer


# ---------- Things ----------

@organizer_api.post("/things", response_model=Organizer, status_code=201)
def add_things(body: ThingsCreate, c: Context = Depends()):
    if body.place_id is not None:
        c.place(body.place_id)
    for name in body.names:
        c.session.add(StoredThing(name=name, place_id=body.place_id, leaving=body.leaving, user_id=c.user.id))
    return c.saved()


@organizer_api.patch("/things/{thing_id}", response_model=Organizer)
def update_thing(thing_id: int, body: ThingUpdate, c: Context = Depends()):
    """Change or move a thing. Lending it out notes the day; lent_to "" means it's back."""
    thing = c.get(StoredThing, thing_id, N_("Thing"))
    changes = body.model_dump(exclude_unset=True)
    for key in ("name", "note", "leaving", "lent_to"):
        if key in changes and changes[key] is None:
            del changes[key]
    if changes.get("place_id") is not None:
        c.place(changes["place_id"])
    if "lent_to" in changes:
        changes["lent_to"] = changes["lent_to"].strip()
        if not changes["lent_to"]:
            changes["lent_on"] = None
        elif changes["lent_to"] != thing.lent_to:
            changes["lent_on"] = changes.get("lent_on") or c.today
    thing.sqlmodel_update(changes)
    c.session.add(thing)
    return c.saved()


@organizer_api.delete("/things/{thing_id}", response_model=Organizer)
def delete_thing(thing_id: int, c: Context = Depends()):
    c.session.delete(c.get(StoredThing, thing_id, N_("Thing")))
    return c.saved()


@organizer_api.post("/pack", response_model=Organizer, status_code=201)
def pack(body: Pack, c: Context = Depends()):
    """Put several things in one place at once: one that is there (into), or a new box."""
    things = c.things(body.thing_ids)
    if body.into is not None:
        place = c.place(body.into)
    else:
        if not body.name.strip():
            raise HTTPException(422, tr("The box needs a name"))
        if body.parent_id is not None:
            c.place(body.parent_id)
        # A box packed just now needs no going through this year.
        place = StoragePlace(name=body.name.strip(), icon=body.icon, note=body.note, parent_id=body.parent_id, tidied_on=c.today, user_id=c.user.id)
        c.session.add(place)
        c.session.flush()
    for thing in things:
        thing.place_id = place.id
        c.session.add(thing)
    return c.saved()


# ---------- The overhaul ----------

@organizer_api.post("/gone", response_model=Organizer)
def gone(body: GoneUpdate, c: Context = Depends()):
    """Things that left the house: they're only counted from now on. gone=false brings them back."""
    for thing in c.things(body.thing_ids):
        if body.gone and not thing.leaving:
            raise HTTPException(422, tr("Say first whether it is sold, given away or tossed"))
        thing.gone_on = c.today if body.gone else None
        c.session.add(thing)
    return c.saved()


@organizer_api.put("/places/{place_id}/tidied", response_model=Organizer)
def set_tidied(place_id: int, body: TidiedUpdate, c: Context = Depends()):
    """The place has been gone through, or not after all. Ticks its task, if it was planned."""
    place = c.place(place_id)
    task = c.session.get(Task, place.task_id) if place.task_id is not None else None
    place.tidied_on = c.today if body.done else None
    if not body.done and task is not None and task.done:
        place.task_id = None
    c.session.add(place)
    c.session.commit()
    if body.done and task is not None and not task.done and task.user_id == c.user.id:
        update_task(task.id, TaskUpdate(done=True), c.session, c.today.isoformat(), c.user)
    return c.saved()


@organizer_api.post("/plan", response_model=Organizer, status_code=201)
def plan(body: OverhaulPlan, c: Context = Depends()):
    """Spread places over the time ahead, a task for each. One that was planned already moves to its new day."""
    path = organizer_ai.paths(_all(c.session, StoragePlace, c.user))
    places = [c.place(i) for i in dict.fromkeys(body.place_ids)]
    for n, place in enumerate(places):
        day = body.start + timedelta(days=n * body.every_days)
        task = c.session.get(Task, place.task_id) if place.task_id is not None else None
        if task is not None and not task.done and task.user_id == c.user.id:
            update_task(task.id, TaskUpdate(due_date=day), c.session, c.today.isoformat(), c.user)
            continue
        task = create_task(TaskCreate(title=tr("Go through: {place}", place=path[place.id]), due_date=day), c.session, c.user)
        place.task_id = task.id
        c.session.add(place)
    return c.saved()


# ---------- The AI ----------

@organizer_api.post("/decide", response_model=Verdicts)
async def decide(body: DecideAsk, c: Context = Depends()):
    """A suggestion for each thing: keep it, sell it, give it away or toss it. Changes nothing."""
    if len(body.thing_ids) > MOST_TO_SORT:
        raise HTTPException(422, tr("That's too much at once. Pick at most {n} things at a time.", n=MOST_TO_SORT))
    things = c.things(body.thing_ids)
    try:
        return await organizer_ai.decide(things, _all(c.session, StoragePlace, c.user), body.wish)
    except ai.AIError as e:
        raise HTTPException(502, str(e)) from None


@organizer_api.post("/sort", response_model=BoxPlan)
async def sort(body: SortAsk, c: Context = Depends()):
    """What goes in the same box, and where each box goes. Saves nothing; POST /pack does, box by box."""
    things = _things(c.session, c.user)
    if body.thing_ids:
        sorting = c.things(body.thing_ids)
    else:
        sorting = [t for t in things if t.place_id is None and not t.leaving]
    if not sorting:
        raise HTTPException(422, tr("There's nothing to sort. Write down some things first."))
    if len(sorting) > MOST_TO_SORT:
        raise HTTPException(422, tr("That's too much at once. Sort at most {n} things at a time.", n=MOST_TO_SORT))
    try:
        return await organizer_ai.sort(sorting, _all(c.session, StoragePlace, c.user), things, body.wish)
    except ai.AIError as e:
        raise HTTPException(502, str(e)) from None


@organizer_api.post("/suggest", response_model=Ideas)
async def suggest(body: IdeasAsk, c: Context = Depends()):
    """Storage ideas for one place. Saves nothing; POST /ideas keeps one."""
    place = c.place(body.place_id)
    picture = None
    if body.look:
        row = c.session.exec(select(StoragePicture).where(StoragePicture.place_id == place.id).order_by(col(StoragePicture.id).desc())).first()
        if row is not None and picture_path(row.id).exists():
            picture = (picture_path(row.id).read_bytes(), row.mime)
    kept = c.session.exec(select(StorageIdea.title).where(StorageIdea.place_id == place.id)).all()
    try:
        return await organizer_ai.ideas(body, place, _all(c.session, StoragePlace, c.user), _things(c.session, c.user), list(kept), picture)
    except ai.AIError as e:
        raise HTTPException(502, str(e)) from None


@organizer_api.post("/ideas", response_model=Organizer, status_code=201)
def keep_idea(body: IdeaCreate, c: Context = Depends()):
    c.place(body.place_id)
    c.session.add(StorageIdea(**body.model_dump(), user_id=c.user.id))
    return c.saved()


@organizer_api.patch("/ideas/{idea_id}", response_model=Organizer)
def tick_idea(idea_id: int, body: IdeaUpdate, c: Context = Depends()):
    idea = c.get(StorageIdea, idea_id, N_("Idea"))
    idea.done = body.done
    c.session.add(idea)
    return c.saved()


@organizer_api.delete("/ideas/{idea_id}", response_model=Organizer)
def delete_idea(idea_id: int, c: Context = Depends()):
    c.session.delete(c.get(StorageIdea, idea_id, N_("Idea")))
    return c.saved()


# ---------- Pictures ----------

def picture_path(picture_id: int) -> Path:
    return settings.data_dir / "storage-pictures" / f"{picture_id}.bin"


def drop_files(files: list[Path]) -> None:
    for path in files:
        path.unlink(missing_ok=True)


@organizer_api.post("/places/{place_id}/pictures", response_model=Organizer, status_code=201)
async def add_picture(place_id: int, request: Request, caption: str = Query("", max_length=300), c: Context = Depends()):
    """Add a picture: the picture itself as the body, with its Content-Type."""
    place = c.place(place_id)
    mime = request.headers.get("content-type", "").split(";")[0].strip().lower()
    if mime not in IMAGE_TYPES:
        raise HTTPException(415, tr("Send a JPEG, PNG, WebP or GIF picture"))
    data = await request.body()
    if not data:
        raise HTTPException(422, tr("The picture is empty"))
    if len(data) > MAX_IMAGE:
        raise HTTPException(413, tr("The picture is too big (15 MB at most)"))
    row = StoragePicture(place_id=place.id, user_id=c.user.id, mime=mime, caption=caption.strip())
    c.session.add(row)
    c.session.flush()
    path = picture_path(row.id)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)
    return c.saved()


@organizer_api.get("/pictures/{picture_id}")
def get_picture(picture_id: int, c: Context = Depends()):
    row = c.get(StoragePicture, picture_id, N_("Picture"))
    path = picture_path(row.id)
    if not path.exists():
        raise HTTPException(404, tr("No such picture"))
    return Response(
        path.read_bytes(), media_type=row.mime,
        headers={"Cache-Control": "private, max-age=86400", "X-Content-Type-Options": "nosniff"},
    )


@organizer_api.patch("/pictures/{picture_id}", response_model=Organizer)
def caption_picture(picture_id: int, body: CaptionUpdate, c: Context = Depends()):
    row = c.get(StoragePicture, picture_id, N_("Picture"))
    row.caption = body.caption.strip()
    c.session.add(row)
    return c.saved()


@organizer_api.delete("/pictures/{picture_id}", response_model=Organizer)
def delete_picture(picture_id: int, c: Context = Depends()):
    row = c.get(StoragePicture, picture_id, N_("Picture"))
    path = picture_path(row.id)
    c.session.delete(row)
    answer = c.saved()
    drop_files([path])
    return answer


# ---------- For assistants, and deleted accounts ----------

def find(session: Session, user: User, query: str) -> list[dict]:
    """Things whose name, note or place has every word asked for, with where they are."""
    path = organizer_ai.paths(_all(session, StoragePlace, user))
    words = query.lower().split()
    out = []
    for t in _things(session, user):
        where = path.get(t.place_id, "")
        if all(w in f"{t.name} {t.note} {where} {t.lent_to}".lower() for w in words):
            found = {"id": t.id, "name": t.name, "where": where or None, "note": t.note, "lent_to": t.lent_to, "on_its_way_out": t.leaving}
            out.append({k: v for k, v in found.items() if v or k == "where"})
    return out


def place_called(session: Session, user: User, text: str) -> StoragePlace | list[str]:
    """The place with this name or path, or the paths to choose from when it isn't clear which."""
    places = _all(session, StoragePlace, user)
    path = organizer_ai.paths(places)
    wanted = " > ".join(x.strip() for x in text.split(">")).lower()
    found = [p for p in places if path[p.id].lower() == wanted] or [p for p in places if p.name.lower() == wanted] \
        or [p for p in places if wanted in path[p.id].lower()]
    return found[0] if len(found) == 1 else sorted(path[p.id] for p in (found or places))


def forget_user_organizer(session: Session, user_id: int) -> list[Path]:
    """Doesn't commit. Returns the picture files, to delete once the change is saved."""
    files = [picture_path(i) for i in session.exec(select(StoragePicture.id).where(StoragePicture.user_id == user_id)).all()]
    for model in (StoragePicture, StorageIdea, StoredThing, StoragePlace):
        session.exec(delete(model).where(col(model.user_id) == user_id))
    return files
