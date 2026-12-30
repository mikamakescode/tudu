"""The endpoints of the helper in Gather, and carrying out what the person picked.

/api/gather-helper asks the AI (see gather_ai.py) and saves nothing. The proposals the person
keeps come back to /api/gatherings (a new event) or /api/gatherings/{id}/apply. Applying answers
with the proposals that undo it again.
"""

from datetime import date, timedelta
from typing import Any

from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel, Field, ValidationError, field_validator
from sqlmodel import Session, SQLModel, col, delete, select

from . import gather_ai, gather_routes
from . import plants as ai
from .auth import require_auth
from .db import get_session
from .gather_ai import EventDraft, HelperAnswer, PlanView, Said
from .gather_routes import LINES, add_line, add_plan, change_gathering, change_line, plan_day, remove_line, set_due
from .i18n import tr
from .models import (
    ChecklistFields,
    Gathering,
    GatheringChecklist,
    GatheringRead,
    GatheringUpdate,
    PlanTask,
    Proposal,
    Task,
    TaskLabel,
    User,
    _check_time,
    utcnow,
)
from .routes import LocalDate, _local_today

helper_api = APIRouter(prefix="/api", dependencies=[Depends(require_auth)])


class HelperAsk(BaseModel):
    """The whole conversation each time: nothing of it is kept on the server."""
    messages: list[Said] = Field(min_length=1, max_length=60)
    # The event it is about; empty while planning a new one.
    gathering_id: int | None = None
    # For a new event: what is known, whether to draft the plan now, and the draft to change.
    event: EventDraft = EventDraft()
    draft: bool = False
    plan: list[Proposal] = Field(default=[], max_length=300)


class HelperState(BaseModel):
    # Whether there is an AI server to ask.
    ready: bool


@helper_api.get("/gather-helper", response_model=HelperState)
def helper_state():
    return HelperState(ready=ai.ai_configured())


@helper_api.post("/gather-helper", response_model=HelperAnswer)
async def ask_helper(
    body: HelperAsk, session: Session = Depends(get_session), user: User = Depends(require_auth), x_local_date: str | None = LocalDate
):
    today = _local_today(x_local_date)
    try:
        if body.gathering_id is not None:
            return await gather_ai.suggest(body.messages, _view(session, user, body.gathering_id), today)
        if body.draft:
            return await gather_ai.draft(body.messages, body.event, body.plan, today)
        return await gather_ai.ask(body.messages, body.event, today)
    except ai.AIError as e:
        raise HTTPException(502, str(e)) from None


# ---------- The plan as the AI sees it ----------

def _view(session: Session, user: User, gathering_id: int) -> PlanView:
    """Without phone numbers, booking numbers, links, notes and what guests wrote to the host."""
    g = gather_routes.get_gathering(gathering_id, session, user)
    event = {k: (v.isoformat() if isinstance(v := getattr(g, k), date) else v or "") for _, keys in gather_ai.EVENT_GROUPS for k in keys}
    head = [f"Event: {g.title} ({g.kind})"]
    if g.start_date:
        head.append(f"Day: {g.start_date:%A} {event['start_date']}" + (f" to {g.end_date:%A} {event['end_date']}" if g.end_date else ""))
    else:
        head.append("Day: not decided yet")
    head += [f"{name}: {v}" for name, v in (
        ("Starts at", g.start_time), ("Ends at", g.end_time), ("Food on the table at", g.serve_time), ("Where", g.place),
        ("Budget", f"{g.budget:g} {g.currency}" if g.budget else ""),
        ("Expected to cost", f"{g.totals.expected:g} {g.currency}" if g.totals.expected else ""),
        ("Planned together with", ", ".join(m.username for m in g.members if not m.me)),
    ) if v]
    replies = {"": "not invited yet", "invited": "no answer yet", "yes": "coming", "maybe": "maybe", "no": "can't come"}
    for x in g.guests[:150]:
        diet = ", ".join(d if d in ("vegetarian", "vegan") else f"no {d}" for d in x.diet)
        note = f' (note: "{x.note[:200]}")' if x.note else ""
        head.append(f"Guest: {x.name}{f' × {x.people}' if x.people > 1 else ''}, {replies[x.reply]}{f', {diet}' if diet else ''}{note}")
    head += [f"Cost: {c.title}{', paid' if c.paid else ', booked' if c.booked else ''}" for c in g.costs[:50]]
    view = PlanView(head=head, event=event)

    def put(letter: str, row: Any, fields: dict[str, Any], on: str = "", day: int | None = None, done: bool = False, fixed: bool = False) -> None:
        code = f"{letter}{row.id}"
        view.lines[code] = (gather_ai.CODES[letter], on, day, fields)
        if done:
            view.done.append(code)
        if done or fixed:
            view.fixed.append(code)

    def pick(row: Any, *names: str) -> dict[str, Any]:
        return {n: getattr(row, n) for n in names}

    tasks = session.exec(
        select(Task).where(Task.gathering_id == g.id, Task.user_id == user.id, Task.parent_id == None)  # noqa: E711
        .order_by(col(Task.due_date).is_(None), col(Task.due_date), col(Task.id))
    ).all()
    for t in tasks[:120]:
        days = (t.due_date - g.start_date).days if t.due_date and g.start_date else t.gathering_days
        put("T", t, {"title": t.title, "days": days, "time": t.due_time, "minutes": t.duration_min}, done=t.done, fixed=t.recurrence is not None)
    for t in g.others_tasks[:60]:
        put("T", t, {"title": t.title, "who": t.username}, done=t.done, fixed=True)
    for m in [m for m in g.moments if not m.idea][:120]:
        day = (m.day - g.start_date).days if m.day and g.start_date else 0
        put("P", m, pick(m, *gather_ai.FIELDS["moments"]), day=day, done=m.done, fixed=bool(m.ref or m.end_day))
    for x in g.lists:
        for c in x.checks[:100]:
            put("C", c, pick(c, *gather_ai.FIELDS["checks"]), on=x.title, done=c.done)
    for d in g.dishes[:60]:
        put("D", d, pick(d, *gather_ai.FIELDS["dishes"]))
    for s in g.supplies[:150]:
        # What a guest offered to bring stays as it is.
        put("S", s, pick(s, *gather_ai.FIELDS["supplies"]), done=s.done, fixed=s.guest_id is not None)
    for p in g.packing[:150]:
        put("K", p, pick(p, *gather_ai.FIELDS["packing"]), done=p.done)
    return view


# ---------- Carrying out what was picked ----------

class TaskChange(BaseModel):
    title: str | None = Field(default=None, min_length=1, max_length=500)
    days: int | None = Field(default=None, ge=-1500, le=400)
    # For undoing: the day it had, whatever the distance.
    due_date: date | None = None
    time: str | None = Field(default=None, max_length=5)
    minutes: int | None = Field(default=None, ge=1, le=1440)

    @field_validator("time")
    @classmethod
    def _v_time(cls, v):
        return _check_time(v)


def _task(session: Session, g: Gathering, user: User, task_id: int | None) -> Task | None:
    t = session.get(Task, task_id) if task_id else None
    return t if t is not None and t.gathering_id == g.id and t.user_id == user.id else None


def _change_task(session: Session, g: Gathering, t: Task, p: Proposal, today: date) -> Proposal:
    given = TaskChange.model_validate({k: v for k, v in p.fields.items() if k in TaskChange.model_fields}).model_dump(exclude_unset=True)
    old = {"title": t.title, "time": t.due_time, "minutes": t.duration_min, "days": t.gathering_days, "due_date": t.due_date.isoformat() if t.due_date else None}
    if given.get("title"):
        t.title = given["title"]
    if "time" in given:
        t.due_time = given["time"]
    if "minutes" in given:
        t.duration_min = given["minutes"]
    if "days" in given:
        t.gathering_days = given["days"]
        if "due_date" not in given and given["days"] is not None:
            set_due(session, t, plan_day(g, given["days"], today))
    if "due_date" in given:
        set_due(session, t, given["due_date"])
    t.updated_at = utcnow()
    session.add(t)
    keep = set(given) | ({"due_date"} if "days" in given else set())
    return Proposal(op="change", part="tasks", id=t.id, fields={k: old[k] for k in keep}, text=t.title)


def _values(row: SQLModel, names: Any) -> dict[str, Any]:
    """A line's fields, the way they are sent."""
    kept = row.model_dump(mode="json", include=set(names))
    # Words are stored as "a,b".
    return {k: [w for w in v.split(",") if w] if k in ("contains", "diet") else v for k, v in kept.items()}


def _checklist(session: Session, g: Gathering, name: str, undo: list[Proposal]) -> int:
    name = name.strip()[:100] or tr("Checklist")
    for x in session.exec(select(GatheringChecklist).where(GatheringChecklist.gathering_id == g.id)):
        if x.title.casefold() == name.casefold():
            return x.id
    made = add_line(session, g, "lists", ChecklistFields(title=name))
    undo.append(Proposal(op="remove", part="lists", id=made.id, text=name))
    return made.id


def _add(session: Session, g: Gathering, p: Proposal, undo: list[Proposal]) -> None:
    new, changes = LINES[p.part][1:]
    fields = dict(p.fields)
    if p.part == "checks":
        fields["list_id"] = _checklist(session, g, p.list, undo)
    if p.part == "moments" and p.day:
        if g.start_date and g.end_date:
            fields["day"] = min(g.start_date + timedelta(days=p.day), g.end_date).isoformat()
        elif not g.start_date:
            # Without a date there is nowhere to keep the day but in the words.
            fields["title"] = tr("Day {n}: {title}", n=p.day + 1, title=fields.get("title", ""))[:300]
    row = add_line(session, g, p.part, new.model_validate(fields))
    # Something that was ticked, or had its place on a checklist, gets that back when it is put back.
    kept = {k: fields[k] for k in ("done", "position") if fields.get(k) and k in changes.model_fields}
    if kept:
        change_line(session, g, p.part, row.id, changes.model_validate(kept))
    undo.append(Proposal(op="remove", part=p.part, id=row.id, text=p.text))


def _change_event(session: Session, g: Gathering, p: Proposal, today: date) -> Proposal:
    fields = {k: v for k, v in p.fields.items() if k in EVENT_FIELDS}
    before = g.model_dump(mode="json", include=set(fields) | ({"end_date"} if "start_date" in fields else set()))
    if "parts" in before:
        before["parts"] = [x for x in g.parts.split(",") if x]
    change_gathering(session, g, GatheringUpdate.model_validate(fields), today)
    return Proposal(op="change", part="event", fields=before, text=p.text)


def _apply(session: Session, g: Gathering, user: User, proposals: list[Proposal], today: date) -> list[Proposal]:
    undo: list[Proposal] = []
    tasks = []
    for p in proposals:
        if p.part == "event":
            undo.append(_change_event(session, g, p, today))
            continue
        if p.part != "tasks" and p.part not in LINES:
            raise HTTPException(422, tr("There is no list called {part}", part=p.part))
        if p.op == "add":
            if p.part == "tasks":
                tasks.append(PlanTask.model_validate({k: v for k, v in p.fields.items() if k in PlanTask.model_fields}))
            else:
                _add(session, g, p, undo)
            continue
        # What is gone in the meantime needn't be changed or removed.
        if p.part == "tasks":
            t = _task(session, g, user, p.id)
            if t is not None and p.op == "change":
                undo.append(_change_task(session, g, t, p, today))
            elif t is not None:
                session.exec(delete(TaskLabel).where(col(TaskLabel.task_id) == t.id))
                session.delete(t)
            continue
        model, new, changes = LINES[p.part]
        row = session.get(model, p.id) if p.id else None
        if row is None or row.gathering_id != g.id:
            continue
        if p.op == "change":
            fields = {k: v for k, v in p.fields.items() if k in changes.model_fields}
            old = _values(row, {*fields, *({"end_time", "minutes"} if p.part == "moments" else ())})
            change_line(session, g, p.part, row.id, changes.model_validate(fields))
            undo.append(Proposal(op="change", part=p.part, id=row.id, fields=old, text=p.text))
        else:
            on = session.get(GatheringChecklist, row.list_id) if p.part == "checks" else None
            old = _values(row, {*new.model_fields, "done", "position"} & set(model.model_fields))
            remove_line(session, g, p.part, row.id)
            # A checklist only goes this way when it was just made, and then its lines go too.
            if p.part != "lists":
                undo.append(Proposal(op="add", part=p.part, list=on.title if on else "", fields=old, text=p.text))
    if tasks:
        made = add_plan(session, g, user, tasks, today)
        session.flush()
        undo += [Proposal(op="remove", part="tasks", id=t.id, text=t.title) for t in made]

    # Show the parts that got something.
    if any("parts" in p.fields for p in proposals if p.part == "event"):
        return undo  # it says itself what to show
    now = [x for x in g.parts.split(",") if x]
    wanted = {*now, *(gather_ai.PART_OF[p.part] for p in proposals if p.op == "add" and p.part in gather_ai.PART_OF)}
    if "trip" in now:
        wanted -= {"programme"} - set(now)  # a trip shows its programme anyway
    if wanted != set(now):
        change_gathering(session, g, GatheringUpdate(parts=list(wanted)), today)
        undo.append(Proposal(op="change", part="event", fields={"parts": now}, text=tr("What it has")))
    return undo


# What a proposal for the event may change.
EVENT_FIELDS = ("title", "start_date", "end_date", "start_time", "end_time", "serve_time", "place", "parts")


def apply(session: Session, g: Gathering, user: User, proposals: list[Proposal], today: date) -> list[Proposal]:
    """Carry these out in this order, without committing. Answers with what undoes them."""
    try:
        return _apply(session, g, user, proposals, today)[::-1]
    except ValidationError as e:
        first = e.errors()[0]
        raise HTTPException(422, f"{'.'.join(str(x) for x in first['loc'])}: {first['msg']}") from None


class ApplyBody(BaseModel):
    proposals: list[Proposal] = Field(min_length=1, max_length=400)


class Applied(BaseModel):
    gathering: GatheringRead
    undo: list[Proposal]


@helper_api.post("/gatherings/{gathering_id}/apply", response_model=Applied)
def apply_proposals(
    gathering_id: int, body: ApplyBody, session: Session = Depends(get_session), user: User = Depends(require_auth), x_local_date: str | None = LocalDate
):
    g = gather_routes._get(session, user, gathering_id)
    undo = apply(session, g, user, body.proposals, _local_today(x_local_date))
    return Applied(gathering=gather_routes._save(session, g, user), undo=undo)
