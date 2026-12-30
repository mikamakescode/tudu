"""Appointment reminders, a morning agenda and a week-ahead message, sent by Web Push.

Reminders are the appointment's own alarms (VALARM), so the ones set in
TUDU or another calendar app all arrive. Only devices that turned on
reminders in Settings get them. A notification's "Snooze" button brings it back
10 minutes later.
"""

import logging
import re
import secrets
from datetime import date, datetime, time, timedelta
from zoneinfo import ZoneInfo

from fastapi import APIRouter, Depends, HTTPException
from pydantic import BaseModel, Field
from sqlmodel import Session, select

from . import db, push
from .auth import require_auth
from .calendar import CalendarError
from .db import get_session
from .event_props import zone_ok
from .i18n import long_date, speak, tr, weekday
from .models import EventAlarmSent, EventNotify, EventNotifyBody, PushSubscription, Task, User, as_utc, utcnow
from .routes import outside_project

log = logging.getLogger("tudu")

# A reminder found more than this late (the server was off, or the appointment was
# moved into the past) is skipped instead of arriving late.
LATE = timedelta(minutes=15)
SNOOZE = timedelta(minutes=10)
KEEP = timedelta(days=14)

notify_api = APIRouter(prefix="/api/calendar", dependencies=[Depends(require_auth)])
snooze_api = APIRouter(prefix="/api/push")


def _start(e: dict, tz: ZoneInfo) -> datetime | None:
    try:
        if e.get("all_day"):
            return datetime.combine(date.fromisoformat(e["start"][:10]), time(), tz)
        s = datetime.fromisoformat(e["start"])
        return s if s.tzinfo else s.replace(tzinfo=tz)
    except (KeyError, ValueError):
        return None


def _hm(minutes: int) -> str:
    if minutes % 1440 == 0 and minutes:
        d = minutes // 1440
        return (tr("{n} day", n=d) if d == 1 else tr("{n} days", n=d))
    h, m = divmod(minutes, 60)
    return f"{h} h {m} min" if h and m else f"{h} h" if h else f"{m} min"


def due_alarms(events: list[dict], now: datetime, tz: ZoneInfo) -> list[tuple[str, dict]]:
    """Reminders whose time has come (within LATE), as (key, notification)."""
    out = []
    for e in events:
        if e.get("status") == "cancelled":
            continue
        start = _start(e, tz)
        if start is None:
            continue
        for a in e.get("alarms") or []:
            before = int(a.get("before", a.get("minutes", 0)))
            fire = start - timedelta(minutes=before)
            if not (now - LATE <= fire <= now):
                continue
            key = f"{e.get('uid', '')}|{e['start']}|{a.get('kind', 'remind')}|{before}"[:700]
            at = tr("all day") if e.get("all_day") else start.strftime("%H:%M")
            where = f" · {e['location']}" if e.get("location") else ""
            kind = a.get("kind", "remind")
            if kind == "leave":
                lead = tr("Time to leave ({time} travel)", time=_hm(int(e.get("travel_before") or 0))) if e.get("travel_before") else tr("Time to leave")
            elif kind == "prep":
                lead = tr("Time to get ready")
            elif before == 0:
                lead = tr("Starting now")
            else:
                lead = tr("In {time}", time=_hm(before))
            body = f"{lead} · {at}{where}"
            if a.get("note"):
                body += f"\n{a['note']}"
            title = f"{e.get('icon') or '📅'} {e.get('title') or tr('Appointment')}"
            out.append((key, {"title": title[:600], "body": body[:1000], "tag": f"event-{key}"[:200]}))
    return out


def _local_day(e: dict, tz: ZoneInfo) -> str:
    s = _start(e, tz)
    return s.astimezone(tz).date().isoformat() if s else ""


def agenda_text(events: list[dict], day: date, tz: ZoneInfo, tasks: int) -> str:
    todays = sorted((e for e in events if e.get("status") != "cancelled" and _local_day(e, tz) == day.isoformat()),
                    key=lambda e: (not e.get("all_day"), e["start"]))
    lines = []
    for e in todays[:6]:
        at = tr("All day") if e.get("all_day") else _start(e, tz).astimezone(tz).strftime("%H:%M")
        lines.append(f"{at} {e.get('title') or tr('Appointment')}")
    if len(todays) > 6:
        lines.append(tr("and {n} more", n=len(todays) - 6))
    if not todays:
        lines.append(tr("No appointments today."))
    if tasks:
        lines.append(tr("{n} task for today", n=tasks) if tasks == 1 else tr("{n} tasks for today", n=tasks))
    return "\n".join(lines)


def week_text(events: list[dict], monday: date, tz: ZoneInfo) -> str:
    days = [(monday + timedelta(days=i)).isoformat() for i in range(7)]
    per = {d: [e for e in events if e.get("status") != "cancelled" and _local_day(e, tz) == d] for d in days}
    total = sum(len(v) for v in per.values())
    if not total:
        return tr("A free week: no appointments.")
    busiest = max(days, key=lambda d: len(per[d]))
    names = {"n": total, "day": weekday(date.fromisoformat(busiest)), "count": len(per[busiest])}
    first = next(e for d in days for e in per[d])
    names["first"] = first.get("title") or tr("Appointment")
    if total == 1:
        return tr("{n} appointment. Busiest: {day} ({count}). First: {first}.", **names)
    return tr("{n} appointments. Busiest: {day} ({count}). First: {first}.", **names)


def _prefs(session: Session, user_id: int) -> EventNotify:
    return session.get(EventNotify, user_id) or EventNotify(user_id=user_id)


async def check() -> None:
    """One round: reminders that are due, snoozed ones that are back, agendas."""
    from .calendar_routes import client_for

    with Session(db.engine) as session:
        ids = {i for i in session.exec(select(PushSubscription.user_id)).all() if i}
        people = [(u, _prefs(session, u.id)) for u in session.exec(select(User).where(User.id.in_(ids))).all()] if ids else []
        # Keep them readable after the commits below and outside this session.
        session.expunge_all()
        now = utcnow()
        for row in session.exec(select(EventAlarmSent).where(EventAlarmSent.snooze_until != None, EventAlarmSent.snooze_until <= now)).all():  # noqa: E711
            row.snooze_until = None
            row.token = secrets.token_urlsafe(24)
            session.add(row)
            session.commit()
            push.send_to(session, row.user_id, lambda: {"title": row.title, "body": row.body, "tag": f"event-{row.id}", "snooze": row.token})
        old = session.exec(select(EventAlarmSent).where(EventAlarmSent.sent_at < now - KEEP)).all()
        for row in old:
            session.delete(row)
        if old:
            session.commit()

    for user, prefs in people:
        speak(user.language)
        cal = client_for(user)
        if not (prefs.alarms or prefs.agenda_time or prefs.weekly):
            continue
        tz = ZoneInfo(prefs.tz if zone_ok(prefs.tz) else "UTC")
        now = utcnow()
        local = now.astimezone(tz)
        today = local.date()
        try:
            # Alarms can be up to a week before; the client keeps this for 2 minutes.
            events = await cal.events(today - timedelta(days=1), today + timedelta(days=8))
        except CalendarError as e:
            log.info("Appointment reminders for %s: %s", user.username, e)
            continue
        with Session(db.engine) as session:
            if prefs.alarms:
                for key, note in due_alarms(events, now, tz):
                    seen = session.exec(select(EventAlarmSent).where(EventAlarmSent.user_id == user.id, EventAlarmSent.key == key)).first()
                    if seen:
                        continue
                    row = EventAlarmSent(user_id=user.id, key=key, title=note["title"], body=note["body"], token=secrets.token_urlsafe(24))
                    session.add(row)
                    session.commit()
                    push.send_to(session, user.id, lambda: {**note, "snooze": row.token})
            at = prefs.agenda_time or "08:00"
            hm = local.strftime("%H:%M")
            stored = session.get(EventNotify, user.id)
            if prefs.agenda_time and hm >= prefs.agenda_time and prefs.last_agenda != today.isoformat() and stored:
                stored.last_agenda = today.isoformat()
                session.add(stored)
                session.commit()
                tasks = len(session.exec(select(Task.id).where(Task.user_id == user.id, Task.due_date == today, Task.done == False, outside_project(user.id))).all())  # noqa: E712
                push.send_to(session, user.id, lambda: {"title": tr("Today, {date}", date=long_date(today)),
                                                "body": agenda_text(events, today, tz, tasks), "tag": "agenda"})
            if prefs.weekly and today.weekday() == 0 and hm >= at and prefs.last_weekly != today.isoformat() and stored:
                stored.last_weekly = today.isoformat()
                session.add(stored)
                session.commit()
                push.send_to(session, user.id, lambda: {"title": tr("Your week ahead"), "body": week_text(events, today, tz), "tag": "week"})


# ---------- Settings ----------

def _read(p: EventNotify) -> dict:
    return {"alarms": p.alarms, "agenda_time": p.agenda_time, "weekly": p.weekly, "tz": p.tz}


@notify_api.get("/notify")
def get_notify(user: User = Depends(require_auth), session: Session = Depends(get_session)):
    return _read(_prefs(session, user.id))


@notify_api.put("/notify")
def put_notify(body: EventNotifyBody, user: User = Depends(require_auth), session: Session = Depends(get_session)):
    if body.agenda_time and not re.fullmatch(r"([01]\d|2[0-3]):[0-5]\d", body.agenda_time):
        raise HTTPException(422, tr("The agenda time must look like 07:30"))
    if not zone_ok(body.tz):
        raise HTTPException(422, tr("Unknown time zone"))
    p = session.get(EventNotify, user.id) or EventNotify(user_id=user.id)
    p.alarms, p.agenda_time, p.weekly, p.tz = body.alarms, body.agenda_time, body.weekly, body.tz
    session.add(p)
    session.commit()
    session.refresh(p)
    return _read(p)


class SnoozeBody(BaseModel):
    token: str = Field(min_length=10, max_length=64)


@snooze_api.post("/snooze", status_code=204)
def snooze(body: SnoozeBody, session: Session = Depends(get_session)):
    """The notification's Snooze button (the service worker has no login; the code is the proof)."""
    row = session.exec(select(EventAlarmSent).where(EventAlarmSent.token == body.token)).first()
    if row is None or utcnow() - as_utc(row.sent_at) > timedelta(days=1):
        raise HTTPException(404, tr("This reminder can't be snoozed any more"))
    row.snooze_until = utcnow() + SNOOZE
    row.token = ""
    session.add(row)
    session.commit()
