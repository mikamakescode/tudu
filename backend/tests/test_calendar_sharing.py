"""Invitations, subscribed calendar addresses and calendars shared between TUDU users."""

import asyncio
from datetime import date

import httpx
import icalendar
import pytest

from app import calendar as calmod
from app.calendar import CalDAVClient, CalendarError, EventInput
from tests.test_calendar import PASSWORD, USER, put_ics, server  # noqa: F401  (fixture)


def run(coro):
    return asyncio.run(coro)


def _login(client, username, password):
    r = client.post("/api/login", json={"username": username, "password": password})
    assert r.status_code == 200, r.text
    return {"Authorization": f"Bearer {r.json()['token']}"}


def _raw(server, href):
    return icalendar.Calendar.from_ical(httpx.get(href, auth=(USER, PASSWORD)).text)


def test_invite_people(server):  # noqa: F811
    cal = CalDAVClient(server, USER, PASSWORD)
    home = run(cal.calendars())[0].url
    cal.addresses, cal.display_name = ["mika@example.com"], "Mika"
    run(cal.create(home, EventInput(
        title="Dinner", start="2026-12-20T18:00:00+01:00", end="2026-12-20T21:00:00+01:00",
        attendees=["Sam@Example.com", "sam@example.com", "mika@example.com", "kim@example.org"],
    )))
    ev = run(cal.events(date(2026, 12, 20), date(2026, 12, 20)))[0]
    assert ev["organizer"] == "mika@example.com"
    assert [(a["email"], a["answer"]) for a in ev["attendees"]] == [("sam@example.com", "waiting"), ("kim@example.org", "waiting")]
    vevent = _raw(server, ev["href"]).walk("VEVENT")[0]
    assert vevent["ORGANIZER"].params["CN"] == "Mika"
    assert all(a.params["RSVP"] == "TRUE" and a.params["PARTSTAT"] == "NEEDS-ACTION" for a in vevent["ATTENDEE"])

    # Sam says yes in their own calendar app; changing the time keeps Sam's answer.
    raw = _raw(server, ev["href"])
    raw.walk("VEVENT")[0]["ATTENDEE"][0].params["PARTSTAT"] = "ACCEPTED"
    body = raw.to_ical()
    httpx.put(ev["href"], content=body, auth=(USER, PASSWORD), headers={"Content-Type": "text/calendar"})
    cal._forget_events()
    ev = run(cal.events(date(2026, 12, 20), date(2026, 12, 20)))[0]
    assert ev["attendees"][0]["answer"] == "yes"
    run(cal.update(ev["href"], ev["etag"], EventInput(
        title="Dinner", start="2026-12-20T19:00:00+01:00", end="2026-12-20T22:00:00+01:00",
        attendees=["sam@example.com"],
    )))
    ev = run(cal.events(date(2026, 12, 20), date(2026, 12, 20)))[0]
    assert [(a["email"], a["answer"]) for a in ev["attendees"]] == [("sam@example.com", "yes")]

    # Left out: the guest list stays. Empty: nobody is invited any more.
    run(cal.update(ev["href"], ev["etag"], EventInput(title="Dinner!", start=ev["start"], end=ev["end"])))
    ev = run(cal.events(date(2026, 12, 20), date(2026, 12, 20)))[0]
    assert len(ev["attendees"]) == 1
    run(cal.update(ev["href"], ev["etag"], EventInput(title="Dinner!", start=ev["start"], end=ev["end"], attendees=[])))
    ev = run(cal.events(date(2026, 12, 20), date(2026, 12, 20)))[0]
    assert ev["attendees"] == [] and ev["organizer"] == ""

    with pytest.raises(CalendarError, match="not an email"):
        run(cal.create(home, EventInput(title="x", start="2026-12-21", end="2026-12-22", all_day=True, attendees=["sam"])))


def test_invitation_from_someone_else_keeps_their_guest_list(server):  # noqa: F811
    put_ics(server, "party", """BEGIN:VCALENDAR
VERSION:2.0
PRODID:-//test//EN
BEGIN:VEVENT
UID:party-1
DTSTAMP:20261101T000000Z
DTSTART:20261224T180000Z
DTEND:20261224T220000Z
SUMMARY:Party
ORGANIZER;CN=Kim:mailto:kim@example.org
ATTENDEE;PARTSTAT=ACCEPTED:mailto:mika@example.com
ATTENDEE;PARTSTAT=NEEDS-ACTION:mailto:sam@example.com
END:VEVENT
END:VCALENDAR
""")
    cal = CalDAVClient(server, USER, PASSWORD)
    run(cal.calendars())
    cal.addresses = ["mika@example.com"]
    ev = run(cal.events(date(2026, 12, 24), date(2026, 12, 24)))[0]
    assert ev["organizer"] == "kim@example.org"
    assert [a["answer"] for a in ev["attendees"]] == ["yes", "waiting"]
    with pytest.raises(CalendarError, match="Only the person"):
        run(cal.update(ev["href"], ev["etag"], EventInput(title="Party", start=ev["start"], end=ev["end"], attendees=["x@example.com"])))
    # Sending the same guests back (what the editor does) is fine.
    run(cal.update(ev["href"], ev["etag"], EventInput(title="Party (bring food)", start=ev["start"], end=ev["end"], attendees=["sam@example.com"])))


def test_no_email_no_invitations(server):  # noqa: F811
    cal = CalDAVClient(server, USER, PASSWORD)
    home = run(cal.calendars())[0].url
    assert cal.addresses == []
    with pytest.raises(CalendarError, match="email address"):
        run(cal.create(home, EventInput(title="x", start="2026-12-21", end="2026-12-22", all_day=True, attendees=["sam@example.com"])))


HOLIDAYS = """BEGIN:VCALENDAR
VERSION:2.0
PRODID:-//test//EN
X-WR-CALNAME:Holidays
BEGIN:VEVENT
UID:xmas
DTSTAMP:20261101T000000Z
DTSTART;VALUE=DATE:20261224
DTEND;VALUE=DATE:20261225
SUMMARY:Christmas Eve
END:VEVENT
BEGIN:VEVENT
UID:xmas2
DTSTAMP:20261101T000000Z
DTSTART;VALUE=DATE:20261224
DTEND;VALUE=DATE:20261225
SUMMARY:Also Christmas Eve
END:VEVENT
END:VCALENDAR
"""


@pytest.fixture
def fake_web(monkeypatch):
    calls = []

    def answer(request: httpx.Request):
        calls.append(str(request.url))
        if request.url.host == "cal.example.com":
            return httpx.Response(200, text=HOLIDAYS)
        return httpx.Response(404)

    monkeypatch.setattr(calmod, "feed_transport", httpx.MockTransport(answer))
    calmod._feeds.clear()
    yield calls
    calmod._feeds.clear()


def test_subscribe_to_calendar_address(client, fake_web):
    # No Nextcloud login needed to subscribe.
    assert client.get("/api/calendar").json()["configured"] is False
    r = client.post("/api/calendar/feeds", json={"url": "webcal://nope.example.com/x.ics"})
    assert r.status_code == 422 and "404" in r.json()["detail"]
    feed = client.post("/api/calendar/feeds", json={"url": "webcal://cal.example.com/h.ics"}).json()
    assert feed["name"] == "Holidays"
    assert fake_web[-1] == "https://cal.example.com/h.ics"

    status = client.get("/api/calendar").json()
    assert status["configured"] and not status["own"]
    assert [(c["name"], c["source"], c["writable"]) for c in status["calendars"]] == [("Holidays", "subscribed", False)]
    events = client.get("/api/calendar/events", params={"start": "2026-12-20", "end": "2026-12-27"}).json()
    assert sorted(e["title"] for e in events) == ["Also Christmas Eve", "Christmas Eve"]
    assert len({e["id"] for e in events}) == 2 and not any(e["writable"] for e in events)
    # Read only: there is nothing to edit it with.
    r = client.post("/api/calendar/events/update", json={**events[0], "title": "x"})
    assert r.status_code == 404

    assert client.delete(f"/api/calendar/feeds/{feed['id']}").status_code == 204
    assert client.get("/api/calendar/feeds").json() == []


def test_nextcloud_subscriptions_are_read(fake_web):
    """A subscription made in Nextcloud shows up, read from its address."""
    principal = """<?xml version="1.0"?><d:multistatus xmlns:d="DAV:"><d:response><d:href>/dav/</d:href>
<d:propstat><d:prop><d:current-user-principal><d:href>/dav/principals/mika/</d:href></d:current-user-principal></d:prop></d:propstat>
</d:response></d:multistatus>"""
    home = """<?xml version="1.0"?><d:multistatus xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav"><d:response><d:href>/dav/principals/mika/</d:href>
<d:propstat><d:prop><c:calendar-home-set><d:href>/dav/calendars/mika/</d:href></c:calendar-home-set>
<c:calendar-user-address-set><d:href>mailto:mika@example.com</d:href><d:href>/dav/principals/mika/</d:href></c:calendar-user-address-set>
<d:displayname>Mika</d:displayname></d:prop></d:propstat></d:response></d:multistatus>"""
    cals = """<?xml version="1.0"?><d:multistatus xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav" xmlns:cs="http://calendarserver.org/ns/" xmlns:a="http://apple.com/ns/ical/">
<d:response><d:href>/dav/calendars/mika/</d:href><d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat></d:response>
<d:response><d:href>/dav/calendars/mika/holidays/</d:href><d:propstat><d:prop>
<d:resourcetype><d:collection/><cs:subscribed/></d:resourcetype><cs:source><d:href>webcal://cal.example.com/h.ics</d:href></cs:source>
<d:displayname>Holidays</d:displayname><a:calendar-color>#ff0000</a:calendar-color></d:prop></d:propstat></d:response>
</d:multistatus>"""

    def answer(request: httpx.Request):
        path = request.url.path
        if path == "/dav/principals/mika/":
            return httpx.Response(207, text=home)
        if path == "/dav/calendars/mika/":
            return httpx.Response(207, text=cals)
        if request.method == "PROPFIND":
            return httpx.Response(207, text=principal)
        return httpx.Response(404)

    cal = CalDAVClient("https://cloud.example.com/dav/", "mika", "pw", transport=httpx.MockTransport(answer))
    got = run(cal.calendars())
    assert [(c.name, c.source, c.writable, c.feed_url) for c in got] == [("Holidays", "subscribed", False, "https://cal.example.com/h.ics")]
    assert cal.email == "mika@example.com" and cal.display_name == "Mika"
    events = run(cal.events(date(2026, 12, 24), date(2026, 12, 24)))
    assert {e["title"] for e in events} == {"Christmas Eve", "Also Christmas Eve"}


def test_share_calendar_with_another_user(client, server, monkeypatch):  # noqa: F811
    from app import calendar_routes

    calendar_routes._clients.clear()
    assert client.put("/api/calendar/settings", json={"url": server, "username": USER, "password": PASSWORD}).status_code == 200
    mine = client.get("/api/calendar").json()["calendars"]
    assert [c["name"] for c in mine] == ["Personal"]
    put_ics(server, "lunch", """BEGIN:VCALENDAR
VERSION:2.0
PRODID:-//test//EN
BEGIN:VEVENT
UID:lunch-1
DTSTAMP:20261101T000000Z
DTSTART:20261215T110000Z
DTEND:20261215T120000Z
SUMMARY:Lunch
END:VEVENT
END:VCALENDAR
""")
    sam_id = client.post("/api/users", json={"username": "sam", "password": "sams-pass"}).json()["id"]
    sam = _login(client, "sam", "sams-pass")
    assert client.get("/api/calendar/people").json() == [{"id": sam_id, "username": "sam"}]

    # Only your own calendars can be shared.
    r = client.post("/api/calendar/shares", json={"calendar_url": "http://evil.example/x/", "with_user_id": sam_id})
    assert r.status_code == 404
    share = client.post("/api/calendar/shares", json={"calendar_url": mine[0]["url"], "with_user_id": sam_id}).json()
    assert share["with_username"] == "sam" and share["calendar_name"] == "Personal"

    status = client.get("/api/calendar", headers=sam).json()
    assert status["configured"] and not status["own"]
    assert [(c["name"], c["source"], c["owner"], c["writable"]) for c in status["calendars"]] == [("Personal", "shared", "admin", False)]
    events = client.get("/api/calendar/events", headers=sam, params={"start": "2026-12-15", "end": "2026-12-15"}).json()
    assert [(e["title"], e["owner"], e["writable"]) for e in events] == [("Lunch", "admin", False)]
    # Sam can't change it.
    assert client.post("/api/calendar/events/delete", headers=sam, json={"href": events[0]["href"]}).status_code == 404

    # Sam can remove it from their own list; then the owner's share is gone too.
    assert client.post("/api/calendar/shared/remove", headers=sam, json={"calendar_url": mine[0]["url"]}).status_code == 204
    assert client.get("/api/calendar/shares").json() == []
    assert client.get("/api/calendar", headers=sam).json()["calendars"] == []
