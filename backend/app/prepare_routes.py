"""The /api/prepare endpoints: the home preparedness checklist, household and reminders.

Every call answers with the whole Preparedness page, so the apps just show what comes back.
"""

import json
from datetime import date, timedelta
from typing import Any

from fastapi import APIRouter, Depends, HTTPException
from sqlmodel import Session, col, select

from . import prepare as cat
from .auth import require_auth
from .db import get_session
from .i18n import everything, short_date, tr
from .models import (
    PrepHome,
    PrepHomeUpdate,
    PrepItem,
    PrepItemCreate,
    PrepItemUpdate,
    Project,
    Task,
    User,
    utcnow,
)
from .routes import LocalDate, _local_today

prepare_api = APIRouter(prefix="/api/prepare", dependencies=[Depends(require_auth)])

PREPARE_RED = "#b5452b"


# ---------- Helpers ----------

def _home(session: Session, user: User) -> PrepHome:
    home = session.get(PrepHome, user.id)
    if home is None:
        home = PrepHome(user_id=user.id)
        session.add(home)
        session.flush()
    return home


def _contacts(home: PrepHome) -> list[dict[str, str]]:
    try:
        data = json.loads(home.contacts_json) if home.contacts_json else None
    except ValueError:
        data = None
    if not isinstance(data, list):
        return [{"name": tr(n), "number": ""} for n in cat.OWN_NUMBERS]
    return [{"name": str(c.get("name", "")), "number": str(c.get("number", ""))} for c in data if isinstance(c, dict)]


def _items(session: Session, user: User) -> list[PrepItem]:
    """The person's checklist; lines from the authorities' list are added the first time they're needed."""
    rows = list(session.exec(select(PrepItem).where(PrepItem.user_id == user.id).order_by(col(PrepItem.id))))
    have = {r.key for r in rows if r.key}
    new = [
        PrepItem(user_id=user.id, key=i["key"], section=s["key"])
        for s in cat.SECTIONS for i in s["items"] if i["key"] not in have
    ]
    if new:
        session.add_all(new)
        session.flush()
        rows += new
    return rows


def _project(session: Session, user: User, home: PrepHome) -> int:
    """The "Preparedness" project that holds the reminders (shown under Preparedness, not Projects)."""
    if home.project_id:
        p = session.get(Project, home.project_id)
        if p and p.user_id == user.id and not p.archived:
            return p.id
    for p in session.exec(select(Project).where(Project.user_id == user.id, Project.kind == "prepare", Project.archived == False)):  # noqa: E712
        home.project_id = p.id
        session.add(home)
        return p.id
    p = Project(name="SHTF", color=PREPARE_RED, user_id=user.id, kind="prepare")
    session.add(p)
    session.flush()
    home.project_id = p.id
    session.add(home)
    return p.id


def _title(item: PrepItem) -> str:
    if item.key in cat.ITEMS:
        return tr(cat.ITEMS[item.key][1]["title"])
    return item.title


def _open_tasks(session: Session, item: PrepItem) -> list[Task]:
    return list(session.exec(
        select(Task).where(Task.user_id == item.user_id, Task.prep_item_id == item.id, Task.done == False)  # noqa: E712
    ))


def _short(d: date) -> str:
    return short_date(d)


def sync_reminders(session: Session, user: User, item: PrepItem, today: date) -> None:
    """Keep the item's reminders in step with it: one to swap it before its best-before date,
    and a repeating one to check it every few months, if asked for."""
    home = _home(session, user)
    tasks = _open_tasks(session, item)
    swap = next((t for t in tasks if not t.recurrence), None)
    check = next((t for t in tasks if t.recurrence), None)
    name = _title(item)

    if item.expires and not item.hidden:
        due = max(today, item.expires - timedelta(days=home.remind_days))
        if swap is None:
            swap = Task(title="", user_id=user.id, prep_item_id=item.id)
        swap.title = tr("Replace {name} before it expires", name=name.lower() if item.key else name)
        swap.notes = tr("Best before {date}. Use it up or swap it for new, "
                        "then put the new date in SHTF.", date=_short(item.expires))
        swap.due_date = due
        swap.project_id = _project(session, user, home)
        swap.updated_at = utcnow()
        session.add(swap)
    elif swap is not None:
        session.delete(swap)

    if item.check_months and not item.hidden:
        if check is None:
            check = Task(title="", user_id=user.id, prep_item_id=item.id,
                         due_date=_add_months(today, item.check_months))
        elif check.recur_every != item.check_months:
            check.due_date = _add_months(today, item.check_months)
        check.title = tr("Check {name}", name=name.lower() if item.key else name)
        check.notes = tr("Your own repeating check from SHTF.")
        check.recurrence = "monthly"
        check.recur_every = item.check_months
        check.project_id = _project(session, user, home)
        check.updated_at = utcnow()
        session.add(check)
    elif check is not None:
        session.delete(check)
    session.flush()


def _add_months(d: date, months: int) -> date:
    from .recurrence import step

    return step(d, "monthly", months)


def _item_out(item: PrepItem, people: int, today: date, remind_days: int) -> dict[str, Any]:
    base = cat.ITEMS.get(item.key, (None, None))[1] or {}
    per = base.get("per_person")
    target = per * people if per else None
    status = ""
    if item.expires:
        if item.expires < today:
            status = "expired"
        elif item.expires <= today + timedelta(days=remind_days):
            status = "soon"
    return {
        "id": item.id,
        "key": item.key,
        "custom": not item.key,
        "title": _title(item),
        "detail": everything(base.get("detail", "")),
        "hint": everything(base.get("hint", "")),
        "page": base.get("page"),
        "unit": base.get("unit", ""),
        "per_person": per,
        "target": target,
        "amount": item.amount,
        "have": item.have,
        "expires": item.expires.isoformat() if item.expires else None,
        "status": status,
        "check_months": item.check_months,
        "note": item.note,
        "hidden": item.hidden,
    }


def state(session: Session, user: User, today: date) -> dict[str, Any]:
    home = _home(session, user)
    items = _items(session, user)
    session.commit()
    by_section: dict[str, list[PrepItem]] = {}
    for it in items:
        by_section.setdefault(it.section, []).append(it)
    order = {i["key"]: n for s in cat.SECTIONS for n, i in enumerate(s["items"])}
    sections, done, total = [], 0, 0
    for s in cat.SECTIONS:
        rows = sorted(by_section.get(s["key"], []), key=lambda r: (order.get(r.key, 999), r.id))
        out = [_item_out(r, home.people, today, home.remind_days) for r in rows]
        applies = not s.get("pets_only") or home.pets > 0
        if applies:
            counted = [o for o in out if not o["hidden"]]
            total += len(counted)
            done += sum(1 for o in counted if o["have"])
        sections.append({
            "key": s["key"], "title": tr(s["title"]), "icon": s["icon"], "intro": everything(s["intro"]),
            "applies": applies, "items": out,
        })
    return {
        "intro": tr(cat.INTRO),
        "source": {**cat.SOURCE, "links": [{**x, "title": tr(x["title"])} for x in cat.SOURCE["links"]]},
        "household": {
            "people": home.people, "pets": home.pets, "remind_days": home.remind_days,
            "contacts": _contacts(home), "p4": home.p4, "plan": home.plan,
        },
        "progress": {"done": done, "total": total},
        "sections": sections,
        "guide": [{**g, "title": tr(g["title"]), "lines": everything(g["lines"])} for g in cat.GUIDE],
        "numbers": [{**n, "name": tr(n["name"]), "note": everything(n["note"])} for n in cat.NUMBERS],
    }


def _get(session: Session, user: User, item_id: int) -> PrepItem:
    item = session.get(PrepItem, item_id)
    if item is None or item.user_id != user.id:
        raise HTTPException(404, tr("Item not found"))
    return item


# ---------- Endpoints ----------

@prepare_api.get("")
def get_prepare(session: Session = Depends(get_session), user: User = Depends(require_auth), x_local_date: str | None = LocalDate):
    return state(session, user, _local_today(x_local_date))


@prepare_api.patch("/household")
def update_household(body: PrepHomeUpdate, session: Session = Depends(get_session), user: User = Depends(require_auth),
                     x_local_date: str | None = LocalDate):
    home = _home(session, user)
    changes = body.model_dump(exclude_unset=True)
    contacts = changes.pop("contacts", None)
    for k, v in changes.items():
        if v is not None:
            setattr(home, k, v)
    if contacts is not None:
        home.contacts_json = json.dumps([c for c in contacts if c["name"].strip() or c["number"].strip()])
    session.add(home)
    today = _local_today(x_local_date)
    if "remind_days" in changes:
        for item in session.exec(select(PrepItem).where(PrepItem.user_id == user.id, PrepItem.expires != None)):  # noqa: E711
            sync_reminders(session, user, item, today)
    session.commit()
    return state(session, user, today)


@prepare_api.post("/items", status_code=201)
def add_item(body: PrepItemCreate, session: Session = Depends(get_session), user: User = Depends(require_auth),
             x_local_date: str | None = LocalDate):
    if body.section not in {s["key"] for s in cat.SECTIONS}:
        raise HTTPException(422, tr("Unknown section"))
    session.add(PrepItem(user_id=user.id, section=body.section, title=body.title.strip()))
    session.commit()
    return state(session, user, _local_today(x_local_date))


@prepare_api.patch("/items/{item_id}")
def update_item(item_id: int, body: PrepItemUpdate, session: Session = Depends(get_session),
                user: User = Depends(require_auth), x_local_date: str | None = LocalDate):
    item = _get(session, user, item_id)
    changes = body.model_dump(exclude_unset=True)
    if "title" in changes and item.key:
        changes.pop("title")  # the authorities' lines keep their wording
    if "amount" in changes and "have" not in changes and changes["amount"] is not None:
        # Enough for the household ticks it off.
        per = cat.ITEMS.get(item.key, (None, {}))[1].get("per_person")
        if per:
            item.have = changes["amount"] >= per * _home(session, user).people
    for k, v in changes.items():
        if k in ("have", "hidden", "check_months") and v is None:
            continue
        setattr(item, k, v.strip() if isinstance(v, str) else v)
    item.updated_at = utcnow()
    session.add(item)
    today = _local_today(x_local_date)
    if {"expires", "check_months", "hidden", "title"} & changes.keys():
        sync_reminders(session, user, item, today)
    session.commit()
    return state(session, user, today)


@prepare_api.delete("/items/{item_id}")
def delete_item(item_id: int, session: Session = Depends(get_session), user: User = Depends(require_auth),
                x_local_date: str | None = LocalDate):
    item = _get(session, user, item_id)
    if item.key:
        raise HTTPException(422, tr("Items from the authorities' list can be hidden, not deleted"))
    for t in _open_tasks(session, item):
        session.delete(t)
    session.delete(item)
    session.commit()
    return state(session, user, _local_today(x_local_date))
