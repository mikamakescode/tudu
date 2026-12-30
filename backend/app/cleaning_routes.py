"""The cleaning schedule: chores by room, each with its own rhythm.

A chore is due a number of days after it was last done, not on fixed dates. A missed week
therefore never piles up: it stays one chore, a little late, and starts over once it's done.
Each tick puts the chore's stars in your own jar, the one from Habits.

A room, or a single chore, can be shared with other accounts. They tick it like their own, and
the stars go to whoever did it. Only the owner changes, deletes or shares it.
"""

from collections import Counter
from datetime import date, timedelta

from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy import func
from sqlalchemy.exc import IntegrityError
from sqlmodel import Session, col, delete, select, update

from . import push
from .auth import require_auth
from .cleaning_ideas import IDEAS
from .cleaning_models import (
    Chore,
    ChoreCreate,
    ChoreDaySet,
    ChoreDone,
    ChoreFields,
    ChoreRead,
    ChoreShare,
    ChoreUpdate,
    Cleaning,
    Room,
    RoomCreate,
    RoomIdea,
    RoomRead,
    RoomShare,
    RoomUpdate,
    SharePeople,
)
from .db import get_session
from .habit_models import Person, Star
from .habit_routes import Context as HabitContext
from .habit_routes import _me
from .i18n import N_, tr
from .models import ChatPerson, User

cleaning_api = APIRouter(prefix="/api/cleaning", dependencies=[Depends(require_auth)])

HISTORY = 12
# New chores are spread over at most this many days.
SPREAD = 28


def due_day(chore: Chore, last: date | None) -> date:
    if chore.moved_to is not None and chore.moved_after == last:
        return chore.moved_to
    return last + timedelta(days=chore.every_days) if last else chore.added_on


def once(chore: Chore, last: date | None) -> dict:
    """The time and minutes set for the coming time, unless it was done since."""
    fits = chore.once_after == last
    return {"time": chore.once_time if fits else None, "minutes": chore.once_minutes if fits else None}


def _visible(user: User):
    """Your own chores, and those shared with you."""
    return (
        (Chore.user_id == user.id)
        | col(Chore.room_id).in_(select(RoomShare.room_id).where(RoomShare.user_id == user.id))
        | col(Chore.id).in_(select(ChoreShare.chore_id).where(ChoreShare.user_id == user.id))
    )


def _shared_with(session: Session, share, key, owned) -> dict[int, list[ChatPerson]]:
    """The accounts each of your own rooms or chores is shared with."""
    found: dict[int, list[ChatPerson]] = {}
    for row_id, user_id, name in session.exec(
        select(key, User.id, User.username).where(share.user_id == User.id, col(key).in_(owned)).order_by(col(User.username))
    ).all():
        found.setdefault(row_id, []).append(ChatPerson(id=user_id, username=name))
    return found


def _chores(session: Session, user: User) -> list[ChoreRead]:
    done: dict[int, dict[date, str]] = {}
    for chore_id, day, by, name in session.exec(
        select(ChoreDone.chore_id, ChoreDone.day, User.id, User.username)
        .where(ChoreDone.user_id == User.id, col(ChoreDone.chore_id).in_(select(Chore.id).where(_visible(user))))
        .order_by(col(ChoreDone.day).desc())
    ).all():
        done.setdefault(chore_id, {})[day] = "" if by == user.id else name
    people = _shared_with(session, ChoreShare, ChoreShare.chore_id, select(Chore.id).where(Chore.user_id == user.id))
    chores = []
    for c in session.exec(select(Chore).where(_visible(user)).order_by(col(Chore.id))).all():
        by = done.get(c.id, {})
        days = list(by)
        last = days[0] if days else None
        chores.append(ChoreRead(
            **c.model_dump(), due=due_day(c, last), **once(c, last), done=days[:HISTORY],
            done_by={d: by[d] for d in days[:HISTORY] if by[d]}, people=people.get(c.id, []),
        ))
    return chores


def _my_jar(session: Session, user: User) -> int:
    """The person whose jar the stars go into."""
    _me(session, user)
    return session.exec(select(Person.id).where(Person.user_id == user.id, Person.is_me == True).order_by(col(Person.id))).first()  # noqa: E712


def _cleaning(session: Session, user: User) -> Cleaning:
    jar = _my_jar(session, user)
    chores = _chores(session, user)
    people = _shared_with(session, RoomShare, RoomShare.room_id, select(Room.id).where(Room.user_id == user.id))
    shared = select(RoomShare.room_id).where(RoomShare.user_id == user.id)
    # Your own rooms first, then those of others.
    rooms = session.exec(
        select(Room, User.username)
        .where(
            Room.user_id == User.id,
            (Room.user_id == user.id) | col(Room.id).in_(shared) | col(Room.id).in_({c.room_id for c in chores}),
        )
        .order_by(col(Room.user_id) != user.id, col(User.username), col(Room.sort_order), col(Room.id))
    ).all()
    stars = session.exec(select(func.sum(Star.amount)).where(Star.person_id == jar)).one()
    return Cleaning(
        rooms=[
            RoomRead(
                **r.model_dump(), owner="" if r.user_id == user.id else name, people=people.get(r.id, []),
                chores=[c for c in chores if c.room_id == r.id],
            )
            for r, name in rooms
        ],
        stars=int(stars or 0),
    )


class Context(HabitContext):
    def saved(self) -> Cleaning:
        self.session.commit()
        return _cleaning(self.session, self.user)

    def chore(self, chore_id: int) -> Chore:
        """One of your own chores, or one shared with you."""
        chore = self.session.exec(select(Chore).where(Chore.id == chore_id, _visible(self.user))).first()
        if chore is None:
            raise HTTPException(404, tr("Chore not found"))
        return chore

    def share(self, share, key, row_id: int, wanted: set[int]) -> set[int]:
        """Share a room or chore with exactly these accounts. Returns the new ones."""
        wanted = wanted - {self.user.id}
        if set(self.session.exec(select(User.id).where(col(User.id).in_(wanted)))) != wanted:
            raise HTTPException(404, tr("There's no such account"))
        now = set(self.session.exec(select(share.user_id).where(key == row_id)))
        self.session.exec(delete(share).where(key == row_id, col(share.user_id).in_(now - wanted)))
        for uid in wanted - now:
            self.session.add(share(**{key.key: row_id, "user_id": uid}))
        return wanted - now

    def tell(self, new: set[int], title: str, body: str) -> None:
        for uid in new:
            push.send_to(self.session, uid, lambda: {"title": title, "body": tr(body, name=self.user.username), "tag": "cleaning-shared", "url": "#/cleaning"})


@cleaning_api.get("", response_model=Cleaning)
def cleaning(c: Context = Depends()):
    return _cleaning(c.session, c.user)


@cleaning_api.get("/ideas", response_model=list[RoomIdea])
def ideas():
    """Ready-made rooms with common chores to start from."""
    return [
        RoomIdea(kind=i.kind, name=tr(i.name), icon=i.icon, chores=[ChoreFields(title=tr(c.title), every_days=c.every_days) for c in i.chores])
        for i in IDEAS
    ]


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
    room = c.get(Room, room_id, N_("Room"))
    room.sqlmodel_update(body.model_dump(exclude_none=True))
    c.session.add(room)
    return c.saved()


def _forget_chores(session: Session, chore_ids) -> None:
    """Deletes chores and their days. The stars they earned stay in the jar."""
    session.exec(update(Star).where(col(Star.chore_id).in_(chore_ids)).values(chore_id=None))
    session.exec(delete(ChoreDone).where(col(ChoreDone.chore_id).in_(chore_ids)))
    session.exec(delete(ChoreShare).where(col(ChoreShare.chore_id).in_(chore_ids)))
    session.exec(delete(Chore).where(col(Chore.id).in_(chore_ids)))


@cleaning_api.delete("/rooms/{room_id}", response_model=Cleaning)
def delete_room(room_id: int, c: Context = Depends()):
    """Deletes the room with its chores."""
    room = c.get(Room, room_id, N_("Room"))
    _forget_chores(c.session, c.session.exec(select(Chore.id).where(Chore.room_id == room.id)).all())
    c.session.exec(delete(RoomShare).where(RoomShare.room_id == room.id))
    c.session.delete(room)
    return c.saved()


@cleaning_api.put("/rooms/{room_id}/people", response_model=Cleaning)
def share_room(room_id: int, body: SharePeople, c: Context = Depends()):
    """Which accounts here share all chores in the room, also those added later."""
    room = c.get(Room, room_id, N_("Room"))
    new = c.share(RoomShare, RoomShare.room_id, room.id, set(body.user_ids))
    answer = c.saved()
    c.tell(new, room.name, N_("{name} shares the cleaning of this room with you."))
    return answer


@cleaning_api.delete("/rooms/{room_id}/people/me", response_model=Cleaning)
def leave_room(room_id: int, c: Context = Depends()):
    """Stop sharing someone else's room, and any single chores in it."""
    theirs = select(Chore.id).where(Chore.room_id == room_id)
    c.session.exec(delete(RoomShare).where(RoomShare.room_id == room_id, RoomShare.user_id == c.user.id))
    c.session.exec(delete(ChoreShare).where(ChoreShare.user_id == c.user.id, col(ChoreShare.chore_id).in_(theirs)))
    return c.saved()


# ---------- Chores ----------

@cleaning_api.post("/chores", response_model=Cleaning, status_code=201)
def add_chore(body: ChoreCreate, c: Context = Depends()):
    c.get(Room, body.room_id, N_("Room"))
    c.session.add(Chore(
        **body.model_dump(exclude={"due", "time", "minutes"}), user_id=c.user.id, added_on=c.today,
        moved_to=body.due, once_time=body.time, once_minutes=body.minutes,
    ))
    return c.saved()


@cleaning_api.patch("/chores/{chore_id}", response_model=Cleaning)
def update_chore(chore_id: int, body: ChoreUpdate, c: Context = Depends()):
    """Change a chore. Someone it is shared with can only move its next time, or give it a time."""
    chore = c.chore(chore_id)
    timing = body.model_dump(include={"time", "minutes"}, exclude_unset=True)
    changes = body.model_dump(exclude={"time", "minutes"}, exclude_none=True)
    if chore.user_id != c.user.id and changes.keys() - {"due"}:
        raise HTTPException(403, tr("Only the owner can change this chore"))
    if "room_id" in changes:
        c.get(Room, changes["room_id"], N_("Room"))
    due = changes.pop("due", None)
    last = c.session.exec(select(func.max(ChoreDone.day)).where(ChoreDone.chore_id == chore.id)).one()
    if due is not None:
        chore.moved_to = due
        chore.moved_after = last
    if timing:
        # Only one of the two may be sent: the other stays as it is now.
        now = once(chore, last) | timing
        chore.once_time, chore.once_minutes, chore.once_after = now["time"], now["minutes"], last
    chore.sqlmodel_update(changes)
    c.session.add(chore)
    return c.saved()


@cleaning_api.delete("/chores/{chore_id}", response_model=Cleaning)
def delete_chore(chore_id: int, c: Context = Depends()):
    _forget_chores(c.session, [c.get(Chore, chore_id, N_("Chore")).id])
    return c.saved()


@cleaning_api.put("/chores/{chore_id}/people", response_model=Cleaning)
def share_chore(chore_id: int, body: SharePeople, c: Context = Depends()):
    """Which accounts here share this one chore."""
    chore = c.get(Chore, chore_id, N_("Chore"))
    new = c.share(ChoreShare, ChoreShare.chore_id, chore.id, set(body.user_ids))
    answer = c.saved()
    c.tell(new, chore.title, N_("{name} shares this chore with you."))
    return answer


@cleaning_api.put("/chores/{chore_id}/days/{day}", response_model=Cleaning)
def set_day(chore_id: int, day: date, body: ChoreDaySet, c: Context = Depends()):
    """Tick a chore as done on a day, or untick it. Sending the same again changes nothing.

    A shared chore is done once a day: the first to tick it gets the stars.
    """
    chore = c.chore(chore_id)
    if day > c.today:
        raise HTTPException(422, tr("That day hasn't come yet"))
    if day < c.today - timedelta(days=366):
        raise HTTPException(422, tr("That's more than a year ago"))
    row = c.session.exec(select(ChoreDone).where(ChoreDone.chore_id == chore.id, ChoreDone.day == day)).first()
    jar = _my_jar(c.session, c.user)
    if body.done and row is None:
        c.session.add(ChoreDone(user_id=c.user.id, chore_id=chore.id, day=day))
        if chore.stars:
            c.session.add(Star(
                user_id=c.user.id, person_id=jar, amount=chore.stars, day=day,
                text=chore.title, chore_id=chore.id,
            ))
        try:
            c.session.flush()
        except IntegrityError:
            # Someone it is shared with ticked it at the very same moment.
            c.session.rollback()
    elif not body.done and row is not None:
        if c.user.id not in (row.user_id, chore.user_id):
            raise HTTPException(409, tr("Someone else did this one, so only they or the owner can take it away"))
        c.session.delete(row)
        c.session.exec(delete(Star).where(col(Star.chore_id) == chore.id, col(Star.day) == day))
    return c.saved()


def forget_user_cleaning(session: Session, user_id: int) -> None:
    rooms = session.exec(select(Room.id).where(Room.user_id == user_id)).all()
    session.exec(delete(RoomShare).where(col(RoomShare.room_id).in_(rooms) | (RoomShare.user_id == user_id)))
    session.exec(delete(ChoreShare).where(ChoreShare.user_id == user_id))
    _forget_chores(session, session.exec(select(Chore.id).where(Chore.user_id == user_id)).all())
    # What they did in other people's rooms stays done.
    owner = select(Chore.user_id).where(Chore.id == ChoreDone.chore_id).scalar_subquery()
    session.exec(update(ChoreDone).where(col(ChoreDone.user_id) == user_id).values(user_id=owner))
    session.exec(delete(Room).where(col(Room.user_id) == user_id))
