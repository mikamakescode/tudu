"""Richer appointments: repeat rules, reminders, status, colours, links, travel time, time zones,
"this and following" changes, and private appointments in shared calendars."""

from datetime import date, timedelta

import httpx
import pytest

from app.calendar import CalDAVClient, CalendarError, EventInput
from app.calendar_routes import hide_private
from tests.test_calendar import PASSWORD, USER, WEEKLY, put_ics, run, server  # noqa: F401  (fixture)


def _cal(server):
    cal = CalDAVClient(server, USER, PASSWORD)
    return cal, run(cal.calendars())[0].url


def _raw(server, href):
    return httpx.get(href, auth=(USER, PASSWORD)).text


def test_extras_round_trip_and_survive_older_apps(server):
    cal, home = _cal(server)
    run(cal.create(home, EventInput(
        title="Dentist", start="2026-12-03T14:00:00", end="2026-12-03T15:00:00", timezone="Europe/Copenhagen",
        status="tentative", priority=3, private=True, color="seagreen", categories=["Health", "health", "Me"],
        url="example.com/booking", meeting="https://meet.example.com/abc", icon="🦷",
        travel_before=20, travel_after=15, project_id=7,
        alarms=[{"kind": "remind", "minutes": 60}, {"kind": "leave", "minutes": 5}, {"kind": "prep", "minutes": 1440, "note": "floss"}],
        attachments=[{"url": "https://example.com/letter.pdf", "name": "Letter"}],
    )))
    (e,) = run(cal.events(date(2026, 12, 3), date(2026, 12, 3)))
    assert e["start"] == "2026-12-03T14:00:00+01:00" and e["tz"] == "Europe/Copenhagen"
    assert e["status"] == "tentative" and e["priority"] == 3 and e["private"]
    assert e["color_name"] == "seagreen" and e["event_color"] == "#2e8b57"
    assert e["categories"] == ["Health", "Me"]
    assert e["url"] == "https://example.com/booking" and e["meeting"] == "https://meet.example.com/abc"
    assert e["icon"] == "🦷" and e["travel_before"] == 20 and e["travel_after"] == 15 and e["project_id"] == 7
    assert e["attachments"] == [{"url": "https://example.com/letter.pdf", "name": "Letter"}]
    assert e["alarms"] == [
        {"kind": "prep", "minutes": 1440, "note": "floss"},
        {"kind": "remind", "minutes": 60, "note": ""},
        {"kind": "leave", "minutes": 5, "note": ""},
    ]
    raw = _raw(server, e["href"])
    # Standard properties, so other calendar apps see the same thing.
    assert "TRIGGER:-PT25M" in raw  # leave 5 minutes before the 20 minute journey
    assert "CLASS:PRIVATE" in raw and "PRIORITY:1" in raw and "COLOR:seagreen" in raw
    assert "STATUS:TENTATIVE" in raw and "CATEGORIES:Health,Me" in raw

    # An older app (or the Android app) saves without the new fields: nothing is lost.
    run(cal.update(e["href"], e["etag"], EventInput(
        title="Dentist!", start="2026-12-03T14:00:00+01:00", end="2026-12-03T15:30:00+01:00",
    )))
    (e,) = run(cal.events(date(2026, 12, 3), date(2026, 12, 3)))
    assert e["title"] == "Dentist!" and e["end"] == "2026-12-03T15:30:00+01:00"
    assert e["color_name"] == "seagreen" and e["private"] and len(e["alarms"]) == 3
    assert "Time to leave: Dentist!" in _raw(server, e["href"])

    # Done, then cleared extras.
    run(cal.update(e["href"], e["etag"], EventInput(
        title="Dentist!", start=e["start"], end=e["end"], status="done", alarms=[], categories=[], color="",
        private=False, travel_before=0,
    )))
    (e,) = run(cal.events(date(2026, 12, 3), date(2026, 12, 3)))
    assert e["status"] == "done" and e["alarms"] == [] and e["categories"] == [] and not e["private"]
    assert e["color_name"] == "" and e["travel_before"] == 0


def test_bad_values_are_refused(server):
    cal, home = _cal(server)
    for bad in (
        dict(rrule="FREQ=HOURLY"), dict(rrule="FREQ=DAILY;COUNT=3;UNTIL=20270101"), dict(url="javascript:alert(1)"),
        dict(color="not a colour!"), dict(alarms=[{"kind": "nag", "minutes": 5}]),
    ):
        with pytest.raises(CalendarError):
            run(cal.create(home, EventInput(title="x", start="2026-12-03", end="2026-12-04", all_day=True, **bad)))


def test_custom_repeat_rule_with_end_and_time_zone(server):
    cal, home = _cal(server)
    # Every other Monday and Wednesday at 9:00 New York time, until the end of January.
    run(cal.create(home, EventInput(
        title="Call", start="2026-12-07T09:00:00", end="2026-12-07T09:30:00", timezone="America/New_York",
        rrule="FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,WE;UNTIL=20270131",
    )))
    events = run(cal.events(date(2026, 12, 1), date(2027, 3, 1)))
    assert [e["start"] for e in events][:4] == [
        "2026-12-07T09:00:00-05:00", "2026-12-09T09:00:00-05:00",
        "2026-12-21T09:00:00-05:00", "2026-12-23T09:00:00-05:00",
    ]
    assert events[-1]["start"].startswith("2027-01-20")
    assert all(e["rrule"].startswith("FREQ=WEEKLY") and "UNTIL=20270201T045959Z" in e["rrule"] for e in events)
    assert events[0]["tz"] == "America/New_York"


def test_daylight_saving_keeps_wall_clock_time(server):
    cal, home = _cal(server)
    run(cal.create(home, EventInput(
        title="Swim", start="2027-03-25T07:00:00", end="2027-03-25T08:00:00", timezone="Europe/Copenhagen",
        rrule="FREQ=DAILY;COUNT=4",
    )))
    events = run(cal.events(date(2027, 3, 25), date(2027, 3, 31)))
    # Summer time starts on 28 March: still 7:00 local, the offset changes.
    assert [e["start"] for e in events] == [
        "2027-03-25T07:00:00+01:00", "2027-03-26T07:00:00+01:00",
        "2027-03-27T07:00:00+01:00", "2027-03-28T07:00:00+02:00",
    ]


def test_this_and_following(server):
    put_ics(server, "weekly", WEEKLY)  # Standup every Monday 9:00 from 30 November
    cal, home = _cal(server)
    events = run(cal.events(date(2026, 11, 30), date(2026, 12, 28)))
    third = events[2]  # 14 December
    run(cal.update(third["href"], third["etag"], EventInput(
        title="Standup (new time)", start="2026-12-14T10:00:00", end="2026-12-14T10:30:00",
        timezone="Europe/Copenhagen",
    ), occurrence=third["occurrence"], following=True))
    events = run(cal.events(date(2026, 11, 30), date(2026, 12, 28)))
    assert [(e["start"][:16], e["title"]) for e in events] == [
        ("2026-11-30T09:00", "Standup"), ("2026-12-07T09:00", "Standup"),
        ("2026-12-14T10:00", "Standup (new time)"), ("2026-12-21T10:00", "Standup (new time)"),
        ("2026-12-28T10:00", "Standup (new time)"),
    ]
    assert events[2]["related"] == "weekly-1"

    # Delete the new series from 28 December on: it ends on the 21st.
    last = events[-1]
    run(cal.delete(last["href"], last["etag"], occurrence=last["occurrence"], following=True))
    events = run(cal.events(date(2026, 11, 30), date(2027, 1, 31)))
    assert [e["start"][:10] for e in events] == ["2026-11-30", "2026-12-07", "2026-12-14", "2026-12-21"]


def test_following_from_the_first_repeat_changes_everything(server):
    put_ics(server, "weekly", WEEKLY)
    cal, _ = _cal(server)
    first = run(cal.events(date(2026, 11, 30), date(2026, 11, 30)))[0]
    run(cal.update(first["href"], first["etag"], EventInput(
        title="Daily", start=first["start"], end=first["end"], rrule="FREQ=DAILY;COUNT=3",
    ), occurrence=first["occurrence"], following=True))
    events = run(cal.events(date(2026, 11, 30), date(2026, 12, 31)))
    assert [e["start"][:10] for e in events] == ["2026-11-30", "2026-12-01", "2026-12-02"]


def test_optional_guests(server):
    cal, home = _cal(server)
    cal.addresses = ["mika@example.com"]
    run(cal.create(home, EventInput(
        title="Party", start="2026-12-24", end="2026-12-25", all_day=True,
        attendees=["a@example.com", "b@example.com"], optional_guests=["b@example.com"],
    )))
    (e,) = run(cal.events(date(2026, 12, 24), date(2026, 12, 24)))
    assert {g["email"]: g["optional"] for g in e["attendees"]} == {"a@example.com": False, "b@example.com": True}


def test_private_appointments_show_as_busy_to_others():
    ev = {"title": "Lunch", "private": False}
    assert hide_private(ev) is ev
    hidden = hide_private({"title": "Therapy", "private": True, "location": "x", "start": "s", "description": "d"})
    assert hidden["title"] == "Busy" and hidden["location"] == "" and hidden["start"] == "s"


def test_tasks_link_to_appointments_and_projects_have_deadlines(client):
    p = client.post("/api/projects", json={"name": "Move house", "deadline": "2027-02-01"}).json()
    assert p["deadline"] == "2027-02-01"
    t = client.post("/api/tasks", json={"title": "Pack books", "event_uid": "abc-123", "due_date": "2027-01-30"}).json()
    assert t["event_uid"] == "abc-123" and t["milestone"] is False
    m = client.post("/api/tasks", json={"title": "Keys handed over", "project_id": p["id"], "milestone": True, "due_date": "2027-02-01"}).json()
    assert m["milestone"]
    # Changing something else leaves the link alone.
    t = client.patch(f"/api/tasks/{t['id']}", json={"title": "Pack all books"}).json()
    assert t["event_uid"] == "abc-123"
    p = client.patch(f"/api/projects/{p['id']}", json={"deadline": None}).json()
    assert p["deadline"] is None


def test_task_becomes_a_project_with_its_subtasks(client):
    t = client.post("/api/tasks", json={"title": "Plan the garden", "notes": "South side", "due_date": "2027-04-01"}).json()
    a = client.post("/api/tasks", json={"title": "Buy seeds", "parent_id": t["id"]}).json()
    p = client.post(f"/api/tasks/{t['id']}/to-project").json()
    assert p["name"] == "Plan the garden" and p["deadline"] == "2027-04-01" and p["task_count"] == 2
    tasks = {x["title"]: x for x in client.get("/api/tasks").json()}
    assert "Plan the garden" not in tasks
    assert tasks["Buy seeds"]["project_id"] == p["id"] and tasks["Buy seeds"]["parent_id"] is None
    assert tasks["Notes"]["notes"] == "South side"
    assert a["id"] == tasks["Buy seeds"]["id"]


def test_make_rename_delete_calendar_and_import_export(server):
    cal, home = _cal(server)
    made = run(cal.make_calendar("Family & friends", "#aa3355"))
    names = {c.name: c for c in run(cal.calendars())}
    assert "Family & friends" in names and names["Family & friends"].color == "#aa3355"
    run(cal.change_calendar(made.url, "Family", "#112233"))
    names = {c.name: c for c in run(cal.calendars())}
    assert "Family" in names and names["Family"].color == "#112233"

    run(cal.create(home, EventInput(title="Exported", start="2026-12-03", end="2026-12-04", all_day=True, rrule="FREQ=YEARLY")))
    name, text = run(cal.export(home))
    assert "SUMMARY:Exported" in text and "RRULE:FREQ=YEARLY" in text

    # Import that file into the new calendar, twice: no copies the second time.
    assert run(cal.import_ics(made.url, text)) == {"added": 1, "skipped": 0}
    assert run(cal.import_ics(made.url, text)) == {"added": 0, "skipped": 1}
    titles = [(e["title"], e["calendar"]) for e in run(cal.events(date(2026, 12, 3), date(2026, 12, 3)))]
    assert ("Exported", "Family") in titles and ("Exported", "Personal") in titles
    with pytest.raises(CalendarError):
        run(cal.import_ics(made.url, "not a calendar"))

    run(cal.delete_calendar(made.url))
    assert "Family" not in {c.name for c in run(cal.calendars())}


def test_deleted_appointments_can_be_restored(client, server, monkeypatch):
    from app import calendar_routes
    from app.config import settings

    monkeypatch.setattr(settings, "caldav_url", server)
    monkeypatch.setattr(settings, "caldav_user", USER)
    monkeypatch.setattr(settings, "caldav_password", PASSWORD)
    calendar_routes._clients.clear()
    home = client.get("/api/calendar").json()["calendars"][0]["url"]
    r = client.post("/api/calendar/events", json={"calendar_url": home, "title": "Oops", "start": "2026-12-05", "end": "2026-12-06", "all_day": True})
    assert r.status_code == 204, r.text
    (e,) = client.get("/api/calendar/events?start=2026-12-05&end=2026-12-05").json()
    r = client.post("/api/calendar/events/delete", json={"href": e["href"], "etag": e["etag"], "title": e["title"], "start": e["start"]})
    assert r.status_code == 204
    assert client.get("/api/calendar/events?start=2026-12-05&end=2026-12-05").json() == []
    (t,) = client.get("/api/calendar/trash").json()
    assert t["title"] == "Oops" and t["scope"] == "all"
    assert client.post(f"/api/calendar/trash/{t['id']}/restore").status_code == 204
    assert [x["title"] for x in client.get("/api/calendar/events?start=2026-12-05&end=2026-12-05").json()] == ["Oops"]
    assert client.get("/api/calendar/trash").json() == []


def test_plans(client):
    body = {"name": "Holiday", "items": [
        {"type": "task", "title": "Pack", "offset_days": -2},
        {"type": "event", "title": "Flight", "time": "10:00", "minutes": 180, "extra": {"icon": "✈️", "evil": 1}},
    ]}
    t = client.post("/api/templates", json=body).json()
    assert t["name"] == "Holiday" and t["items"][1]["extra"] == {"icon": "✈️"}
    assert client.post("/api/templates", json={"name": "x", "items": [{"title": "a", "time": "25:00"}]}).status_code == 422
    body["name"] = "Holiday abroad"
    assert client.put(f"/api/templates/{t['id']}", json=body).json()["name"] == "Holiday abroad"
    assert [x["name"] for x in client.get("/api/templates").json()] == ["Holiday abroad"]
    assert client.delete(f"/api/templates/{t['id']}").status_code == 204
    assert client.get("/api/templates").json() == []


def test_three_times_a_week_spreads_over_the_week(client):
    from datetime import date

    from app.recurrence import per_week

    mon = date(2026, 12, 21)
    assert per_week(mon, 3, 0, mon) == (date(2026, 12, 24), 1)  # Thursday
    assert per_week(date(2026, 12, 24), 3, 1, date(2026, 12, 24)) == (date(2026, 12, 27), 2)  # Sunday
    assert per_week(date(2026, 12, 27), 3, 2, date(2026, 12, 27)) == (date(2026, 12, 28), 0)  # goal met: Monday
    assert per_week(date(2026, 12, 14), 3, 2, mon) == (date(2026, 12, 24), 1)  # last week's count doesn't carry over
    assert per_week(mon, 7, 0, date(2026, 12, 27)) == (date(2026, 12, 28), 0)  # Sunday: next week

    t = client.post("/api/tasks", json={"title": "Exercise", "due_date": "2026-12-21", "recurrence": "perweek", "recur_every": 3}).json()
    client.patch(f"/api/tasks/{t['id']}", json={"done": True}, headers={"X-Local-Date": "2026-12-21"})
    nxt = [x for x in client.get("/api/tasks").json() if x["title"] == "Exercise" and not x["done"]]
    assert [(x["due_date"], x["week_count"], x["recurrence"]) for x in nxt] == [("2026-12-24", 1, "perweek")]


def test_assistant_can_add_a_full_appointment(server, monkeypatch):
    from app import mcp

    cal, _ = _cal(server)
    monkeypatch.setattr(mcp, "_calendar", lambda user: cal)
    out = run(mcp.create_calendar_event(None, None, {
        "title": "Yoga", "start": "2027-01-04T18:00", "end": "2027-01-04T19:30", "timezone": "Europe/Copenhagen",
        "rrule": "FREQ=WEEKLY;COUNT=4", "reminders": [30], "tags": ["Health"], "travel_before": 15,
    }))
    assert out["created"]
    evs = run(mcp.list_calendar_events(None, None, {"start": "2027-01-01", "end": "2027-01-31"}))
    assert len(evs) == 4 and evs[0]["categories"] == ["Health"] and evs[0]["travel_before"] == 15
    assert evs[0]["alarms"][0]["minutes"] == 30 and evs[0]["rrule"].startswith("FREQ=WEEKLY")
    with pytest.raises(mcp.ToolError):
        run(mcp.create_calendar_event(None, None, {"title": "x", "start": "2027-01-04T18:00", "end": "2027-01-04T19:00", "rrule": "FREQ=SOMETIMES"}))


ZONE = ";TZID=Europe/Copenhagen:"


def _series(uid, rule, extra="", start=ZONE + "20261201T090000", end=ZONE + "20261201T100000", own=""):
    return "\n".join(filter(None, [
        "BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//test//EN", "BEGIN:VEVENT", f"UID:{uid}",
        "DTSTAMP:20261101T000000Z", f"DTSTART{start}", f"DTEND{end}", f"RRULE:{rule}", "SUMMARY:Yoga",
        extra, "END:VEVENT", own, "END:VCALENDAR", "",
    ]))


def _own(uid, planned, start, end, title):
    """One repeat that was changed on its own."""
    return "\n".join([
        "BEGIN:VEVENT", f"UID:{uid}", "DTSTAMP:20261101T000000Z", f"RECURRENCE-ID{ZONE}{planned}",
        f"DTSTART{ZONE}{start}", f"DTEND{ZONE}{end}", f"SUMMARY:{title}", "LOCATION:Gym", "END:VEVENT",
    ])


def _change(cal, e, start, end, title="Yoga", **more):
    """What the phone app sends."""
    following = more.pop("following", False)
    run(cal.update(e["href"], e["etag"], EventInput(
        title=title, start=start, end=end, all_day=e["all_day"], location=more.pop("location", ""),
        timezone="Europe/Copenhagen", attendees=[], **more,
    ), e["occurrence"], following=following))


@pytest.mark.parametrize("rule, days, start, expect", [
    ("FREQ=WEEKLY;BYDAY=TU", 1, 1, ["12-02", "12-09", "12-16", "12-23", "12-30"]),
    ("FREQ=WEEKLY;BYDAY=TU,TH", 1, 2, ["12-02", "12-04", "12-09", "12-11", "12-16"]),
    ("FREQ=WEEKLY;BYDAY=TU", -2, 1, ["11-29", "12-06", "12-13", "12-20", "12-27"]),
    ("FREQ=WEEKLY;INTERVAL=2;BYDAY=TU,SU", 1, 1, ["12-02", "12-07", "12-16", "12-21", "12-30"]),
    # The first Tuesday (1 December, 5 January): one day later is the first Wednesday (2 December, 6 January).
    ("FREQ=MONTHLY;BYDAY=1TU", 1, 1, ["12-02", "01-06", "02-03", "03-03"]),
    ("FREQ=MONTHLY;BYDAY=TU;BYSETPOS=1", 1, 1, ["12-02", "01-06", "02-03", "03-03"]),
    ("FREQ=MONTHLY;BYMONTHDAY=1", 4, 1, ["12-05", "01-05", "02-05", "03-05"]),
    ("FREQ=WEEKLY", 1, 1, ["12-02", "12-09", "12-16"]),
])
def test_all_moves_every_repeat_to_the_new_day(server, rule, days, start, expect):
    put_ics(server, "s", _series("s", rule))
    cal, _ = _cal(server)
    e = run(cal.events(date(2026, 11, 20), date(2027, 3, 31)))[start]
    day = date.fromisoformat(e["start"][:10]) + timedelta(days=days)
    _change(cal, e, f"{day}T09:00:00+01:00", f"{day}T10:00:00+01:00")
    events = run(cal.events(date(2026, 11, 20), date(2027, 3, 31)))
    assert [x["start"][5:10] for x in events][:len(expect)] == expect
    assert {x["start"][11:16] for x in events} <= {"09:00"}


def test_a_pattern_that_cannot_move_says_so(server):
    put_ics(server, "s", _series("s", "FREQ=MONTHLY;BYDAY=MO,TU,WE,TH,FR;BYSETPOS=1"))
    cal, _ = _cal(server)
    e = run(cal.events(date(2026, 12, 1), date(2026, 12, 31)))[0]
    with pytest.raises(CalendarError, match="can't move this repeat pattern"):
        _change(cal, e, "2026-12-02T09:00:00+01:00", "2026-12-02T10:00:00+01:00")
    # Changing something else is fine.
    _change(cal, e, e["start"], e["end"], title="Pilates")
    assert {x["title"] for x in run(cal.events(date(2026, 12, 1), date(2027, 2, 28)))} == {"Pilates"}


@pytest.mark.parametrize("following", [False, True])
def test_repeats_changed_on_their_own_follow_a_change_to_all(server, following):
    # 15 December has its own title, place and time; 22 December was deleted.
    put_ics(server, "s", _series(
        "s", "FREQ=WEEKLY;BYDAY=TU;UNTIL=20270105T080000Z", f"EXDATE{ZONE}20261222T090000",
        own=_own("s", "20261215T090000", "20261216T120000", "20261216T130000", "Yoga outside"),
    ))
    cal, _ = _cal(server)
    e = run(cal.events(date(2026, 12, 1), date(2027, 1, 31)))[1]
    assert e["start"].startswith("2026-12-08")
    _change(cal, e, "2026-12-09T10:00:00+01:00", "2026-12-09T11:30:00+01:00", following=following)
    events = run(cal.events(date(2026, 12, 1), date(2027, 1, 31)))
    first = ("12-01T09:00", "12-01T10:00", "Yoga", "") if following else ("12-02T10:00", "12-02T11:30", "Yoga", "")
    assert [(x["start"][5:16], x["end"][5:16], x["title"], x["location"]) for x in events] == [
        first,
        ("12-09T10:00", "12-09T11:30", "Yoga", ""),
        ("12-17T13:00", "12-17T14:30", "Yoga outside", "Gym"),
        # Still no 22/23 December, and the last one is not lost.
        ("12-30T10:00", "12-30T11:30", "Yoga", ""),
        ("01-06T10:00", "01-06T11:30", "Yoga", ""),
    ]

    # A new title reaches the changed one too, which keeps its own place.
    e = events[1]
    _change(cal, e, e["start"], e["end"], title="Pilates", following=following)
    events = run(cal.events(date(2026, 12, 9), date(2027, 1, 31)))
    assert [(x["title"], x["location"]) for x in events] == [("Pilates", ""), ("Pilates", "Gym"), ("Pilates", ""), ("Pilates", "")]


def test_all_from_a_changed_repeat_makes_every_one_like_it(server):
    put_ics(server, "s", _series(
        "s", "FREQ=WEEKLY;BYDAY=TU", own=_own("s", "20261208T090000", "20261208T090000", "20261208T100000", "Changed once"),
    ))
    cal, _ = _cal(server)
    e = run(cal.events(date(2026, 12, 1), date(2026, 12, 31)))[1]
    _change(cal, e, e["start"], e["end"], title="Changed for all", location="Gym")
    events = run(cal.events(date(2026, 12, 1), date(2026, 12, 31)))
    assert [(x["title"], x["location"]) for x in events] == [("Changed for all", "Gym")] * 5


def test_all_day_series_moves_and_can_get_a_time(server):
    put_ics(server, "s", _series(
        "s", "FREQ=WEEKLY;BYDAY=TU;UNTIL=20261231", "EXDATE;VALUE=DATE:20261215",
        start=";VALUE=DATE:20261201", end=";VALUE=DATE:20261202",
    ))
    cal, _ = _cal(server)
    e = run(cal.events(date(2026, 12, 1), date(2026, 12, 31)))[1]
    _change(cal, e, "2026-12-07", "2026-12-08")
    events = run(cal.events(date(2026, 11, 20), date(2026, 12, 31)))
    assert [x["start"] for x in events] == ["2026-11-30", "2026-12-07", "2026-12-21", "2026-12-28"]
    _change(cal, {**events[1], "all_day": False}, "2026-12-07T18:00:00+01:00", "2026-12-07T19:00:00+01:00")
    events = run(cal.events(date(2026, 11, 20), date(2026, 12, 31)))
    assert [x["start"][5:16] for x in events] == ["11-30T18:00", "12-07T18:00", "12-21T18:00", "12-28T18:00"]


def test_no_longer_repeating_drops_the_changed_repeats(server):
    put_ics(server, "s", _series(
        "s", "FREQ=WEEKLY;BYDAY=TU", own=_own("s", "20261208T090000", "20261208T090000", "20261208T100000", "Changed once"),
    ))
    cal, _ = _cal(server)
    e = run(cal.events(date(2026, 12, 1), date(2026, 12, 31)))[0]
    _change(cal, e, e["start"], e["end"], rrule="")
    assert [x["start"][:10] for x in run(cal.events(date(2026, 12, 1), date(2026, 12, 31)))] == ["2026-12-01"]
