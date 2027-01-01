"""MCP (Model Context Protocol) endpoint, so AI assistants can use TUDU.

Speaks the "Streamable HTTP" transport in its simplest form: the assistant POSTs
one JSON-RPC message to /mcp and gets one JSON answer back. No sessions or
server-sent events are needed, as every tool answers straight away.

Log in with an API key from Settings, sent as "Authorization: Bearer tudu_...".
Assistants that can't send headers can put it in the address instead:
/mcp?key=tudu_...
"""

import asyncio
import inspect
import json
import logging
from datetime import date, timedelta
from typing import Any, Callable

from fastapi import APIRouter, Depends, HTTPException, Request, Response
from fastapi.responses import JSONResponse
from pydantic import ValidationError
from sqlmodel import Session, col, select

from . import calendar_routes, invite_mail, journal_routes, note_routes, organizer_ai, organizer_routes, plant_routes, project_extras, routes
from .auth import find_token
from .calendar import CalendarError, EventInput
from .dav import recording
from .db import get_session
from .organizer_models import StoragePlace
from .models import JournalWrite, Label, Note, PlantLogCreate, Project, ProjectCreate, ProjectItemCreate, Task, TaskCreate, TaskUpdate, User, utcnow

log = logging.getLogger("tudu")

mcp = APIRouter()

PROTOCOL_VERSIONS = ("2025-11-25", "2025-06-18", "2025-03-26", "2024-11-05")

INSTRUCTIONS = """TUDU is the person's to-do list and planner.
Tasks can have a due date (and time), a project, labels, a priority (0 none, 1 low, 2 medium, 3 high),
subtasks and a repeat rule. Tasks with no date and no project are under "Someday" (view "inbox").
"Today" in TUDU means tasks due today plus anything overdue that isn't done.
Dates are YYYY-MM-DD and times HH:MM in the person's own time zone.
Ticking off a repeating task makes its next copy automatically.
If a calendar is connected, list_calendar_events and create_calendar_event reach it.
Houseplants: list_plants, get_plant_care and log_plant_care (e.g. "I watered the monstera").
Where things are kept at home: find_things ("where is the drill?") and put_thing ("the drill is in the blue box now")."""


class ToolError(Exception):
    """A problem to tell the assistant about, as the result of the tool call."""


# ---------- Helpers ----------

def _today(value: str | None) -> date:
    if value:
        try:
            return date.fromisoformat(value)
        except ValueError:
            raise ToolError(f"'{value}' isn't a date like 2026-12-31")
    return date.today()


def _names(session: Session, user: User) -> tuple[dict[int, str], dict[int, str]]:
    projects = {p.id: p.name for p in session.exec(select(Project).where(Project.user_id == user.id))}
    labels = {lb.id: lb.name for lb in session.exec(select(Label).where(Label.user_id == user.id))}
    return projects, labels


def _task_out(task, projects: dict[int, str], labels: dict[int, str]) -> dict[str, Any]:
    """A task as the assistant sees it: only fields that are set, with names, not just ids."""
    d = task.model_dump(mode="json")
    out: dict[str, Any] = {"id": d["id"], "title": d["title"], "done": d["done"]}
    for key in ("notes", "due_date", "due_time", "duration_min", "recurrence", "remind_at", "done_at", "parent_id"):
        if d.get(key):
            out[key] = d[key]
    if d.get("recurrence") and d.get("recur_every", 1) != 1:
        out["recur_every"] = d["recur_every"]
    if d.get("priority"):
        out["priority"] = ["none", "low", "medium", "high"][d["priority"]]
    if d.get("project_id"):
        out["project"] = projects.get(d["project_id"], d["project_id"])
        out["project_id"] = d["project_id"]
    if d.get("label_ids"):
        out["labels"] = [labels.get(i, i) for i in d["label_ids"]]
    if d.get("time_spent_sec"):
        out["minutes_spent"] = round(d["time_spent_sec"] / 60)
    if d.get("timer_started_at"):
        out["timer_running_since"] = d["timer_started_at"]
    return out


def _tasks_out(session: Session, user: User, tasks) -> list[dict[str, Any]]:
    projects, labels = _names(session, user)
    return [_task_out(t, projects, labels) for t in tasks]


def _project_id(session: Session, user: User, project: Any) -> int | None:
    """A project id from an id or a name (any case). Empty means no project."""
    if project in (None, "", 0):
        return None
    if isinstance(project, int) or (isinstance(project, str) and project.isdigit()):
        return routes._get_project(session, user, int(project)).id
    name = str(project).strip().lower()
    for p in session.exec(select(Project).where(Project.user_id == user.id)):
        if p.name.strip().lower() == name:
            return p.id
    raise ToolError(f"There's no project called '{project}'. Use list_projects, or create_project first.")


def _label_ids(session: Session, user: User, names: list[Any] | None) -> list[int] | None:
    """Label ids from names (made if missing) or ids."""
    if names is None:
        return None
    existing = {lb.name.strip().lower(): lb.id for lb in session.exec(select(Label).where(Label.user_id == user.id))}
    ids = []
    for n in names:
        if isinstance(n, int):
            ids.append(n)
            continue
        key = str(n).strip().lower()
        if not key:
            continue
        if key not in existing:
            lb = Label(name=str(n).strip(), user_id=user.id)
            session.add(lb)
            session.commit()
            session.refresh(lb)
            existing[key] = lb.id
        ids.append(existing[key])
    return ids


PRIORITY = {"none": 0, "low": 1, "medium": 2, "high": 3}


def _priority(value: Any) -> int | None:
    if value is None:
        return None
    if isinstance(value, str):
        if value.lower() in PRIORITY:
            return PRIORITY[value.lower()]
        raise ToolError("priority must be none, low, medium or high")
    return int(value)


def _task_fields(session: Session, user: User, args: dict[str, Any]) -> dict[str, Any]:
    """Turn tool arguments into TaskCreate / TaskUpdate fields."""
    fields: dict[str, Any] = {}
    for key in ("title", "notes", "due_date", "due_time", "duration_min", "recurrence", "recur_every", "remind_at", "done"):
        if key in args:
            fields[key] = args[key] if args[key] != "" or key in ("notes",) else None
    if "priority" in args:
        fields["priority"] = _priority(args["priority"])
    if "project" in args:
        fields["project_id"] = _project_id(session, user, args["project"])
    if "labels" in args:
        fields["label_ids"] = _label_ids(session, user, args["labels"])
    return fields


# ---------- Tools ----------

TOOLS: dict[str, tuple[dict[str, Any], Callable]] = {}


def tool(name: str, description: str, properties: dict[str, Any] | None = None, required: list[str] | None = None,
         read_only: bool = False, destructive: bool = False):
    def wrap(fn):
        schema: dict[str, Any] = {"type": "object", "properties": properties or {}}
        if required:
            schema["required"] = required
        TOOLS[name] = (
            {
                "name": name,
                "description": description,
                "inputSchema": schema,
                "annotations": {"readOnlyHint": read_only, "destructiveHint": destructive},
            },
            fn,
        )
        return fn

    return wrap


DATE = {"type": "string", "description": "A date, YYYY-MM-DD"}
TODAY = {"type": "string", "description": "The person's date today, YYYY-MM-DD (so 'today' matches their clock)"}

TASK_PROPS: dict[str, Any] = {
    "title": {"type": "string"},
    "notes": {"type": "string", "description": "Longer notes (plain text)"},
    "due_date": {"type": ["string", "null"], "description": "YYYY-MM-DD; null removes the date"},
    "due_time": {"type": ["string", "null"], "description": "HH:MM on the due date"},
    "duration_min": {"type": ["integer", "null"], "description": "How long it takes, in minutes"},
    "priority": {"type": "string", "enum": ["none", "low", "medium", "high"]},
    "project": {"type": ["string", "integer", "null"], "description": "Project name or id; null takes it out of its project"},
    "labels": {"type": "array", "items": {"type": "string"}, "description": "Label names (new ones are made); replaces the task's labels"},
    "recurrence": {"type": ["string", "null"], "enum": ["daily", "weekdays", "weekly", "monthly", "yearly", "perweek", None]},
    "recur_every": {"type": "integer", "description": "Repeat every N days/weeks/months/years (default 1); for perweek, how many times a week (1-7, any days)"},
    "remind_at": {"type": ["string", "null"], "description": "When to send a reminder: ISO date-time with time zone, e.g. 2026-12-24T08:00:00+01:00"},
}


@tool(
    "list_tasks",
    "List tasks. view: 'today' (due today and overdue), 'inbox' (no date, no project), 'upcoming' (the next `days` days, "
    "default 7), 'range' (start to end), 'project' (one project), 'done' (recently finished) or 'all'. "
    "Like the app, today/upcoming/range leave out projects set to show their tasks only in the project. "
    "`search` filters by words in the title or notes. Subtasks are included with parent_id set.",
    {
        "view": {"type": "string", "enum": ["today", "inbox", "upcoming", "range", "project", "done", "all"]},
        "today": TODAY,
        "days": {"type": "integer"},
        "start": DATE,
        "end": DATE,
        "project": {"type": ["string", "integer"], "description": "Project name or id, for view 'project'"},
        "search": {"type": "string"},
        "include_done": {"type": "boolean", "description": "Also show finished tasks (default false)"},
    },
    read_only=True,
)
def list_tasks(session: Session, user: User, args: dict[str, Any]):
    view = args.get("view", "today")
    today = _today(args.get("today"))
    include_done = bool(args.get("include_done", False))
    q = select(Task).where(Task.user_id == user.id)
    if view == "today":
        q = q.where(Task.due_date != None, Task.due_date <= today, routes.outside_project(user.id))  # noqa: E711
        if not include_done:
            q = q.where(Task.done == False)  # noqa: E712
        else:
            q = q.where((Task.done == False) | (Task.due_date == today))  # noqa: E712
    elif view == "inbox":
        q = q.where(routes.in_inbox(user.id))
    elif view == "upcoming":
        q = q.where(Task.due_date >= today, Task.due_date <= today + timedelta(days=int(args.get("days", 7))))
        q = q.where(routes.outside_project(user.id))
    elif view == "range":
        q = q.where(Task.due_date >= _today(args.get("start")), Task.due_date <= _today(args.get("end")))
        q = q.where(routes.outside_project(user.id))
    elif view == "project":
        q = q.where(Task.project_id == _project_id(session, user, args.get("project")))
    elif view == "done":
        q = q.where(Task.done == True, Task.done_at >= utcnow() - timedelta(days=int(args.get("days", 7))))  # noqa: E712
        include_done = True
    elif view != "all":
        raise ToolError(f"Unknown view '{view}'")
    if not include_done:
        q = q.where(Task.done == False)  # noqa: E712
    if args.get("search"):
        words = f"%{args['search']}%"
        q = q.where(col(Task.title).ilike(words) | col(Task.notes).ilike(words))
    q = q.order_by(
        col(Task.done), col(Task.due_date).is_(None), col(Task.due_date), col(Task.sort_order),
        col(Task.due_time).is_(None), col(Task.due_time), col(Task.priority).desc(), col(Task.id),
    ).limit(500)
    tasks = routes._read(session, list(session.exec(q).all()))
    return {"today": today.isoformat(), "count": len(tasks), "tasks": _tasks_out(session, user, tasks)}


@tool("get_task", "One task with all its details and subtasks.", {"task_id": {"type": "integer"}}, ["task_id"], read_only=True)
def get_task(session: Session, user: User, args: dict[str, Any]):
    task = routes._read_one(session, routes._get_task(session, user, int(args["task_id"])))
    subs = routes._read(session, list(session.exec(
        select(Task).where(Task.parent_id == task.id).order_by(col(Task.sort_order), col(Task.id))
    ).all()))
    out = _tasks_out(session, user, [task])[0]
    out["subtasks"] = _tasks_out(session, user, subs)
    return out


@tool(
    "create_task",
    "Add a task. With no due_date and no project it goes under Someday, at the bottom of Today. Give parent_id to add a subtask.",
    {**TASK_PROPS, "parent_id": {"type": "integer", "description": "Make this a subtask of that task"}},
    ["title"],
)
def create_task(session: Session, user: User, args: dict[str, Any]):
    fields = _task_fields(session, user, args)
    if args.get("parent_id"):
        fields["parent_id"] = int(args["parent_id"])
    fields = {k: v for k, v in fields.items() if v is not None}
    task = routes.create_task(TaskCreate(**fields), session=session, user=user)
    return _tasks_out(session, user, [task])[0]


@tool(
    "update_task",
    "Change a task. Only the fields you give change. Set done true to tick it off (a repeating task then gets its "
    "next copy), or false to reopen it.",
    {"task_id": {"type": "integer"}, **TASK_PROPS, "done": {"type": "boolean"}, "today": TODAY},
    ["task_id"],
)
def update_task(session: Session, user: User, args: dict[str, Any]):
    fields = _task_fields(session, user, args)
    task = routes.update_task(
        int(args["task_id"]), TaskUpdate(**fields), session=session, x_local_date=args.get("today"), user=user
    )
    return _tasks_out(session, user, [task])[0]


@tool(
    "complete_task",
    "Tick off a task. A repeating task gets its next copy.",
    {"task_id": {"type": "integer"}, "today": TODAY},
    ["task_id"],
)
def complete_task(session: Session, user: User, args: dict[str, Any]):
    return update_task(session, user, {"task_id": args["task_id"], "done": True, "today": args.get("today")})


@tool("delete_task", "Delete a task and its subtasks for good.", {"task_id": {"type": "integer"}}, ["task_id"], destructive=True)
def delete_task(session: Session, user: User, args: dict[str, Any]):
    task = routes._get_task(session, user, int(args["task_id"]))
    title = task.title
    routes.delete_task(task.id, session=session, user=user)
    return {"deleted": True, "title": title}


@tool(
    "list_projects",
    "List projects with how many tasks each has and how many are done.",
    {"include_archived": {"type": "boolean"}},
    read_only=True,
)
def list_projects(session: Session, user: User, args: dict[str, Any]):
    projects = routes.list_projects(bool(args.get("include_archived", False)), session=session, user=user)
    return [p.model_dump(mode="json", include={"id", "name", "archived", "task_count", "done_count", "show_tasks", "deadline", "deadline_time"}) for p in projects]


@tool(
    "create_project",
    "Make a new project.",
    {"name": {"type": "string"}, "color": {"type": "string", "description": "CSS colour such as #6366f1"}},
    ["name"],
)
def create_project(session: Session, user: User, args: dict[str, Any]):
    body = ProjectCreate(name=args["name"], **({"color": args["color"]} if args.get("color") else {}))
    p = routes.create_project(body, session=session, user=user)
    return p.model_dump(mode="json", include={"id", "name"})


@tool(
    "get_project",
    "One project with its date and time, open tasks, ideas, materials (done = you have it), note titles and picture captions.",
    {"project": {"type": ["string", "integer"], "description": "Project name or id"}},
    ["project"],
    read_only=True,
)
def get_project(session: Session, user: User, args: dict[str, Any]):
    pid = _project_id(session, user, args["project"])
    if pid is None:
        raise ToolError("Say which project.")
    p = routes.get_project(pid, session=session, user=user)
    extras = project_extras.list_extras(pid, session=session, user=user)
    out = p.model_dump(mode="json", include={"id", "name", "deadline", "deadline_time", "task_count", "done_count"})
    tasks = session.exec(select(Task).where(Task.project_id == pid, Task.done == False, Task.parent_id == None))  # noqa: E711, E712
    out["open_tasks"] = [{"id": t.id, "title": t.title, "due_date": t.due_date and t.due_date.isoformat()} for t in tasks]
    out["ideas"] = [{"id": i.id, "text": i.text} for i in extras.items if i.kind == "idea"]
    out["materials"] = [{"id": i.id, "text": i.text, "amount": i.amount, "done": i.done} for i in extras.items if i.kind == "material"]
    notes = session.exec(select(Note).where(Note.user_id == user.id, Note.project_id == pid, Note.trashed_at == None))  # noqa: E711
    out["notes"] = [{"id": n.id, "title": n.title} for n in notes]
    out["pictures"] = [i.caption for i in extras.images]
    return out


@tool(
    "add_project_item",
    "Add an idea or a material to a project.",
    {
        "project": {"type": ["string", "integer"], "description": "Project name or id"},
        "kind": {"type": "string", "enum": ["idea", "material"]},
        "text": {"type": "string"},
        "amount": {"type": "string", "description": "For a material: how much, such as '3 bags'"},
    },
    ["project", "kind", "text"],
)
def add_project_item(session: Session, user: User, args: dict[str, Any]):
    pid = _project_id(session, user, args["project"])
    if pid is None:
        raise ToolError("Say which project.")
    body = ProjectItemCreate(kind=args["kind"], text=args["text"], amount=args.get("amount") or "")
    return project_extras.add_item(pid, body, session=session, user=user).model_dump(mode="json")


@tool("list_labels", "List labels (tags) for tasks.", read_only=True)
def list_labels(session: Session, user: User, args: dict[str, Any]):
    return [{"id": lb.id, "name": lb.name} for lb in routes.list_labels(session=session, user=user)]


@tool(
    "list_calendar_events",
    "Appointments in the person's calendars, from start to end (inclusive, at most a year).",
    {"start": DATE, "end": DATE},
    ["start", "end"],
    read_only=True,
)
async def list_calendar_events(session: Session, user: User, args: dict[str, Any]):
    cal = _calendar(user)
    start, end = _today(args["start"]), _today(args["end"])
    if end < start or end - start > timedelta(days=372):
        raise ToolError("Pick a range of at most a year")
    events = await cal.events(start, end)
    keep = ("title", "start", "end", "all_day", "location", "description", "calendar", "attendees", "status",
            "categories", "rrule", "alarms", "url", "meeting", "travel_before", "travel_after", "private", "recurring")
    return [{k: e[k] for k in keep if e.get(k) not in (None, "", [])} for e in events]


@tool(
    "create_calendar_event",
    "Add an appointment to the person's calendar. For all-day events give dates (end is the day after the "
    "last day). Otherwise give ISO date-times, e.g. 2026-12-24T15:00, plus timezone (e.g. Europe/Copenhagen).",
    {
        "title": {"type": "string"},
        "start": {"type": "string"},
        "end": {"type": "string"},
        "all_day": {"type": "boolean"},
        "timezone": {"type": "string", "description": "IANA time zone, e.g. Europe/Copenhagen"},
        "location": {"type": "string"},
        "description": {"type": "string"},
        "calendar": {"type": "string", "description": "Calendar name (default: the first one that can be written to)"},
        "invite": {
            "type": "array", "items": {"type": "string"},
            "description": "Email addresses to invite; the calendar server emails them the invitation",
        },
        "rrule": {"type": "string", "description": "iCalendar repeat rule, e.g. FREQ=WEEKLY;BYDAY=MO,TH or FREQ=MONTHLY;COUNT=6"},
        "reminders": {"type": "array", "items": {"type": "integer"}, "description": "Reminders, in minutes before the start"},
        "status": {"type": "string", "enum": ["confirmed", "tentative", "cancelled"]},
        "tags": {"type": "array", "items": {"type": "string"}},
        "url": {"type": "string", "description": "A link with details"},
        "meeting": {"type": "string", "description": "A video meeting link"},
        "travel_before": {"type": "integer", "description": "Minutes of travel before (blocked out, with a time-to-leave reminder)"},
        "private": {"type": "boolean", "description": "Shown only as busy to people the calendar is shared with"},
    },
    ["title", "start", "end"],
)
async def create_calendar_event(session: Session, user: User, args: dict[str, Any]):
    cal = _calendar(user)
    cals = [c for c in await cal.calendars() if c.writable]
    if not cals:
        raise ToolError("None of the calendars can be written to")
    wanted = (args.get("calendar") or "").strip().lower()
    target = next((c for c in cals if c.name.strip().lower() == wanted), None) if wanted else cals[0]
    if target is None:
        raise ToolError(f"No calendar called '{args['calendar']}'. Calendars: {', '.join(c.name for c in cals)}")
    data = EventInput(
        title=args["title"], start=args["start"], end=args["end"], all_day=bool(args.get("all_day", False)),
        location=args.get("location", ""), description=args.get("description", ""), timezone=args.get("timezone"),
        attendees=list(args.get("invite") or []) or None,
        rrule=args.get("rrule") or None,
        alarms=[{"kind": "remind", "minutes": int(m)} for m in args.get("reminders") or []] or None,
        status=args.get("status") or None,
        categories=list(args.get("tags") or []) or None,
        url=args.get("url") or None,
        meeting=args.get("meeting") or None,
        travel_before=args.get("travel_before"),
        private=args.get("private"),
    )
    try:
        with recording() as changes:
            await cal.create(target.url, data)
    except (CalendarError, ValueError) as e:
        raise ToolError(str(e))
    if changes:
        await asyncio.to_thread(invite_mail.tell_guests, user.id, changes)
    return {"created": True, "calendar": target.name, "title": data.title, "start": data.start, "end": data.end}


def _plant_out(p) -> dict[str, Any]:
    out: dict[str, Any] = {"id": p.id, "name": p.name}
    for key in ("species", "room", "light", "pot_cm", "notes", "last_watered"):
        v = getattr(p, key)
        if v:
            out[key] = v.isoformat() if hasattr(v, "isoformat") else v
    if p.pet_warning:
        out["poisonous_to_cats"] = p.pet_warning
    out["plan_on_calendar"] = {"best": "Best", "good": "Good enough"}.get(p.plan, "none")
    out["next_care"] = [{"kind": n.kind, "due_date": n.due_date.isoformat() if n.due_date else None, "task_id": n.task_id}
                        for n in p.next]
    return out


@tool("list_plants", "The person's houseplants, with when each needs care next.", read_only=True)
def list_plants(session: Session, user: User, args: dict[str, Any]):
    return [_plant_out(p) for p in plant_routes.list_plants(False, session=session, user=user)]


@tool(
    "get_plant_care",
    "A plant's care advice (the Best and Good enough plans) and its recent care log.",
    {"plant_id": {"type": "integer"}},
    ["plant_id"],
    read_only=True,
)
def get_plant_care(session: Session, user: User, args: dict[str, Any]):
    p = plant_routes.get_plant(int(args["plant_id"]), session=session, user=user)
    out = _plant_out(p)
    out["care"] = p.care
    out["log"] = [e.model_dump(mode="json", exclude={"plant_id"}) for e in
                  plant_routes.get_log(p.id, 20, session=session, user=user)]
    return out


@tool(
    "log_plant_care",
    "Note care done for a plant today, e.g. kind 'water'. If that care is scheduled, its task is ticked off and the "
    "next one is planned from today.",
    {
        "plant_id": {"type": "integer"},
        "kind": {"type": "string", "enum": ["water", "feed", "mist", "rotate", "clean", "prune", "repot", "check", "note"]},
        "note": {"type": "string"},
        "today": TODAY,
    },
    ["plant_id", "kind"],
)
def log_plant_care(session: Session, user: User, args: dict[str, Any]):
    p = plant_routes.add_log(
        int(args["plant_id"]), PlantLogCreate(kind=args["kind"], note=args.get("note", "")),
        session=session, user=user, x_local_date=args.get("today"),
    )
    return _plant_out(p)


@tool(
    "read_journal",
    "Read the person's journal (diary) pages, newest first: day, mood emoji and text. Give `day` for one page, or "
    "start/end and/or `search` (words that must all appear).",
    {"day": DATE, "start": DATE, "end": DATE, "search": {"type": "string"}},
    read_only=True,
)
def read_journal(session: Session, user: User, args: dict[str, Any]):
    if args.get("day"):
        d = _today(args["day"])
        pages = journal_routes.list_pages(start=d, end=d, session=session, user=user)
    else:
        pages = journal_routes.list_pages(
            q=args.get("search", ""),
            start=_today(args["start"]) if args.get("start") else None,
            end=_today(args["end"]) if args.get("end") else None,
            session=session, user=user,
        )
    return {"pages": [p.model_dump(mode="json", include={"day", "mood", "text"}) for p in pages[:100]]}


@tool(
    "write_journal",
    "Write in the person's journal for a day. mode 'append' (default) adds the text as a new paragraph at the end of "
    "that day's page; 'replace' replaces the page's text. `mood` (an emoji) is set only if given.",
    {
        "day": DATE,
        "text": {"type": "string"},
        "mood": {"type": "string", "description": "One emoji for how the day felt"},
        "mode": {"type": "string", "enum": ["append", "replace"]},
        "today": TODAY,
    },
    ["text"],
)
def write_journal(session: Session, user: User, args: dict[str, Any]):
    day = _today(args["day"]) if args.get("day") else _today(args.get("today"))
    page = journal_routes._find(session, user, day)
    text = args.get("text", "")
    if args.get("mode", "append") == "append" and page is not None and page.text.strip():
        text = page.text.rstrip() + "\n\n" + text
    mood = args["mood"] if "mood" in args else (page.mood if page else "")
    saved = journal_routes.write_page(day, JournalWrite(mood=mood, text=text), session=session, user=user)
    return saved.model_dump(mode="json", include={"day", "mood", "text"}) if saved else {"day": day.isoformat(), "deleted": True}


NOTE_FIELDS = {"id", "title", "body", "notebook", "pinned", "hidden", "owner", "mine", "can_edit", "updated_at"}


@tool(
    "read_notes",
    "Read the person's notes (Markdown), newest change first, including notes others shared with them. Give `id` "
    "for one note, or `search` (words that must all appear in the title or text). A note marked hidden has its text "
    "left out of lists; read it by `id` only when the person asks for that note.",
    {"id": {"type": "integer"}, "search": {"type": "string"}},
    read_only=True,
)
def read_notes(session: Session, user: User, args: dict[str, Any]):
    if args.get("id"):
        return note_routes.get_note(int(args["id"]), session=session, user=user).model_dump(mode="json", include=NOTE_FIELDS)
    notes = note_routes.list_notes(q=args.get("search", ""), session=session, user=user)
    return {"notes": [n.model_dump(mode="json", include=NOTE_FIELDS - ({"body"} if n.hidden else set())) for n in notes[:100]]}


@tool(
    "write_note",
    "Make a note, or change one (give `id`). Text is Markdown; '- [ ] item' makes a checklist line and [[Title]] "
    "links to another note. For an existing note, mode 'append' (default) adds the text at the end, 'replace' "
    "replaces the text. New notes are private.",
    {
        "id": {"type": "integer"},
        "title": {"type": "string"},
        "text": {"type": "string"},
        "notebook": {"type": "string"},
        "mode": {"type": "string", "enum": ["append", "replace"]},
    },
)
def write_note(session: Session, user: User, args: dict[str, Any]):
    from .models import NoteCreate, NoteUpdate

    text = args.get("text")
    if not args.get("id"):
        n = note_routes.create_note(
            NoteCreate(title=args.get("title", ""), body=text or "", notebook=args.get("notebook", "")),
            session=session, user=user,
        )
        return n.model_dump(mode="json", include=NOTE_FIELDS)
    note = note_routes.get_note(int(args["id"]), session=session, user=user)
    if text is not None and args.get("mode", "append") == "append" and note.body.strip():
        text = note.body.rstrip() + "\n\n" + text
    n = note_routes.update_note(
        note.id,
        NoteUpdate(title=args.get("title"), body=text, base_version=note.version, notebook=args.get("notebook")),
        session=session, user=user,
    )
    return n.model_dump(mode="json", include=NOTE_FIELDS)


@tool(
    "find_things",
    "Where things are kept at home, such as 'Hallway > Closet > Blue box' (null: no place written down). "
    "`query` is words from the thing's name, note or place; empty lists everything.",
    {"query": {"type": "string"}},
    read_only=True,
)
def find_things(session: Session, user: User, args: dict[str, Any]):
    return organizer_routes.find(session, user, str(args.get("query") or ""))


@tool(
    "put_thing",
    "Write down where a thing is kept. Give `id` (from find_things) to move one that is there, or `name` for a new one. "
    "`place` is a place that exists, as its name or whole path ('Hallway > Closet').",
    {"id": {"type": "integer"}, "name": {"type": "string"}, "place": {"type": "string"}},
    ["place"],
)
def put_thing(session: Session, user: User, args: dict[str, Any]):
    place = organizer_routes.place_called(session, user, str(args["place"]))
    if isinstance(place, list):
        raise ToolError("Which place? There are: " + ", ".join(place) if place else "No places are written down yet")
    c = organizer_routes.Context(session, user, None)
    if args.get("id"):
        organizer_routes.update_thing(int(args["id"]), organizer_routes.ThingUpdate(place_id=place.id), c)
    elif str(args.get("name") or "").strip():
        organizer_routes.add_things(organizer_routes.ThingsCreate(names=[str(args["name"])], place_id=place.id), c)
    else:
        raise ToolError("Say which thing: its id, or a name for a new one")
    return {"where": organizer_ai.paths(session.exec(select(StoragePlace).where(StoragePlace.user_id == user.id)).all())[place.id]}


def _calendar(user: User):
    return calendar_routes.get_calendar(user)


# ---------- JSON-RPC ----------

def _user_for(request: Request, session: Session) -> User | None:
    auth = request.headers.get("authorization", "")
    credential = auth[7:].strip() if auth.lower().startswith("bearer ") else request.query_params.get("key", "")
    if not credential:
        return None
    row = find_token(session, credential)
    if row is None:
        return None
    row.last_used_at = utcnow()
    session.add(row)
    session.commit()
    return session.get(User, row.user_id)


def _error(msg_id: Any, code: int, message: str) -> dict[str, Any]:
    return {"jsonrpc": "2.0", "id": msg_id, "error": {"code": code, "message": message}}


def _detail(e: Exception) -> str:
    if isinstance(e, HTTPException):
        return str(e.detail)
    if isinstance(e, ValidationError):
        return "; ".join(f"{'.'.join(map(str, err['loc'])) or 'input'}: {err['msg']}" for err in e.errors())
    return str(e)


async def _call_tool(session: Session, user: User, params: dict[str, Any]) -> dict[str, Any]:
    name = params.get("name")
    if name not in TOOLS:
        raise KeyError(name)
    fn = TOOLS[name][1]
    args = params.get("arguments") or {}
    try:
        result = fn(session, user, args)
        if inspect.isawaitable(result):
            result = await result
    except (ToolError, HTTPException, ValidationError, CalendarError, ValueError, KeyError, TypeError) as e:
        session.rollback()
        return {"content": [{"type": "text", "text": _detail(e)}], "isError": True}
    text = json.dumps(result, ensure_ascii=False, indent=1)
    out: dict[str, Any] = {"content": [{"type": "text", "text": text}], "isError": False}
    if isinstance(result, dict):
        out["structuredContent"] = result
    return out


async def _handle(session: Session, user: User, msg: dict[str, Any]) -> dict[str, Any] | None:
    method = msg.get("method")
    msg_id = msg.get("id")
    params = msg.get("params") or {}
    if "id" not in msg:  # a notification, such as notifications/initialized
        return None
    if method == "initialize":
        asked = params.get("protocolVersion")
        version = asked if asked in PROTOCOL_VERSIONS else PROTOCOL_VERSIONS[0]
        result = {
            "protocolVersion": version,
            "capabilities": {"tools": {"listChanged": False}},
            "serverInfo": {"name": "tudu", "title": "TUDU", "version": "1.0.0"},
            "instructions": INSTRUCTIONS + f"\nYou are acting for TUDU user '{user.username}'.",
        }
    elif method == "ping":
        result = {}
    elif method == "tools/list":
        result = {"tools": [spec for spec, _ in TOOLS.values()]}
    elif method == "tools/call":
        try:
            result = await _call_tool(session, user, params)
        except KeyError:
            return _error(msg_id, -32602, f"Unknown tool: {params.get('name')}")
    elif method in ("resources/list", "prompts/list"):
        result = {method.split("/")[0]: []}
    else:
        return _error(msg_id, -32601, f"Method not found: {method}")
    return {"jsonrpc": "2.0", "id": msg_id, "result": result}


@mcp.post("/mcp", include_in_schema=False)
async def mcp_post(request: Request, session: Session = Depends(get_session)):
    user = _user_for(request, session)
    if user is None:
        return JSONResponse(
            {"error": "Make an API key in TUDU's Settings and send it as 'Authorization: Bearer tudu_...'"},
            status_code=401,
            headers={"WWW-Authenticate": "Bearer"},
        )
    try:
        body = json.loads(await request.body())
    except ValueError:
        return JSONResponse(_error(None, -32700, "Parse error"), status_code=400)
    if isinstance(body, list):  # batches, from older clients
        answers = [a for m in body if isinstance(m, dict) and (a := await _handle(session, user, m)) is not None]
        return JSONResponse(answers) if answers else Response(status_code=202)
    if not isinstance(body, dict):
        return JSONResponse(_error(None, -32600, "Invalid request"), status_code=400)
    answer = await _handle(session, user, body)
    if answer is None:
        return Response(status_code=202)
    return JSONResponse(answer)


@mcp.get("/mcp", include_in_schema=False)
def mcp_get():
    # No server-to-client stream: everything comes back in the POST answers.
    return Response(status_code=405, headers={"Allow": "POST"})


@mcp.delete("/mcp", include_in_schema=False)
def mcp_delete():
    return Response(status_code=405, headers={"Allow": "POST"})
