import asyncio
from datetime import datetime, timedelta, timezone
from zoneinfo import ZoneInfo

from sqlmodel import Session, select

from app import db, event_push, push
from app.models import EventAlarmSent, PushSubscription, User

CPH = ZoneInfo("Europe/Copenhagen")


def ev(start, alarms, **kw):
    return {"uid": "u1", "title": "Dentist", "start": start, "all_day": False, "alarms": alarms, "status": "confirmed", **kw}


def test_due_alarms_fire_once_in_their_window():
    now = datetime(2026, 12, 22, 12, 0, tzinfo=timezone.utc)  # 13:00 in Copenhagen
    e = ev("2026-12-22T14:00:00+01:00", [{"kind": "remind", "minutes": 60, "before": 60}], location="Nørregade 12")
    [(key, note)] = event_push.due_alarms([e], now, CPH)
    assert note["title"] == "📅 Dentist" and note["body"] == "In 1 h · 14:00 · Nørregade 12"
    assert event_push.due_alarms([e], now - timedelta(minutes=1), CPH) == []  # not yet
    assert event_push.due_alarms([e], now + timedelta(minutes=20), CPH) == []  # too late: skipped
    assert event_push.due_alarms([{**e, "status": "cancelled"}], now, CPH) == []


def test_leave_alarm_counts_travel_time_and_all_day_uses_local_midnight():
    now = datetime(2026, 12, 22, 12, 40, tzinfo=timezone.utc)
    e = ev("2026-12-22T14:00:00+01:00", [{"kind": "leave", "minutes": 0, "before": 20}], travel_before=20)
    [(_, note)] = event_push.due_alarms([e], now, CPH)
    assert note["body"].startswith("Time to leave (20 min travel) · 14:00")
    day = {"uid": "b", "title": "Birthday", "start": "2026-12-24", "all_day": True, "alarms": [{"kind": "remind", "minutes": 1440, "before": 1440}]}
    [(_, note)] = event_push.due_alarms([day], datetime(2026, 12, 22, 23, 0, tzinfo=timezone.utc), CPH)
    assert note["body"] == "In 1 day · all day"


def test_agenda_and_week_text():
    events = [ev("2026-12-21T09:00:00+01:00", []), {**ev("2026-12-21", []), "all_day": True, "title": "Holiday"},
              ev("2026-12-23T18:00:00+01:00", [], title="Yoga")]
    text = event_push.agenda_text(events, datetime(2026, 12, 21).date(), CPH, tasks=2)
    assert text == "All day Holiday\n09:00 Dentist\n2 tasks for today"
    assert event_push.week_text(events, datetime(2026, 12, 21).date(), CPH).startswith("3 appointments. Busiest: Monday (2)")


def test_settings_and_snooze(client, monkeypatch):
    assert client.get("/api/calendar/notify").json() == {"alarms": True, "agenda_time": "", "weekly": False, "tz": "UTC"}
    r = client.put("/api/calendar/notify", json={"alarms": True, "agenda_time": "07:30", "weekly": True, "tz": "Europe/Copenhagen"})
    assert r.status_code == 200 and r.json()["agenda_time"] == "07:30"
    assert client.put("/api/calendar/notify", json={"agenda_time": "7.30", "tz": "UTC"}).status_code == 422
    assert client.put("/api/calendar/notify", json={"tz": "Mars/Base"}).status_code == 422

    sent = []
    monkeypatch.setattr(push, "send_to", lambda s, uid, payload: sent.append(payload()))

    # One fixed start time: worked out on every call, a new second gave a "new" appointment.
    start_at = (datetime.now(timezone.utc) + timedelta(minutes=30)).astimezone(CPH).replace(microsecond=0)

    class FakeCal:
        async def events(self, start, end):
            return [ev(start_at.isoformat(), [{"kind": "remind", "minutes": 30, "before": 30}])]

    import app.calendar_routes as cr
    monkeypatch.setattr(cr, "client_for", lambda user: FakeCal())
    with Session(db.engine) as s:
        user = s.exec(select(User)).first()
        s.add(PushSubscription(endpoint="https://push.invalid/1", user_id=user.id, p256dh="x", auth="y"))
        s.commit()
    asyncio.run(event_push.check())
    reminders = [p for p in sent if p["tag"].startswith("event-")]
    assert len(reminders) == 1 and reminders[0]["body"].startswith("In 30 min")
    asyncio.run(event_push.check())
    assert len([p for p in sent if p["tag"].startswith("event-")]) == 1  # only once

    token = reminders[0]["snooze"]
    assert client.post("/api/push/snooze", json={"token": token}).status_code == 204
    assert client.post("/api/push/snooze", json={"token": token}).status_code == 404  # used up
    with Session(db.engine) as s:
        row = s.exec(select(EventAlarmSent)).one()
        row.snooze_until = datetime.now(timezone.utc) - timedelta(seconds=1)
        s.add(row)
        s.commit()
    asyncio.run(event_push.check())
    again = [p for p in sent if p["tag"].startswith("event-")]
    assert len(again) == 2 and again[1]["title"] == "📅 Dentist" and again[1]["snooze"] != token
