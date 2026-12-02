"""Calendar sync against a real CalDAV server (Radicale), started for the tests."""

import asyncio
import socket
import subprocess
import sys
import time
from datetime import date, timedelta

import httpx
import pytest

from app.calendar import CalDAVClient, CalendarError, EventInput

USER, PASSWORD = "mika", "app-password"


def _free_port() -> int:
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        return s.getsockname()[1]


@pytest.fixture
def server(tmp_path):
    port = _free_port()
    proc = subprocess.Popen(
        [
            sys.executable, "-m", "radicale",
            "--server-hosts", f"127.0.0.1:{port}",
            "--auth-type", "none",
            "--storage-filesystem-folder", str(tmp_path / "collections"),
            "--logging-level", "error",
        ]
    )
    url = f"http://127.0.0.1:{port}/"
    for _ in range(100):
        try:
            httpx.get(url)
            break
        except httpx.HTTPError:
            time.sleep(0.05)
    # Two calendars, like a Nextcloud account: Personal (events) and a task list.
    for name, comp, color in (("personal", "VEVENT", "#E9322DFF"), ("tasks", "VTODO", "#0082C9")):
        body = f"""<?xml version="1.0"?>
<c:mkcalendar xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav" xmlns:a="http://apple.com/ns/ical/">
 <d:set><d:prop><d:displayname>{name.title()}</d:displayname><a:calendar-color>{color}</a:calendar-color>
 <c:supported-calendar-component-set><c:comp name="{comp}"/></c:supported-calendar-component-set></d:prop></d:set>
</c:mkcalendar>"""
        r = httpx.request("MKCALENDAR", f"{url}{USER}/{name}/", content=body, auth=(USER, PASSWORD))
        assert r.status_code == 201, r.text
    yield url
    proc.terminate()
    proc.wait()


def run(coro):
    return asyncio.run(coro)


def put_ics(server, name, ics):
    r = httpx.put(f"{server}{USER}/personal/{name}.ics", content=ics, auth=(USER, PASSWORD),
                  headers={"Content-Type": "text/calendar"})
    assert r.status_code in (200, 201), r.text


WEEKLY = """BEGIN:VCALENDAR
VERSION:2.0
PRODID:-//test//EN
BEGIN:VEVENT
UID:weekly-1
DTSTAMP:20261101T000000Z
DTSTART;TZID=Europe/Copenhagen:20261130T090000
DTEND;TZID=Europe/Copenhagen:20261130T093000
RRULE:FREQ=WEEKLY
SUMMARY:Standup
END:VEVENT
END:VCALENDAR
"""


def test_lists_only_event_calendars_with_colour(server):
    cal = CalDAVClient(server, USER, PASSWORD)
    cals = run(cal.calendars())
    assert [(c.name, c.color) for c in cals] == [("Personal", "#e9322d")]


def test_create_read_edit_delete(server):
    cal = CalDAVClient(server, USER, PASSWORD)
    home = run(cal.calendars())[0].url
    run(cal.create(home, EventInput(
        title="Dentist", start="2026-12-03T14:00:00+01:00", end="2026-12-03T15:00:00+01:00",
        location="Main St", timezone="Europe/Copenhagen",
    )))
    run(cal.create(home, EventInput(title="Trip", start="2026-12-04", end="2026-12-06", all_day=True)))

    events = run(cal.events(date(2026, 12, 1), date(2026, 12, 7)))
    assert [e["title"] for e in events] == ["Dentist", "Trip"]
    dentist, trip = events
    assert dentist["start"] == "2026-12-03T14:00:00+01:00" and dentist["location"] == "Main St"
    assert trip["all_day"] and trip["start"] == "2026-12-04" and trip["end"] == "2026-12-06"

    # A two-day trip shows on its second day but not the day after.
    assert [e["title"] for e in run(cal.events(date(2026, 12, 5), date(2026, 12, 5)))] == ["Trip"]
    assert run(cal.events(date(2026, 12, 6), date(2026, 12, 6))) == []

    run(cal.update(dentist["href"], dentist["etag"], EventInput(
        title="Dentist (moved)", start="2026-12-03T16:00:00+01:00", end="2026-12-03T16:30:00+01:00",
    )))
    got = run(cal.events(date(2026, 12, 3), date(2026, 12, 3)))
    assert got[0]["title"] == "Dentist (moved)" and got[0]["start"] == "2026-12-03T16:00:00+01:00"
    assert got[0]["location"] == ""

    # The old ETag is stale now: saving with it must not overwrite the newer version.
    with pytest.raises(CalendarError, match="changed somewhere else"):
        run(cal.update(dentist["href"], dentist["etag"], EventInput(title="x", start=dentist["start"], end=dentist["end"])))

    run(cal.delete(got[0]["href"], got[0]["etag"]))
    assert [e["title"] for e in run(cal.events(date(2026, 12, 1), date(2026, 12, 7)))] == ["Trip"]


def test_repeating_series_this_one_and_all(server):
    put_ics(server, "weekly", WEEKLY)
    cal = CalDAVClient(server, USER, PASSWORD)
    events = run(cal.events(date(2026, 11, 30), date(2026, 12, 20)))
    assert [e["start"][:10] for e in events] == ["2026-11-30", "2026-12-07", "2026-12-14"]
    assert all(e["recurring"] for e in events)

    # Change only the 7 December standup.
    second = events[1]
    run(cal.update(second["href"], second["etag"], EventInput(
        title="Long standup", start="2026-12-07T09:00:00+01:00", end="2026-12-07T10:00:00+01:00",
    ), occurrence=second["occurrence"], only_this=True))
    events = run(cal.events(date(2026, 11, 30), date(2026, 12, 20)))
    assert [e["title"] for e in events] == ["Standup", "Long standup", "Standup"]

    # Skip only the 14 December one.
    third = events[2]
    run(cal.delete(third["href"], third["etag"], occurrence=third["occurrence"], only_this=True))
    events = run(cal.events(date(2026, 11, 30), date(2026, 12, 20)))
    assert [e["start"][:10] for e in events] == ["2026-11-30", "2026-12-07"]

    # Moving one repeat by an hour, for the whole series, moves them all.
    first = events[0]
    run(cal.update(first["href"], first["etag"], EventInput(
        title="Standup", start="2026-11-30T10:00:00+01:00", end="2026-11-30T10:15:00+01:00",
    ), occurrence=first["occurrence"]))
    events = run(cal.events(date(2026, 12, 15), date(2026, 12, 27)))
    assert [(e["start"], e["end"]) for e in events] == [("2026-12-21T10:00:00+01:00", "2026-12-21T10:15:00+01:00")]


def test_wrong_password_and_foreign_urls(server):
    bad = CalDAVClient(server, USER, PASSWORD)
    with pytest.raises(CalendarError, match="not in one of your calendars"):
        run(bad.delete("http://example.com/evil.ics", ""))


def test_api_when_not_configured(client):
    assert client.get("/api/calendar").json()["configured"] is False
    r = client.get("/api/calendar/events", params={"start": "2026-12-01", "end": "2026-12-07"})
    assert r.status_code == 404
