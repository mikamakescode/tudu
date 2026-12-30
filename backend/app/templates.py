"""Reusable plans: one appointment, or a sequence of appointments and tasks placed relative to a day.

For example "Holiday": pack (task, 2 days before), passport check (task, 7 days before),
flight (appointment, on the day at 10:00 for 3 hours). Applying a plan to a date makes
ordinary appointments and tasks, so they show everywhere like anything else.
"""

import json
from typing import Literal

from fastapi import APIRouter, Depends, HTTPException, Response, status
from pydantic import BaseModel, Field
from sqlmodel import Session, select

from .auth import require_auth
from .db import get_session
from .i18n import tr
from .models import PlanTemplate, User, utcnow

templates_api = APIRouter(prefix="/api/templates", dependencies=[Depends(require_auth)])


class PlanItem(BaseModel):
    type: Literal["event", "task"] = "event"
    title: str = Field(min_length=1, max_length=500)
    # Days from the day the plan is used for (negative: before it).
    offset_days: int = Field(default=0, ge=-366, le=366)
    # "HH:MM", or empty for all day (appointments) / no time (tasks).
    time: str = Field(default="", pattern=r"^(|([01]\d|2[0-3]):[0-5]\d)$")
    minutes: int = Field(default=60, ge=5, le=14 * 24 * 60)
    location: str = Field(default="", max_length=1000)
    description: str = Field(default="", max_length=5000)
    # Extra appointment fields, as the calendar API takes them (colour, categories, alarms, travel...).
    extra: dict = Field(default_factory=dict)


class PlanBody(BaseModel):
    name: str = Field(min_length=1, max_length=200)
    items: list[PlanItem] = Field(min_length=1, max_length=50)


ALLOWED_EXTRA = {
    "rrule", "alarms", "status", "priority", "private", "color", "categories", "url", "meeting", "icon",
    "travel_before", "travel_after", "project_id", "attachments",
}


def _read(t: PlanTemplate) -> dict:
    try:
        items = json.loads(t.items_json or "[]")
    except ValueError:
        items = []
    return {"id": t.id, "name": t.name, "items": items}


def _store(t: PlanTemplate, body: PlanBody) -> None:
    items = []
    for it in body.items:
        d = it.model_dump()
        d["extra"] = {k: v for k, v in it.extra.items() if k in ALLOWED_EXTRA}
        items.append(d)
    data = json.dumps(items)
    if len(data) > 200_000:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, tr("That plan is too big"))
    t.name = body.name.strip()
    t.items_json = data
    t.updated_at = utcnow()


def _mine(session: Session, user: User, tid: int) -> PlanTemplate:
    t = session.get(PlanTemplate, tid)
    if t is None or t.user_id != user.id:
        raise HTTPException(status.HTTP_404_NOT_FOUND, tr("Not found"))
    return t


@templates_api.get("")
def list_templates(user: User = Depends(require_auth), session: Session = Depends(get_session)):
    rows = session.exec(select(PlanTemplate).where(PlanTemplate.user_id == user.id).order_by(PlanTemplate.name)).all()
    return [_read(t) for t in rows]


@templates_api.post("", status_code=201)
def add_template(body: PlanBody, user: User = Depends(require_auth), session: Session = Depends(get_session)):
    if len(session.exec(select(PlanTemplate).where(PlanTemplate.user_id == user.id)).all()) >= 200:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, tr("You have 200 plans already"))
    t = PlanTemplate(user_id=user.id, name="")
    _store(t, body)
    session.add(t)
    session.commit()
    session.refresh(t)
    return _read(t)


@templates_api.put("/{tid}")
def change_template(tid: int, body: PlanBody, user: User = Depends(require_auth), session: Session = Depends(get_session)):
    t = _mine(session, user, tid)
    _store(t, body)
    session.add(t)
    session.commit()
    return _read(t)


@templates_api.delete("/{tid}", status_code=204)
def delete_template(tid: int, user: User = Depends(require_auth), session: Session = Depends(get_session)):
    session.delete(_mine(session, user, tid))
    session.commit()
    return Response(status_code=204)
