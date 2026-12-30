"""The /api/gatherings endpoints: planning parties, dinners, trips and other events.

This is the Gather tab. A gathering has lists (guests, supplies, the programme, costs, dishes,
packing, days to vote on), each of which can be switched off, and tasks. The tasks are ordinary
ones with gathering_id set, so they show up in Today, Week and the Calendar; the ones from its
plan count in days from the first day and move along with it.

People with an account here can plan along (members): they see and change everything, and tasks
can be given to them. Every change to a line answers with the whole gathering.

The invitation that guests open without an account is in invitations.py.
"""

import json
from datetime import date, datetime, timedelta

from fastapi import APIRouter, Depends, HTTPException, Response
from sqlalchemy import delete, func
from sqlmodel import Session, SQLModel, col, select

from . import goal_history, push
from .auth import require_auth
from .db import get_session
from .gather_math import clashes, cooking_plan, settle, totals
from .gather_plans import PACKING, PLANS
from .i18n import everything, tr
from .models import (
    CheckFields,
    ChecklistFields,
    ChecklistRead,
    ChecklistUpdate,
    CheckRead,
    CheckUpdate,
    CostCreate,
    CostRead,
    CostUpdate,
    DateOptionFields,
    DateOptionRead,
    DateOptionUpdate,
    DishCreate,
    DishRead,
    DishUpdate,
    Gathering,
    GatheringCheck,
    GatheringChecklist,
    GatheringCost,
    GatheringCreate,
    GatheringDate,
    GatheringDish,
    GatheringGuest,
    GatheringMember,
    GatheringMoment,
    GatheringPack,
    GatheringRead,
    GatheringSupply,
    GatheringTask,
    GatheringTaskUpdate,
    GatheringTemplate,
    GatheringUpdate,
    GatheringVote,
    GuestCreate,
    GuestRead,
    GuestUpdate,
    MemberRead,
    MembersBody,
    MomentFields,
    MomentRead,
    MomentShift,
    MomentUpdate,
    PackingFields,
    PackingRead,
    PackingUpdate,
    PlanTask,
    SupplyFields,
    SupplyRead,
    SupplyUpdate,
    Task,
    TaskLabel,
    TemplateRead,
    TemplateSave,
    TemplateUse,
    User,
    as_utc,
    utcnow,
)
from .public_links import drop_link, find_link, make_link, new_key, read_link
from .routes import LocalDate, _local_today

gather_api = APIRouter(prefix="/api/gatherings", dependencies=[Depends(require_auth)])

LISTS = (GatheringGuest, GatheringSupply, GatheringMoment, GatheringChecklist, GatheringCheck, GatheringCost, GatheringDish, GatheringPack, GatheringDate, GatheringVote)
MAX_LINES = 1000  # in one list


def _csv(words: list[str]) -> str:
    return ",".join(words)


# ---------- Reading ----------

def _rows(session: Session, model: type, ids: list[int]) -> dict[int, list]:
    by: dict[int, list] = {i: [] for i in ids}
    q = select(model).where(col(model.gathering_id).in_(ids))
    if model is not GatheringVote:
        q = q.order_by(col(model.id))
    for row in session.exec(q):
        by[row.gathering_id].append(row)
    return by


def _read_all(session: Session, gatherings: list[Gathering], user: User) -> list[GatheringRead]:
    ids = [g.id for g in gatherings]
    rows = {model: _rows(session, model, ids) for model in LISTS}
    names = {u.id: u.username for u in session.exec(select(User))}
    members = {i: [] for i in ids}
    for m in session.exec(select(GatheringMember).where(col(GatheringMember.gathering_id).in_(ids)).order_by(col(GatheringMember.user_id))):
        members[m.gathering_id].append(m.user_id)
    others: dict[int, list[Task]] = {i: [] for i in ids}
    for t in session.exec(
        select(Task).where(col(Task.gathering_id).in_(ids), Task.user_id != user.id, Task.parent_id == None)  # noqa: E711
        .order_by(col(Task.done), col(Task.due_date).is_(None), col(Task.due_date), col(Task.id))
    ):
        others[t.gathering_id].append(t)

    out = []
    for g in gatherings:
        guests, dishes = rows[GatheringGuest][g.id], rows[GatheringDish][g.id]
        supplies, costs = rows[GatheringSupply][g.id], rows[GatheringCost][g.id]
        # Moments in order of time; those without a time come last on their day.
        first = g.start_date.isoformat() if g.start_date else ""
        moments = sorted(
            rows[GatheringMoment][g.id],
            key=lambda m: (m.idea, m.day.isoformat() if m.day else first, m.time or "99:99", m.id),
        )
        checks: dict[int, list[CheckRead]] = {}
        for x in sorted(rows[GatheringCheck][g.id], key=lambda x: (x.position, x.id)):
            checks.setdefault(x.list_id, []).append(CheckRead(**x.model_dump()))
        guest_names = {x.id: x.name for x in guests}
        votes: dict[tuple[int, str], list[str]] = {}
        for v in rows[GatheringVote][g.id]:
            if v.guest_id in guest_names:
                votes.setdefault((v.date_id, v.vote), []).append(guest_names[v.guest_id])
        dates = sorted(rows[GatheringDate][g.id], key=lambda d: (d.day, d.time or ""))
        people = [
            MemberRead(user_id=i, username=names.get(i, ""), owner=i == g.user_id, me=i == user.id) for i in (g.user_id, *members[g.id])
        ]
        sharers = json.loads(g.sharers)
        out.append(GatheringRead(
            **g.model_dump(exclude={"sharers"}),
            sharers=sharers,
            mine=g.user_id == user.id,
            members=people,
            link=read_link(find_link(session, "invitation", g.id)),
            guests=[GuestRead(**x.model_dump()) for x in guests],
            supplies=[SupplyRead(**x.model_dump()) for x in supplies],
            moments=[MomentRead(**{**x.model_dump(), "minutes": x.minutes or _length(x)}) for x in moments],
            lists=[ChecklistRead(**x.model_dump(), checks=checks.get(x.id, [])) for x in rows[GatheringChecklist][g.id]],
            costs=[CostRead(**x.model_dump()) for x in costs],
            dishes=[DishRead(**x.model_dump(), clashes=clashes(x, guests)) for x in dishes],
            packing=[PackingRead(**x.model_dump()) for x in rows[GatheringPack][g.id]],
            dates=[
                DateOptionRead(**d.model_dump(), **{v: votes.get((d.id, v), []) for v in ("yes", "maybe", "no")}) for d in dates
            ],
            cooking=cooking_plan(g, dishes),
            totals=totals(costs, supplies),
            settle=settle(costs, supplies, sharers),
            others_tasks=[
                GatheringTask(id=t.id, title=t.title, done=t.done, due_date=t.due_date, user_id=t.user_id, username=names.get(t.user_id, ""))
                for t in others[g.id]
            ],
        ))
    return out


def _is_member(session: Session, gathering_id: int, user_id: int) -> bool:
    return session.get(GatheringMember, (gathering_id, user_id)) is not None


def can_plan(session: Session, gathering_id: int, user: User) -> Gathering | None:
    """The gathering, if this person may see and change it."""
    g = session.get(Gathering, gathering_id)
    if g is None or (g.user_id != user.id and not _is_member(session, g.id, user.id)):
        return None
    return g


def _get(session: Session, user: User, gathering_id: int) -> Gathering:
    g = can_plan(session, gathering_id, user)
    if g is None:
        raise HTTPException(404, tr("Gathering not found"))
    return g


def _own(session: Session, user: User, gathering_id: int) -> Gathering:
    g = _get(session, user, gathering_id)
    if g.user_id != user.id:
        raise HTTPException(403, tr("Only the person who made this plan can do that"))
    return g


def _check_dates(g: Gathering) -> None:
    if g.end_date is not None and g.start_date is None:
        raise HTTPException(422, tr("Pick the first day too"))
    if g.end_date is not None and g.end_date < g.start_date:
        raise HTTPException(422, tr("The last day can't be before the first"))


def _save(session: Session, g: Gathering, user: User) -> GatheringRead:
    g.updated_at = utcnow()
    session.add(g)
    session.commit()
    session.refresh(g)
    return _read_all(session, [g], user)[0]


@gather_api.get("", response_model=list[GatheringRead])
def list_gatherings(session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """The person's own and the ones they plan along on. Soonest first; those without a date last."""
    shared = select(GatheringMember.gathering_id).where(GatheringMember.user_id == user.id)
    found = session.exec(
        select(Gathering).where((Gathering.user_id == user.id) | col(Gathering.id).in_(shared))
        .order_by(col(Gathering.start_date).is_(None), col(Gathering.start_date), col(Gathering.id))
    ).all()
    return _read_all(session, list(found), user)


# ---------- The plan: tasks that count from the first day ----------

def plan_day(g: Gathering, days: int, today: date) -> date | None:
    """The day a task of the plan falls on. What should have been done already is for today."""
    if g.start_date is None:
        return None
    day = g.start_date + timedelta(days=days)
    return day if days > 0 or g.start_date < today else max(day, today)


def add_plan(session: Session, g: Gathering, user: User, plan: list[PlanTask], today: date) -> list[Task]:
    last = session.exec(select(func.max(Task.sort_order)).where(Task.gathering_id == g.id, Task.user_id == user.id)).one() or 0
    made = []
    for i, t in enumerate((t for t in plan if t.title.strip()), start=1):
        made.append(Task(
            title=t.title.strip(), gathering_id=g.id, user_id=user.id, gathering_days=t.days,
            due_date=plan_day(g, t.days, today) if t.days is not None else None, due_time=t.time, duration_min=t.minutes,
            # Tasks with a day sort by it; the others keep the plan's order.
            sort_order=last + i if t.days is None else 0,
        ))
    session.add_all(made)
    return made


def _move_plan(session: Session, g: Gathering, today: date) -> None:
    """The gathering got another first day: move what's left of its plan along."""
    for t in session.exec(select(Task).where(Task.gathering_id == g.id, Task.gathering_days != None, Task.done == False)):  # noqa: E711, E712
        set_due(session, t, plan_day(g, t.gathering_days, today))


def set_due(session: Session, t: Task, due: date | None) -> None:
    """Another day for a task; its reminder moves along."""
    if due == t.due_date:
        return
    if t.remind_at is not None:
        t.remind_at = as_utc(t.remind_at) + timedelta(days=(due - t.due_date).days) if due and t.due_date else None
        t.reminder_sent_at = None
    t.due_date = due
    t.updated_at = utcnow()
    session.add(t)


def task_moved(session: Session, task: Task) -> None:
    """Someone picked another day for a task of the plan: count from there from now on."""
    g = session.get(Gathering, task.gathering_id) if task.gathering_id else None
    if task.gathering_days is not None and g is not None and g.start_date and task.due_date:
        task.gathering_days = (task.due_date - g.start_date).days


# ---------- Templates ----------

def _moments_from(session: Session, g: Gathering, moments: list[dict]) -> None:
    for m in moments:
        day = g.start_date + timedelta(days=m.get("days") or 0) if g.start_date and m.get("days") else None
        session.add(GatheringMoment(gathering_id=g.id, user_id=g.user_id, title=m["title"], time=m.get("time"), note=m.get("note", ""), day=day, minutes=m.get("minutes"), end_time=m.get("end_time")))


def _built_in(key: str, g: Gathering) -> dict:
    """A plan that comes with TUDU, in the shape of a saved one."""
    p = PLANS[key]
    moments = []
    if g.start_time and "programme" in g.parts:
        start = datetime.strptime(g.start_time, "%H:%M")
        moments = [{"title": tr(title), "time": f"{start + timedelta(minutes=after):%H:%M}"} for title, _, after in p.get("moments", [])
                   if (start + timedelta(minutes=after)).date() == start.date()]
    return {
        "moments": moments,
        "costs": [{"title": tr(c), "category": tr(c)} for c in p.get("costs", [])],
        "packing": everything(PACKING[p["packing"]]["items"]) if "packing" in p else [],
    }


def _template(session: Session, user: User, key: str, what: str) -> GatheringTemplate:
    row = session.get(GatheringTemplate, int(key)) if key.isdecimal() and len(key) < 16 else None
    if row is None or row.user_id != user.id or row.what != what:
        raise HTTPException(404, tr("Template not found"))
    return row


def _fill(session: Session, user: User, g: Gathering, key: str) -> None:
    """Copy everything but the tasks from a template."""
    d = _built_in(key, g) if key in PLANS else json.loads(_template(session, user, key, "plan").data)
    ids = {"gathering_id": g.id, "user_id": g.user_id}
    _moments_from(session, g, d.get("moments", []))
    for title in d.get("supplies", []):
        session.add(GatheringSupply(**ids, title=title))
    for c in d.get("costs", []):
        session.add(GatheringCost(**ids, **c))
    for x in d.get("dishes", []):
        session.add(GatheringDish(**ids, **x))
    for title in d.get("packing", []):
        session.add(GatheringPack(**ids, title=title))
    for x in d.get("lists", []):
        made = GatheringChecklist(**ids, title=x["title"])
        session.add(made)
        session.flush()
        for i, c in enumerate(x["checks"], start=1):
            session.add(GatheringCheck(**ids, **c, list_id=made.id, position=i))


@gather_api.get("/templates", response_model=list[TemplateRead])
def list_templates(session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Plans and packing lists to start from: the person's own first, then the ones that come with TUDU."""
    out = []
    for t in session.exec(select(GatheringTemplate).where(GatheringTemplate.user_id == user.id).order_by(col(GatheringTemplate.id))):
        d = json.loads(t.data)
        out.append(TemplateRead(
            key=str(t.id), mine=True, what=t.what, name=t.name, icon=t.icon, kind=t.kind,
            parts=d.get("parts", []), plan=d.get("plan", []), packing=d.get("packing", []),
        ))
    out += [
        TemplateRead(key=k, name=tr(p["name"]), icon=p["icon"], kind=p["kind"], parts=p["parts"], plan=[PlanTask(title=tr(t), days=d) for d, t in p["plan"]])
        for k, p in PLANS.items()
    ]
    out += [TemplateRead(key=k, what="packing", name=tr(p["name"]), icon=p["icon"], packing=everything(p["items"])) for k, p in PACKING.items()]
    return out


@gather_api.delete("/templates/{template_id}", status_code=204)
def delete_template(template_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    row = session.get(GatheringTemplate, template_id)
    if row is None or row.user_id != user.id:
        raise HTTPException(404, tr("Template not found"))
    session.delete(row)
    session.commit()
    return Response(status_code=204)


def _keep_template(session: Session, user: User, what: str, name: str, icon: str, kind: str, data: dict) -> None:
    """Saving under a name that is already there replaces that one."""
    same = select(GatheringTemplate).where(GatheringTemplate.user_id == user.id, GatheringTemplate.what == what, GatheringTemplate.name == name)
    row = session.exec(same).first() or GatheringTemplate(user_id=user.id, what=what, name=name)
    row.icon, row.kind, row.data = icon, kind, json.dumps(data)
    session.add(row)


@gather_api.post("/{gathering_id}/template", status_code=204)
def save_template(gathering_id: int, body: TemplateSave, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Keep this plan to start from another time. Guests, prices, payments and bookings aren't kept."""
    g = _get(session, user, gathering_id)

    def rows(model):
        return session.exec(select(model).where(model.gathering_id == g.id).order_by(col(model.id))).all()

    payments = {c.task_id for c in rows(GatheringCost)}
    plan = []
    for t in session.exec(select(Task).where(Task.gathering_id == g.id, Task.parent_id == None).order_by(col(Task.sort_order), col(Task.id))):  # noqa: E711
        if t.id in payments:
            continue
        days = t.gathering_days
        if days is None and t.due_date and g.start_date:
            days = (t.due_date - g.start_date).days
        plan.append({"title": t.title, "days": max(-1500, min(400, days)) if days is not None else None, "time": t.due_time, "minutes": t.duration_min})
    plan.sort(key=lambda t: (t["days"] is None, t["days"] or 0))
    _keep_template(session, user, "plan", body.name.strip() or g.title, g.icon, g.kind, {
        "parts": [p for p in g.parts.split(",") if p],
        "plan": plan[:200],
        "lists": [
            {"title": x.title, "checks": [
                c.model_dump(include={"title", "time", "minutes", "note"}) for c in sorted(rows(GatheringCheck), key=lambda c: (c.position, c.id)) if c.list_id == x.id
            ]} for x in rows(GatheringChecklist)
        ],
        "supplies": [s.title for s in rows(GatheringSupply) if s.dish_id is None],
        "moments": [
            {"title": m.title, "time": m.time, "end_time": m.end_time, "minutes": m.minutes, "note": m.note, "days": (m.day - g.start_date).days if m.day and g.start_date else 0}
            for m in rows(GatheringMoment) if not m.idea and m.kind == ""
        ],
        "costs": [{"title": c.title, "category": c.category, "estimate": c.estimate} for c in rows(GatheringCost)],
        "dishes": [d.model_dump(include={"title", "course", "ingredients", "url", "note", "prep_min", "cook_min", "rest_min", "contains"}) for d in rows(GatheringDish)],
        "packing": [p.title for p in rows(GatheringPack)],
    })
    session.commit()
    return Response(status_code=204)


# ---------- The gathering itself ----------

@gather_api.post("", response_model=GatheringRead, status_code=201)
def create_gathering(
    body: GatheringCreate, session: Session = Depends(get_session), user: User = Depends(require_auth), x_local_date: str | None = LocalDate
):
    data = body.model_dump(exclude={"tasks", "plan", "parts", "template", "proposals"})
    g = Gathering(**data, user_id=user.id)
    if body.parts is not None:
        g.parts = _csv(body.parts)
    elif body.template in PLANS:
        g.parts = _csv(PLANS[body.template]["parts"])
    _check_dates(g)
    session.add(g)
    session.flush()
    plan = body.plan + [PlanTask(title=t.strip()[:500]) for t in body.tasks if t.strip()]
    add_plan(session, g, user, plan, _local_today(x_local_date))
    if body.template:
        _fill(session, user, g, body.template)
    if body.proposals:
        from .gather_helper import apply  # it builds on this module

        apply(session, g, user, body.proposals, _local_today(x_local_date))
    return _save(session, g, user)


@gather_api.get("/{gathering_id}", response_model=GatheringRead)
def get_gathering(gathering_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    return _read_all(session, [_get(session, user, gathering_id)], user)[0]


@gather_api.patch("/{gathering_id}", response_model=GatheringRead)
def update_gathering(
    gathering_id: int,
    body: GatheringUpdate,
    session: Session = Depends(get_session),
    user: User = Depends(require_auth),
    x_local_date: str | None = LocalDate,
):
    """Moving the first day moves the last day, the programme and the open tasks of the plan along with it."""
    g = _get(session, user, gathering_id)
    change_gathering(session, g, body, _local_today(x_local_date))
    return _save(session, g, user)


def change_gathering(session: Session, g: Gathering, body: GatheringUpdate, today: date) -> None:
    # Only the days, times and amounts can be emptied; null elsewhere means no change.
    clearable = {"start_date", "end_date", "start_time", "end_time", "serve_time", "budget", "answer_by"}
    changes = {k: v for k, v in body.model_dump(exclude_unset=True).items() if v is not None or k in clearable}
    if "parts" in changes:
        changes["parts"] = _csv(changes["parts"])
    if "sharers" in changes:
        names = list(dict.fromkeys(n.strip() for n in changes["sharers"] if n.strip()))
        changes["sharers"] = json.dumps(names)
    before = g.start_date
    for k, v in changes.items():
        setattr(g, k, v)
    if before and g.start_date and g.start_date != before:
        shift = timedelta(days=(g.start_date - before).days)
        if g.end_date and "end_date" not in changes:
            g.end_date += shift
        for m in session.exec(select(GatheringMoment).where(GatheringMoment.gathering_id == g.id)):
            m.day = m.day + shift if m.day else None
            m.end_day = m.end_day + shift if m.end_day else None
            session.add(m)
    if g.start_date != before:
        _move_plan(session, g, today)
    if g.start_date is None and "end_date" not in changes:
        g.end_date = None
    _check_dates(g)


def _forget(session: Session, g: Gathering, keep_tasks: bool) -> None:
    """Deletes the gathering and its lists. Tasks given to others are always kept, as their own ordinary tasks."""
    for task in session.exec(select(Task).where(Task.gathering_id == g.id)):
        if keep_tasks or task.user_id != g.user_id:
            task.gathering_id = task.gathering_days = None
            task.updated_at = utcnow()
            session.add(task)
        else:
            session.exec(delete(TaskLabel).where(TaskLabel.task_id == task.id))
            session.delete(task)
    for model in (*LISTS, GatheringMember):
        session.exec(delete(model).where(model.gathering_id == g.id))
    drop_link(session, "invitation", g.id)
    session.delete(g)


@gather_api.delete("/{gathering_id}", status_code=204)
def delete_gathering(
    gathering_id: int,
    keep_tasks: bool = False,
    session: Session = Depends(get_session),
    user: User = Depends(require_auth),
):
    """Deletes the gathering and its tasks (or, with keep_tasks, keeps them as ordinary tasks)."""
    _forget(session, _own(session, user, gathering_id), keep_tasks)
    session.commit()
    return Response(status_code=204)


def forget_user_gatherings(session: Session, user_id: int) -> None:
    """For deleting an account: its gatherings and templates, and its places in other people's."""
    for g in session.exec(select(Gathering).where(Gathering.user_id == user_id)).all():
        _forget(session, g, keep_tasks=False)
    session.exec(delete(GatheringMember).where(GatheringMember.user_id == user_id))
    session.exec(delete(GatheringTemplate).where(GatheringTemplate.user_id == user_id))
    session.flush()


# ---------- Planning together ----------

def _hand_over(session: Session, task: Task, to: int) -> None:
    """The task moves to someone else's TUDU. What belonged to the first person's stays behind."""
    ids = [task.id, *session.exec(select(Task.id).where(Task.parent_id == task.id))]
    session.exec(delete(TaskLabel).where(col(TaskLabel.task_id).in_(ids)))
    for t in session.exec(select(Task).where(col(Task.id).in_(ids))):
        t.user_id = to
        t.project_id = t.goal_id = t.remind_at = t.timer_started_at = None
        t.sort_order = 0 if t.id == task.id else t.sort_order
        t.updated_at = utcnow()
        session.add(t)


@gather_api.put("/{gathering_id}/members", response_model=GatheringRead)
def set_members(gathering_id: int, body: MembersBody, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Who plans along. Tasks of someone who is taken off go back to the gathering's owner."""
    g = _own(session, user, gathering_id)
    wanted = set(body.user_ids) - {g.user_id}
    known = set(session.exec(select(User.id).where(col(User.id).in_(wanted))))
    if known != wanted:
        raise HTTPException(404, tr("There's no such account"))
    now = set(session.exec(select(GatheringMember.user_id).where(GatheringMember.gathering_id == g.id)))
    for uid in now - wanted:
        _take_off(session, g, uid)
    for uid in wanted - now:
        session.add(GatheringMember(gathering_id=g.id, user_id=uid))
    out = _save(session, g, user)
    for uid in wanted - now:
        push.send_to(session, uid, lambda: {"title": g.title, "body": tr("{username} is planning this with you.", username=user.username), "tag": f"gather-{g.id}", "url": f"#/gather/{g.id}"})
    return out


def _take_off(session: Session, g: Gathering, user_id: int) -> None:
    for t in session.exec(select(Task).where(Task.gathering_id == g.id, Task.user_id == user_id, Task.parent_id == None)).all():  # noqa: E711
        _hand_over(session, t, g.user_id)
    session.exec(delete(GatheringMember).where(GatheringMember.gathering_id == g.id, GatheringMember.user_id == user_id))


@gather_api.post("/{gathering_id}/leave", status_code=204)
def leave(gathering_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Stop planning along on someone else's gathering."""
    g = _get(session, user, gathering_id)
    if g.user_id == user.id:
        raise HTTPException(409, tr("It's your own plan. Delete it instead."))
    _take_off(session, g, user.id)
    session.commit()
    return Response(status_code=204)


@gather_api.patch("/{gathering_id}/tasks/{task_id}", response_model=GatheringRead)
def update_others_task(
    gathering_id: int, task_id: int, body: GatheringTaskUpdate, session: Session = Depends(get_session), user: User = Depends(require_auth)
):
    """Tick off a task of someone who plans along, or give a task to somebody else."""
    g = _get(session, user, gathering_id)
    task = session.get(Task, task_id)
    if task is None or task.gathering_id != g.id or task.parent_id is not None:
        raise HTTPException(404, tr("Task not found"))
    if body.done is not None and body.done != task.done:
        task.done = body.done
        task.done_at = utcnow() if body.done else None
        task.updated_at = utcnow()
        session.add(task)
        task_ticked(session, task)
        goal_history.task_ticked(session, task)
    given = body.user_id is not None and body.user_id != task.user_id
    if given:
        if body.user_id != g.user_id and not _is_member(session, g.id, body.user_id):
            raise HTTPException(422, tr("That person isn't planning along"))
        _hand_over(session, task, body.user_id)
    out = _save(session, g, user)
    if given and body.user_id != user.id:
        push.send_to(session, body.user_id, lambda: {"title": task.title, "body": tr("{username} gave you this for {title}.", username=user.username, title=g.title), "tag": f"task-{task.id}", "task": task.id})
    return out


# ---------- The invitation (what guests see is in invitations.py) ----------

@gather_api.post("/{gathering_id}/link", response_model=GatheringRead)
def share_link(gathering_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Make the invitation's link, or answer with the one it has."""
    g = _get(session, user, gathering_id)
    make_link(session, g.user_id, "invitation", g.id)
    # Everyone on the list gets a key, for a link of their own.
    for guest in session.exec(select(GatheringGuest).where(GatheringGuest.gathering_id == g.id, GatheringGuest.key == "")):
        guest.key = new_key()
        session.add(guest)
    return _save(session, g, user)


@gather_api.delete("/{gathering_id}/link", response_model=GatheringRead)
def stop_link(gathering_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """The link stops working. Answers are kept."""
    g = _get(session, user, gathering_id)
    drop_link(session, "invitation", g.id)
    return _save(session, g, user)


@gather_api.post("/{gathering_id}/dates/{part_id}/pick", response_model=GatheringRead)
def pick_date(
    gathering_id: int, part_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth), x_local_date: str | None = LocalDate
):
    """This day it is. Guests who voted yes for it and haven't answered otherwise are coming."""
    g = _get(session, user, gathering_id)
    option = find_line(session, g, GatheringDate, part_id)
    changes: dict = {"start_date": option.day}
    if option.time:
        changes["start_time"] = option.time
    voted = {v.guest_id: v.vote for v in session.exec(select(GatheringVote).where(GatheringVote.date_id == option.id))}
    for guest in session.exec(select(GatheringGuest).where(GatheringGuest.gathering_id == g.id)):
        if guest.id in voted and guest.reply in ("", "invited"):
            guest.reply = voted[guest.id]
            session.add(guest)
    return update_gathering(gathering_id, GatheringUpdate(**changes), session, user, x_local_date)


# ---------- Money: a task for each payment ----------

def _pay_task(session: Session, g: Gathering, cost: GatheringCost, remind_at: datetime | None, reminder_set: bool) -> None:
    """Keep the "Pay the caterer" task in step with the cost."""
    task = session.get(Task, cost.task_id) if cost.task_id else None
    if cost.paid:
        if task is not None and not task.done:
            task.done, task.done_at, task.updated_at = True, utcnow(), utcnow()
            session.add(task)
        return
    if cost.due_date is None:
        if task is not None and not task.done:
            session.exec(delete(TaskLabel).where(TaskLabel.task_id == task.id))
            session.delete(task)
        cost.task_id = None
        return
    if task is None:
        task = Task(title="", user_id=g.user_id, gathering_id=g.id)
    task.title = f"Pay: {cost.title}"
    task.due_date = cost.due_date
    task.done, task.done_at, task.updated_at = False, None, utcnow()
    if reminder_set:
        task.remind_at, task.reminder_sent_at = as_utc(remind_at), None
    session.add(task)
    session.flush()
    cost.task_id = task.id


def task_ticked(session: Session, task: Task) -> None:
    """A payment's task was ticked off, or opened again: so is the cost."""
    if task.gathering_id is None or task.id is None:
        return
    cost = session.exec(select(GatheringCost).where(GatheringCost.task_id == task.id)).first()
    if cost is not None and cost.paid != task.done:
        cost.paid = task.done
        session.add(cost)


def task_gone(session: Session, task_id: int) -> None:
    for cost in session.exec(select(GatheringCost).where(GatheringCost.task_id == task_id)):
        cost.task_id = None
        session.add(cost)


# ---------- Menu and packing ----------

@gather_api.post("/{gathering_id}/shopping", response_model=GatheringRead)
def shop_for_menu(gathering_id: int, dish_id: int | None = None, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Put the ingredients (of one dish, or of all) on the list of things to get, leaving out what is there already."""
    g = _get(session, user, gathering_id)
    dishes = [find_line(session, g, GatheringDish, dish_id)] if dish_id else session.exec(
        select(GatheringDish).where(GatheringDish.gathering_id == g.id).order_by(col(GatheringDish.id))
    ).all()
    have = {s.title.casefold() for s in session.exec(select(GatheringSupply).where(GatheringSupply.gathering_id == g.id))}
    for dish in dishes:
        for line in dish.ingredients.splitlines():
            title = line.strip().lstrip("-*• ").strip()[:300]
            if title and title.casefold() not in have:
                have.add(title.casefold())
                session.add(GatheringSupply(title=title, dish_id=dish.id, gathering_id=g.id, user_id=g.user_id))
    return _save(session, g, user)


@gather_api.post("/{gathering_id}/packing/use", response_model=GatheringRead)
def use_packing(gathering_id: int, body: TemplateUse, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Add a packing list to this one, leaving out what is there already."""
    g = _get(session, user, gathering_id)
    items = everything(PACKING[body.key]["items"]) if body.key in PACKING else json.loads(_template(session, user, body.key, "packing").data)["packing"]
    have = {p.title.casefold() for p in session.exec(select(GatheringPack).where(GatheringPack.gathering_id == g.id))}
    for title in items:
        if title.casefold() not in have:
            session.add(GatheringPack(title=title, gathering_id=g.id, user_id=g.user_id))
    return _save(session, g, user)


@gather_api.post("/{gathering_id}/packing/save", status_code=204)
def save_packing(gathering_id: int, body: TemplateSave, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Keep this packing list for other trips."""
    g = _get(session, user, gathering_id)
    titles = [p.title for p in session.exec(select(GatheringPack).where(GatheringPack.gathering_id == g.id).order_by(col(GatheringPack.id)))]
    if not titles:
        raise HTTPException(422, tr("There's nothing on the list yet"))
    _keep_template(session, user, "packing", body.name.strip() or g.title, "🎒", "trip", {"packing": list(dict.fromkeys(titles))})
    session.commit()
    return Response(status_code=204)


# ---------- The lists: the same three routes for each ----------

def find_line(session: Session, g: Gathering, model: type, part_id: int):
    row = session.get(model, part_id)
    if row is None or row.gathering_id != g.id:
        raise HTTPException(404, tr("Not found"))
    return row


def _minutes(hhmm: str) -> int:
    h, m = hhmm.split(":")
    return int(h) * 60 + int(m)


def _clock(minutes: int) -> str:
    return f"{minutes // 60 % 24:02d}:{minutes % 60:02d}"


def _length(m: GatheringMoment) -> int | None:
    """How long it takes, going by when it ends."""
    if not m.time or not m.end_time or (m.end_day and m.end_day != m.day):
        return None
    return (_minutes(m.end_time) - _minutes(m.time)) % (24 * 60) or None


def _keep_length(m: GatheringMoment, given: dict, before: int | None) -> None:
    """Keep how long something takes in step with when it ends. `before`: how long it took until now."""
    if m.end_day and m.end_day != m.day:
        m.minutes = None  # over several days; the days and times say it all
        return
    if given.get("minutes") is None:
        if given.get("end_time"):
            m.minutes = _length(m)
            return
        if "minutes" in given or "end_time" in given:
            m.minutes = m.end_time = None
            return
        # Moved to another time: it takes as long as it did.
        m.minutes = m.minutes or before
    if m.minutes:
        m.end_time = _clock(_minutes(m.time) + m.minutes) if m.time else None


def _changed(session: Session, g: Gathering, row, given: dict, length: int | None = None) -> None:
    """What else follows from a new or changed line. `length`: how long it took before."""
    if isinstance(row, GatheringGuest) and not row.key and find_link(session, "invitation", g.id):
        row.key = new_key()
    if isinstance(row, GatheringSupply) and "who" in given:
        row.guest_id = None  # the host decided who brings it
    if isinstance(row, GatheringCost):
        _pay_task(session, g, row, given.get("remind_at"), "remind_at" in given)
    if isinstance(row, GatheringMoment):
        if row.end_day and row.day and row.end_day < row.day:
            raise HTTPException(422, tr("It can't end before it starts"))
        if given.keys() & {"time", "end_time", "minutes", "end_day", "day"}:
            _keep_length(row, given, length)
    if isinstance(row, GatheringCheck) and "list_id" in given:
        find_line(session, g, GatheringChecklist, row.list_id)


def _store(body: SQLModel, unset: bool) -> dict:
    """The body's fields, with lists of words as they are stored."""
    return {k: _csv(v) if isinstance(v, list) else v for k, v in body.model_dump(exclude_unset=unset).items()}


def add_line(session: Session, g: Gathering, path: str, body: SQLModel):
    model = LINES[path][0]
    if session.exec(select(func.count(col(model.id))).where(model.gathering_id == g.id)).one() >= MAX_LINES:
        raise HTTPException(422, tr("That list is full"))
    given = _store(body, unset=False)
    row = model(**{k: v for k, v in given.items() if k in model.model_fields}, gathering_id=g.id, user_id=g.user_id)
    if model is GatheringCheck:
        last = session.exec(select(func.max(GatheringCheck.position)).where(GatheringCheck.list_id == row.list_id)).one()
        row.position = (last or 0) + 1
    if model is GatheringMoment:
        # Only what was filled in counts: a line can come with its end, or with its length.
        given = {k: v for k, v in given.items() if v is not None}
    session.add(row)
    session.flush()
    _changed(session, g, row, given)
    return row


def change_line(session: Session, g: Gathering, path: str, part_id: int, body: SQLModel):
    model = LINES[path][0]
    row = find_line(session, g, model, part_id)
    length = _length(row) if model is GatheringMoment else None
    given = _store(body, unset=True)
    for k, v in given.items():
        # null empties what may be empty, and changes nothing elsewhere.
        if k in model.model_fields and (v is not None or model.__table__.c[k].nullable):
            setattr(row, k, v)
    session.add(row)
    _changed(session, g, row, given, length)
    return row


def remove_line(session: Session, g: Gathering, path: str, part_id: int) -> None:
    model = LINES[path][0]
    row = find_line(session, g, model, part_id)
    if model is GatheringCost:
        task = session.get(Task, row.task_id) if row.task_id else None
        if task is not None and not task.done:
            session.exec(delete(TaskLabel).where(TaskLabel.task_id == task.id))
            session.delete(task)
    if model is GatheringGuest:
        session.exec(delete(GatheringVote).where(GatheringVote.guest_id == row.id))
        for s in session.exec(select(GatheringSupply).where(GatheringSupply.guest_id == row.id)):
            s.guest_id, s.who = None, ""
            session.add(s)
    if model is GatheringDish:
        for s in session.exec(select(GatheringSupply).where(GatheringSupply.dish_id == row.id)):
            s.dish_id = None
            session.add(s)
    if model is GatheringDate:
        session.exec(delete(GatheringVote).where(GatheringVote.date_id == row.id))
    if model is GatheringChecklist:
        session.exec(delete(GatheringCheck).where(GatheringCheck.list_id == row.id))
    session.delete(row)


# The name in the address: what is stored, and what is sent to add and to change a line.
LINES: dict[str, tuple[type, type[SQLModel], type[SQLModel]]] = {
    "guests": (GatheringGuest, GuestCreate, GuestUpdate),
    "supplies": (GatheringSupply, SupplyFields, SupplyUpdate),
    "moments": (GatheringMoment, MomentFields, MomentUpdate),
    "lists": (GatheringChecklist, ChecklistFields, ChecklistUpdate),
    "checks": (GatheringCheck, CheckFields, CheckUpdate),
    "costs": (GatheringCost, CostCreate, CostUpdate),
    "dishes": (GatheringDish, DishCreate, DishUpdate),
    "packing": (GatheringPack, PackingFields, PackingUpdate),
    "dates": (GatheringDate, DateOptionFields, DateOptionUpdate),
}


def _list_routes(path: str, new: type[SQLModel], changes: type[SQLModel]) -> None:
    @gather_api.post(f"/{{gathering_id}}/{path}", response_model=GatheringRead, status_code=201, name=f"add to {path}")
    def add(gathering_id: int, body: new, session: Session = Depends(get_session), user: User = Depends(require_auth)):
        g = _get(session, user, gathering_id)
        add_line(session, g, path, body)
        return _save(session, g, user)

    @gather_api.patch(f"/{{gathering_id}}/{path}/{{part_id}}", response_model=GatheringRead, name=f"change in {path}")
    def change(gathering_id: int, part_id: int, body: changes, session: Session = Depends(get_session), user: User = Depends(require_auth)):
        g = _get(session, user, gathering_id)
        change_line(session, g, path, part_id, body)
        return _save(session, g, user)

    @gather_api.delete(f"/{{gathering_id}}/{path}/{{part_id}}", response_model=GatheringRead, name=f"remove from {path}")
    def remove(gathering_id: int, part_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth)):
        g = _get(session, user, gathering_id)
        remove_line(session, g, path, part_id)
        return _save(session, g, user)


for _path, (_, _new, _changes) in LINES.items():
    _list_routes(_path, _new, _changes)


@gather_api.post("/{gathering_id}/moments/{part_id}/shift", response_model=GatheringRead)
def shift_programme(gathering_id: int, part_id: int, body: MomentShift, session: Session = Depends(get_session), user: User = Depends(require_auth)):
    """Running late: move a line, and what comes after it that day and isn't done yet."""
    g = _get(session, user, gathering_id)
    start = find_line(session, g, GatheringMoment, part_id)
    if not start.time:
        raise HTTPException(422, tr("Give it a time first"))
    day, at = start.day or g.start_date, start.time
    late = [
        m for m in session.exec(select(GatheringMoment).where(GatheringMoment.gathering_id == g.id))
        if m.time and not m.idea and (m.day or g.start_date) == day and (m.id == start.id or m.time >= at and not m.done)
    ]
    if any(not 0 <= _minutes(m.time) + body.minutes < 24 * 60 for m in late):
        raise HTTPException(422, tr("That would move something past midnight"))
    for m in late:
        length = _length(m)
        m.time = _clock(_minutes(m.time) + body.minutes)
        _keep_length(m, {"time": m.time}, length)
        session.add(m)
    return _save(session, g, user)
