"""The /api/gatherings endpoints: planning parties, dinners, trips and other events.

This is the Gather tab. A gathering has guests, supplies (things to buy or
bring, with costs), moments (the programme) and tasks. The tasks are ordinary
ones with gathering_id set, so they show up in Today, Week and the Calendar.
Every change to a guest, supply or moment answers with the whole gathering.
"""

from datetime import timedelta

from fastapi import APIRouter, Depends, HTTPException, Response
from sqlmodel import Session, SQLModel, col, select

from .auth import require_auth
from .db import get_session
from .models import (
    Gathering,
    GatheringCreate,
    GatheringGuest,
    GatheringMoment,
    GatheringRead,
    GatheringSupply,
    GatheringUpdate,
    GuestFields,
    GuestRead,
    GuestUpdate,
    MomentFields,
    MomentRead,
    MomentUpdate,
    SupplyFields,
    SupplyRead,
    SupplyUpdate,
    Task,
    User,
    utcnow,
)

gather_api = APIRouter(prefix="/api/gatherings", dependencies=[Depends(require_auth)])

PARTS = (GatheringGuest, GatheringSupply, GatheringMoment)


def _read_all(session: Session, gatherings: list[Gathering]) -> list[GatheringRead]:
    ids = [g.id for g in gatherings]
    rows: dict[type, dict[int, list]] = {}
    for model in PARTS:
        by: dict[int, list] = {}
        for row in session.exec(select(model).where(col(model.gathering_id).in_(ids)).order_by(col(model.id))):
            by.setdefault(row.gathering_id, []).append(row)
        rows[model] = by
    out = []
    for g in gatherings:
        # Moments in order of time; those without a time come last on their day.
        first = g.start_date.isoformat() if g.start_date else ""
        moments = sorted(
            rows[GatheringMoment].get(g.id, []),
            key=lambda m: (m.day.isoformat() if m.day else first, m.time or "99:99", m.id),
        )
        out.append(GatheringRead(
            **g.model_dump(),
            guests=[GuestRead(**x.model_dump()) for x in rows[GatheringGuest].get(g.id, [])],
            supplies=[SupplyRead(**x.model_dump()) for x in rows[GatheringSupply].get(g.id, [])],
            moments=[MomentRead(**x.model_dump()) for x in moments],
        ))
    return out


def _read(session: Session, g: Gathering) -> GatheringRead:
    return _read_all(session, [g])[0]


def _get(session: Session, user: User, gathering_id: int) -> Gathering:
    g = session.get(Gathering, gathering_id)
    if g is None or g.user_id != user.id:
        raise HTTPException(404, "Gathering not found")
    return g


def _check_dates(g: Gathering) -> None:
    if g.end_date is not None and g.start_date is None:
        raise HTTPException(422, "Pick the first day too")
    if g.end_date is not None and g.end_date < g.start_date:
        raise HTTPException(422, "The last day can't be before the first")


def _save(session: Session, g: Gathering) -> GatheringRead:
    g.updated_at = utcnow()
    session.add(g)
    session.commit()
    session.refresh(g)
    return _read(session, g)


@gather_api.get("", response_model=list[GatheringRead])
def list_gatherings(session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Soonest first; those without a date last."""
    found = session.exec(
        select(Gathering).where(Gathering.user_id == user.id)
        .order_by(col(Gathering.start_date).is_(None), col(Gathering.start_date), col(Gathering.id))
    ).all()
    return _read_all(session, list(found))


@gather_api.post("", response_model=GatheringRead, status_code=201)
def create_gathering(body: GatheringCreate, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    g = Gathering.model_validate(body.model_dump(exclude={"tasks"}), update={"user_id": user.id})
    _check_dates(g)
    session.add(g)
    session.flush()
    titles = [t.strip() for t in body.tasks if t.strip()]
    for i, title in enumerate(titles):
        session.add(Task(title=title[:500], gathering_id=g.id, user_id=user.id, sort_order=i + 1))
    return _save(session, g)


@gather_api.get("/{gathering_id}", response_model=GatheringRead)
def get_gathering(gathering_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    return _read(session, _get(session, user, gathering_id))


@gather_api.patch("/{gathering_id}", response_model=GatheringRead)
def update_gathering(
    gathering_id: int, body: GatheringUpdate, session: Session = Depends(get_session), user: User = Depends(require_auth)
):
    """Moving the first day moves the last day and the programme along with it."""
    g = _get(session, user, gathering_id)
    changes = body.model_dump(exclude_unset=True)
    before = g.start_date
    g.sqlmodel_update(changes)
    if before and g.start_date and g.start_date != before:
        shift = timedelta(days=(g.start_date - before).days)
        if g.end_date and "end_date" not in changes:
            g.end_date += shift
        for m in session.exec(select(GatheringMoment).where(GatheringMoment.gathering_id == g.id)):
            if m.day:
                m.day += shift
                session.add(m)
    if g.start_date is None and "end_date" not in changes:
        g.end_date = None
    _check_dates(g)
    return _save(session, g)


@gather_api.delete("/{gathering_id}", status_code=204)
def delete_gathering(
    gathering_id: int,
    keep_tasks: bool = False,
    session: Session = Depends(get_session),
    user: User = Depends(require_auth),
):
    """Deletes the gathering and its tasks (or, with keep_tasks, keeps them as ordinary tasks)."""
    g = _get(session, user, gathering_id)
    for task in session.exec(select(Task).where(Task.gathering_id == g.id)):
        if keep_tasks:
            task.gathering_id = None
            task.updated_at = utcnow()
            session.add(task)
        else:
            session.delete(task)
    for model in PARTS:
        for row in session.exec(select(model).where(model.gathering_id == g.id)):
            session.delete(row)
    session.delete(g)
    session.commit()
    return Response(status_code=204)


# ---------- Guests, supplies and moments ----------

def _add(session: Session, user: User, gathering_id: int, model: type, body: SQLModel) -> GatheringRead:
    g = _get(session, user, gathering_id)
    session.add(model(**body.model_dump(), gathering_id=g.id, user_id=user.id))
    return _save(session, g)


def _part(session: Session, g: Gathering, model: type, part_id: int):
    row = session.get(model, part_id)
    if row is None or row.gathering_id != g.id:
        raise HTTPException(404, "Not found")
    return row


def _change(session: Session, user: User, gathering_id: int, model: type, part_id: int, body: SQLModel) -> GatheringRead:
    g = _get(session, user, gathering_id)
    row = _part(session, g, model, part_id)
    row.sqlmodel_update(body.model_dump(exclude_unset=True))
    session.add(row)
    return _save(session, g)


def _remove(session: Session, user: User, gathering_id: int, model: type, part_id: int) -> GatheringRead:
    g = _get(session, user, gathering_id)
    session.delete(_part(session, g, model, part_id))
    return _save(session, g)


@gather_api.post("/{gathering_id}/guests", response_model=GatheringRead, status_code=201)
def add_guest(gathering_id: int, body: GuestFields, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    return _add(session, user, gathering_id, GatheringGuest, body)


@gather_api.patch("/{gathering_id}/guests/{part_id}", response_model=GatheringRead)
def update_guest(gathering_id: int, part_id: int, body: GuestUpdate, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    return _change(session, user, gathering_id, GatheringGuest, part_id, body)


@gather_api.delete("/{gathering_id}/guests/{part_id}", response_model=GatheringRead)
def delete_guest(gathering_id: int, part_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    return _remove(session, user, gathering_id, GatheringGuest, part_id)


@gather_api.post("/{gathering_id}/supplies", response_model=GatheringRead, status_code=201)
def add_supply(gathering_id: int, body: SupplyFields, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    return _add(session, user, gathering_id, GatheringSupply, body)


@gather_api.patch("/{gathering_id}/supplies/{part_id}", response_model=GatheringRead)
def update_supply(gathering_id: int, part_id: int, body: SupplyUpdate, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    return _change(session, user, gathering_id, GatheringSupply, part_id, body)


@gather_api.delete("/{gathering_id}/supplies/{part_id}", response_model=GatheringRead)
def delete_supply(gathering_id: int, part_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    return _remove(session, user, gathering_id, GatheringSupply, part_id)


@gather_api.post("/{gathering_id}/moments", response_model=GatheringRead, status_code=201)
def add_moment(gathering_id: int, body: MomentFields, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    return _add(session, user, gathering_id, GatheringMoment, body)


@gather_api.patch("/{gathering_id}/moments/{part_id}", response_model=GatheringRead)
def update_moment(gathering_id: int, part_id: int, body: MomentUpdate, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    return _change(session, user, gathering_id, GatheringMoment, part_id, body)


@gather_api.delete("/{gathering_id}/moments/{part_id}", response_model=GatheringRead)
def delete_moment(gathering_id: int, part_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    return _remove(session, user, gathering_id, GatheringMoment, part_id)
