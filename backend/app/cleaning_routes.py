"""The cleaning schedule: chores by room, each with its own rhythm.

A chore is due a number of days after it was last done, not on fixed dates. A missed week
therefore never piles up: it stays one chore, a little late, and starts over once it's done.
Each tick puts the chore's stars in your own jar, the one from Habits.
"""

from collections import Counter
from datetime import date, timedelta

from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy import func
from sqlmodel import Session, col, delete, select, update

from .auth import require_auth
from .cleaning_ideas import IDEAS
from .cleaning_models import (
    Chore,
    ChoreCreate,
    ChoreDaySet,
    ChoreDone,
    ChoreRead,
    ChoreUpdate,
    Cleaning,
    Room,
    RoomCreate,
    RoomIdea,
    RoomRead,
    RoomUpdate,
)
from .db import get_session
from .habit_models import Person, Star
from .habit_routes import Context as HabitContext
from .habit_routes import _me
from .models import User

cleaning_api = APIRouter(prefix="/api/cleaning", dependencies=[Depends(require_auth)])

HISTORY = 12
# New chores are spread over at most this many days.
SPREAD = 28


def due_day(chore: Chore, last: date | None) -> date:
    if chore.moved_to is not None and chore.moved_after == last:
        return chore.moved_to
    return last + timedelta(days=chore.every_days) if last else chore.added_on


def _chores(session: Session, user: User) -> list[ChoreRead]:
    done: dict[int, list[date]] = {}
    for chore_id, day in session.exec(
        select(ChoreDone.chore_id, ChoreDone.day).where(ChoreDone.user_id == user.id).order_by(col(ChoreDone.day).desc())
    ).all():
        done.setdefault(chore_id, []).append(day)
    chores = []
    for c in session.exec(select(Chore).where(Chore.user_id == user.id).order_by(col(Chore.id))).all():
        days = done.get(c.id, [])
        chores.append(ChoreRead(**c.model_dump(), due=due_day(c, days[0] if days else None), done=days[:HISTORY]))
    return chores


def _my_jar(session: Session, user: User) -> int:
    """The person whose jar the stars go into."""
    _me(session, user)
    return session.exec(select(Person.id).where(Person.user_id == user.id, Person.is_me == True).order_by(col(Person.id))).first()  # noqa: E712


def _cleaning(session: Session, user: User) -> Cleaning:
    jar = _my_jar(session, user)
    chores = _chores(session, user)
    rooms = session.exec(select(Room).where(Room.user_id == user.id).order_by(col(Room.sort_order), col(Room.id))).all()
    stars = session.exec(select(func.sum(Star.amount)).where(Star.person_id == jar)).one()
    return Cleaning(
        rooms=[RoomRead(**r.model_dump(), chores=[c for c in chores if c.room_id == r.id]) for r in rooms],
        stars=int(stars or 0),
    )


class Context(HabitContext):
    def saved(self) -> Cleaning:
        self.session.commit()
        return _cleaning(self.session, self.user)


@cleaning_api.get("", response_model=Cleaning)
def cleaning(c: Context = Depends()):
    return _cleaning(c.session, c.user)


@cleaning_api.get("/ideas", response_model=list[RoomIdea])
def ideas():
    """Ready-made rooms with common chores to start from."""
    return IDEAS


# ---------- Rooms ----------

@cleaning_api.post("/rooms", response_model=Cleaning, status_code=201)
def add_room(body: RoomCreate, c: Context = Depends()):
    last = c.session.exec(select(func.max(Room.sort_order)).where(Room.user_id == c.user.id)).one()
    room = Room(**body.model_dump(exclude={"chores"}), user_id=c.user.id, sort_order=(last or 0) + 1)
    c.session.add(room)
    c.session.flush()
    # Give each chore the emptiest day within its own rhythm, the soonest of those.
    busy = Counter(x.due for x in _chores(c.session, c.user))
    for chore in body.chores:
        days = [c.today + timedelta(days=n) for n in range(min(chore.every_days, SPREAD))]
        first = min(days, key=lambda d: (busy[d], d))
        busy[first] += 1
        c.session.add(Chore(**chore.model_dump(), user_id=c.user.id, room_id=room.id, added_on=c.today, moved_to=first))
    return c.saved()


@cleaning_api.patch("/rooms/{room_id}", response_model=Cleaning)
def update_room(room_id: int, body: RoomUpdate, c: Context = Depends()):
    room = c.get(Room, room_id, "Room")
    room.sqlmodel_update(body.model_dump(exclude_none=True))
    c.session.add(room)
    return c.saved()


def _forget_chores(session: Session, chore_ids) -> None:
    """Deletes chores and their days. The stars they earned stay in the jar."""
    session.exec(update(Star).where(col(Star.chore_id).in_(chore_ids)).values(chore_id=None))
    session.exec(delete(ChoreDone).where(col(ChoreDone.chore_id).in_(chore_ids)))
    session.exec(delete(Chore).where(col(Chore.id).in_(chore_ids)))


@cleaning_api.delete("/rooms/{room_id}", response_model=Cleaning)
def delete_room(room_id: int, c: Context = Depends()):
    """Deletes the room with its chores."""
    room = c.get(Room, room_id, "Room")
    _forget_chores(c.session, c.session.exec(select(Chore.id).where(Chore.room_id == room.id)).all())
    c.session.delete(room)
    return c.saved()


# ---------- Chores ----------

@cleaning_api.post("/chores", response_model=Cleaning, status_code=201)
def add_chore(body: ChoreCreate, c: Context = Depends()):
    c.get(Room, body.room_id, "Room")
    c.session.add(Chore(**body.model_dump(exclude={"due"}), user_id=c.user.id, added_on=c.today, moved_to=body.due))
    return c.saved()


@cleaning_api.patch("/chores/{chore_id}", response_model=Cleaning)
def update_chore(chore_id: int, body: ChoreUpdate, c: Context = Depends()):
    chore = c.get(Chore, chore_id, "Chore")
    changes = body.model_dump(exclude_none=True)
    if "room_id" in changes:
        c.get(Room, changes["room_id"], "Room")
    due = changes.pop("due", None)
    if due is not None:
        chore.moved_to = due
        chore.moved_after = c.session.exec(select(func.max(ChoreDone.day)).where(ChoreDone.chore_id == chore.id)).one()
    chore.sqlmodel_update(changes)
    c.session.add(chore)
    return c.saved()


@cleaning_api.delete("/chores/{chore_id}", response_model=Cleaning)
def delete_chore(chore_id: int, c: Context = Depends()):
    _forget_chores(c.session, [c.get(Chore, chore_id, "Chore").id])
    return c.saved()


@cleaning_api.put("/chores/{chore_id}/days/{day}", response_model=Cleaning)
def set_day(chore_id: int, day: date, body: ChoreDaySet, c: Context = Depends()):
    """Tick a chore as done on a day, or untick it. Sending the same again changes nothing."""
    chore = c.get(Chore, chore_id, "Chore")
    if day > c.today:
        raise HTTPException(422, "That day hasn't come yet")
    if day < c.today - timedelta(days=366):
        raise HTTPException(422, "That's more than a year ago")
    row = c.session.exec(select(ChoreDone).where(ChoreDone.chore_id == chore.id, ChoreDone.day == day)).first()
    jar = _my_jar(c.session, c.user)
    if body.done and row is None:
        c.session.add(ChoreDone(user_id=c.user.id, chore_id=chore.id, day=day))
        if chore.stars:
            c.session.add(Star(
                user_id=c.user.id, person_id=jar, amount=chore.stars, day=day,
                text=chore.title, chore_id=chore.id,
            ))
    elif not body.done and row is not None:
        c.session.delete(row)
        c.session.exec(delete(Star).where(col(Star.chore_id) == chore.id, col(Star.day) == day))
    return c.saved()


def forget_user_cleaning(session: Session, user_id: int) -> None:
    for model in (ChoreDone, Chore, Room):
        session.exec(delete(model).where(col(model.user_id) == user_id))
