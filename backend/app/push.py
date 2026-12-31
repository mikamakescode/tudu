"""Web Push: reminders and "time's up" alerts that reach a device even when TUDU is closed.

The server signs its messages with its own key pair (VAPID), made on first start and
kept in the data folder. Browsers deliver the messages through their push service.
"""

import asyncio
import base64
import json
import logging
import re
from collections.abc import Callable
from datetime import timedelta

from cryptography.hazmat.primitives import serialization
from py_vapid import Vapid02
from pywebpush import WebPushException, webpush
from sqlmodel import Session, select

from . import db
from .config import settings
from .i18n import tr, use
from .models import PushSubscription, Task, User, as_utc, utcnow

log = logging.getLogger("tudu")

CHECK_EVERY_SEC = 20
# Reminders that are more than this late (say the server was off) are skipped.
MAX_LATE = timedelta(hours=12)

_vapid: Vapid02 | None = None


def _key() -> Vapid02:
    global _vapid
    if _vapid is None:
        path = settings.data_dir / "push-key.pem"
        if path.exists():
            _vapid = Vapid02.from_file(str(path))
        else:
            settings.data_dir.mkdir(parents=True, exist_ok=True)
            _vapid = Vapid02()
            _vapid.generate_keys()
            _vapid.save_key(str(path))
    return _vapid


def public_key() -> str:
    raw = _key().public_key.public_bytes(
        serialization.Encoding.X962, serialization.PublicFormat.UncompressedPoint
    )
    return base64.urlsafe_b64encode(raw).rstrip(b"=").decode()


def send(session: Session, sub: PushSubscription, payload: dict) -> bool:
    """Send one notification. Forgets devices that have unsubscribed. True if delivered."""
    try:
        webpush(
            {"endpoint": sub.endpoint, "keys": {"p256dh": sub.p256dh, "auth": sub.auth}},
            json.dumps(payload),
            vapid_private_key=_key(),
            vapid_claims={"sub": settings.push_contact},
            ttl=60 * 60,
            timeout=10,
        )
        return True
    except WebPushException as e:
        status = getattr(e.response, "status_code", None)
        if status in (404, 410):
            session.delete(sub)
            session.commit()
        else:
            log.warning("Push to a device failed: %s", e)
    except Exception as e:  # network trouble: try again on the next reminder
        log.warning("Push to a device failed: %s", e)
    return False


# Own painted emoji: ":black_cat2:" in text, "my:black_cat2" as an icon. A
# notification can't show the picture, so the code is left out.
_OWN_EMOJI = re.compile(r"(?:my:[a-z0-9_]{1,29}\s?)|:(?=[a-z0-9_]*[a-z])[a-z0-9_]{1,29}:\s?")


def plain(text: str) -> str:
    return _OWN_EMOJI.sub("", text).strip() if isinstance(text, str) else text


def send_to(session: Session, user_id: int | None, message: Callable[[], dict]) -> None:
    """Send to every device of one person. The message is made here, so that it's in their language."""
    user = session.get(User, user_id)
    with use(user.language if user else None):
        payload = message()
        if payload.get("snooze"):
            # The buttons on the notification, which the browser draws without the app.
            payload |= {"snooze_label": tr("Snooze 10 min"), "dismiss_label": tr("Dismiss")}
    if str(payload.get("url", "")).startswith(("#/chat", "#/boards")):
        if user is not None and user.hides("chat"):  # they switched the Pigeon Post tab off
            return
    payload = {k: plain(v) if k in ("title", "body") else v for k, v in payload.items()}
    subs = session.exec(select(PushSubscription).where(PushSubscription.user_id == user_id))
    for sub in list(subs):
        send(session, sub, payload)


def _fmt(minutes: int) -> str:
    h, m = divmod(minutes, 60)
    return f"{h} h {m} min" if h and m else f"{h} h" if h else f"{m} min"


def check_once() -> None:
    """Send any reminders that are due and alert when a timer runs out."""
    with Session(db.engine) as session:
        t = utcnow()
        due = session.exec(
            select(Task).where(
                Task.remind_at != None,  # noqa: E711
                Task.remind_at <= t,
                Task.reminder_sent_at == None,  # noqa: E711
                Task.done == False,  # noqa: E712
            )
        ).all()
        for task in due:
            task.reminder_sent_at = t
            session.add(task)
            session.commit()
            if t - as_utc(task.remind_at) > MAX_LATE:
                continue

            def body() -> str:
                return tr("Due {time}", time=task.due_time) if task.due_time else tr("Reminder")

            send_to(session, task.user_id, lambda: {"title": task.title, "body": body(), "tag": f"task-{task.id}", "task": task.id})

        running = session.exec(
            select(Task).where(
                Task.timer_started_at != None,  # noqa: E711
                Task.duration_min != None,  # noqa: E711
                Task.timer_alerted == False,  # noqa: E712
            )
        ).all()
        for task in running:
            spent = task.time_spent_sec + (t - as_utc(task.timer_started_at)).total_seconds()
            if spent >= task.duration_min * 60:
                task.timer_alerted = True
                session.add(task)
                session.commit()
                send_to(
                    session,
                    task.user_id,
                    lambda: {
                        "title": tr("Time's up: {title}", title=task.title),
                        "body": tr("You planned {time}. The timer keeps counting.", time=_fmt(task.duration_min)),
                        "tag": f"timer-{task.id}",
                        "task": task.id,
                    },
                )


async def run_forever() -> None:
    while True:
        try:
            await asyncio.to_thread(check_once)
        except Exception:
            log.exception("Reminder check failed")
        try:
            from . import habit_push
            await asyncio.to_thread(habit_push.check)
        except Exception:
            log.exception("Habit reminder check failed")
        try:
            from . import event_push
            await event_push.check()
        except Exception:
            log.exception("Appointment reminder check failed")
        await asyncio.sleep(CHECK_EVERY_SEC)
