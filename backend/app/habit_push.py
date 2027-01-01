"""Habit reminders for browsers, sent by Web Push. The Android app sets its own alarms."""

from datetime import datetime, timedelta
from zoneinfo import ZoneInfo

from sqlmodel import Session, col, select

from . import db, push
from .event_props import zone_ok
from .habit_models import Habit, Person
from .habit_routes import _counter
from .i18n import tr
from .models import User, utcnow

# A reminder found more than this late (the server was off) is skipped.
LATE = timedelta(minutes=15)


def check() -> None:
    """Remind of the habits whose time has come, once a day, unless they are done already."""
    with Session(db.engine) as session:
        rows = session.exec(
            select(Habit, User).join(User, col(User.id) == Habit.user_id).where(Habit.remind_at != "", col(Habit.paused_on).is_(None))
        ).all()
        for habit, user in rows:
            now = utcnow().astimezone(ZoneInfo(habit.remind_tz if zone_ok(habit.remind_tz) else "UTC"))
            hour, minute = map(int, habit.remind_at.split(":"))
            at = datetime(now.year, now.month, now.day, hour, minute, tzinfo=now.tzinfo)
            if not at <= now <= at + LATE or habit.reminded_on == now.date() or user.hides("goals"):
                continue
            habit.reminded_on = now.date()
            session.add(habit)
            session.commit()
            if not _counter(session, habit, now.date()).wanted():
                continue
            person = session.get(Person, habit.person_id)

            def note() -> dict:
                who = "" if person is None or person.is_me else f"{person.name}: "
                return {
                    "title": f"{habit.icon} {who}{habit.title}".strip(),
                    "body": habit.target or tr("Reminder"),
                    "tag": f"habit-{habit.id}",
                    "url": f"#/sit/{habit.id}" if habit.minutes else f"#/habits/{habit.id}",
                }

            push.send_to(session, user.id, note)
