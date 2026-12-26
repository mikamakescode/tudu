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


@pytest.fixture
def family(client, server, monkeypatch):  # noqa: F811
    """M's calendar is connected; Sam and Kim have an account without one. Notifications are collected."""
    from app import calendar_routes

    told = []
    monkeypatch.setattr(calendar_routes.push, "send_to", lambda session, uid, note: told.append((uid, note["title"], note["body"])))
    calendar_routes._clients.clear()
    client.put("/api/calendar/settings", json={"url": server, "username": USER, "password": PASSWORD})
    people = {}
    for name in ("sam", "kim"):
        uid = client.post("/api/users", json={"username": name, "password": f"{name}s-pass"}).json()["id"]
        people[name] = (uid, _login(client, name, f"{name}s-pass"))
    home = client.get("/api/calendar").json()["calendars"][0]["url"]
    return people, home, told


def _events(client, headers=None, start="2026-12-01", end="2026-12-31"):
    r = client.get("/api/calendar/events", headers=headers, params={"start": start, "end": end})
    return r.json() if r.status_code == 200 else r.status_code


def _add(client, home, title, start="2026-12-15T10:00", end="2026-12-15T11:00", **extra):
    r = client.post("/api/calendar/events", json={
        "title": title, "start": start, "end": end, "timezone": "Europe/Copenhagen", "calendar_url": home, **extra,
    })
    assert r.status_code == 204, r.text


def _shared():
    """(title, account, answer) of every invitation there is."""
    from sqlmodel import Session, select

    from app import db
    from app.models import EventShare

    with Session(db.engine) as session:
        return sorted((s.title, s.with_user_id, s.answer) for s in session.exec(select(EventShare)))


def _change(client, e, **changes):
    body = {**{k: e[k] for k in ("href", "etag", "title", "start", "end", "occurrence")}, "timezone": "Europe/Copenhagen", **changes}
    r = client.post("/api/calendar/events/update", json=body)
    assert r.status_code == 204, r.text


def test_share_calendar_with_several_people(client, family):
    people, home, told = family
    (sam, sam_in), (kim, kim_in) = people["sam"], people["kim"]
    r = client.put("/api/calendar/shares", json={"calendar_url": home, "user_ids": [sam, kim]})
    assert [s["with_username"] for s in r.json()] == ["sam", "kim"]
    assert sorted(told) == sorted([(sam, "Personal", "admin shared a calendar with you."), (kim, "Personal", "admin shared a calendar with you.")])
    _add(client, home, "Lunch")
    assert [e["title"] for e in _events(client, sam_in)] == [e["title"] for e in _events(client, kim_in)] == ["Lunch"]
    # Kim is taken off, Sam isn't told again.
    assert [s["with_username"] for s in client.put("/api/calendar/shares", json={"calendar_url": home, "user_ids": [sam]}).json()] == ["sam"]
    assert len(told) == 2 and _events(client, kim_in) == 404
    assert client.put("/api/calendar/shares", json={"calendar_url": home, "user_ids": [999]}).status_code == 404
    assert client.put("/api/calendar/shares", json={"calendar_url": "http://evil.example/x/", "user_ids": [kim]}).status_code == 404


def test_invite_someone_here_and_answer(client, family):
    people, home, told = family
    (sam, sam_in), (kim, kim_in) = people["sam"], people["kim"]
    _add(client, home, "Secret")
    _add(client, home, "Zoo", private=True, project_id=4, share_with=[sam])
    assert told == [(sam, "Zoo", "admin invited you to this.")]

    # Sam sees that one only, all of it, and can't change it. Kim sees nothing.
    status = client.get("/api/calendar", headers=sam_in).json()
    assert status["configured"] and not status["own"]
    assert [(c["name"], c["source"], c["writable"]) for c in status["calendars"]] == [("Invitations", "events", False)]
    [zoo] = _events(client, sam_in)
    assert (zoo["title"], zoo["owner"], zoo["writable"], zoo["my_answer"], zoo["project_id"]) == ("Zoo", "admin", False, "waiting", None)
    assert client.post("/api/calendar/events/delete", headers=sam_in, json={"href": zoo["href"]}).status_code == 404
    assert _events(client, kim_in) == 404

    waiting = lambda who, day="2026-12-01": [e["title"] for e in client.get("/api/calendar/invitations", headers=who, params={"today": day}).json()]  # noqa: E731
    assert waiting(sam_in) == ["Zoo"] and waiting(kim_in) == [] and waiting(sam_in, "2026-12-16") == []

    # Only Sam can answer for Sam.
    where = f"/api/calendar/event-shares/{zoo['share_id']}"
    assert client.put(f"{where}/answer", headers=kim_in, json={"answer": "yes"}).status_code == 404
    assert client.put(f"{where}/answer", json={"answer": "yes"}).status_code == 404
    assert client.put(f"{where}/answer", headers=sam_in, json={"answer": "yes"}).status_code == 204
    assert told[-1][1:] == ("Zoo", "sam is going.")
    assert waiting(sam_in) == []
    mine = {e["title"]: e for e in _events(client)}
    assert mine["Zoo"]["shared_with"] == [{"id": sam, "username": "sam", "answer": "yes"}]
    assert "shared_with" not in mine["Secret"]

    # Inviting Kim too keeps Sam's answer. Someone else can't invite people to it.
    r = client.put("/api/calendar/event-shares", json={"href": zoo["href"], "user_ids": [sam, kim]})
    assert [(p["username"], p["answer"]) for p in r.json()] == [("sam", "yes"), ("kim", "waiting")]
    assert client.put("/api/calendar/event-shares", headers=sam_in, json={"href": zoo["href"], "user_ids": [kim]}).status_code == 404

    # Also in a calendar shared with Sam: still there once, and still to answer.
    client.put("/api/calendar/shares", json={"calendar_url": home, "user_ids": [sam]})
    assert sorted((e["title"], e.get("my_answer")) for e in _events(client, sam_in)) == [("Secret", None), ("Zoo", "yes")]
    client.put("/api/calendar/shares", json={"calendar_url": home, "user_ids": []})

    # Kim takes it off their calendar: that is a no.
    share = _events(client, kim_in)[0]["share_id"]
    assert client.delete(f"/api/calendar/event-shares/{share}", headers=kim_in).status_code == 204
    assert _events(client, kim_in) == 404
    assert _shared() == [("Zoo", sam, "yes"), ("Zoo", kim, "no")]

    # In the bin nobody sees it; put back, it is shared again; gone for good, so is the sharing.
    def bin_it():
        e = next(e for e in _events(client) if e["title"] == "Zoo")
        assert client.post("/api/calendar/events/delete", json={"href": e["href"], "etag": e["etag"], "title": "Zoo"}).status_code == 204
        return client.get("/api/calendar/trash").json()[0]["id"]

    row = bin_it()
    assert _events(client, sam_in) == 404 and len(_shared()) == 2
    assert client.post(f"/api/calendar/trash/{row}/restore").status_code == 204
    assert [e["title"] for e in _events(client, sam_in)] == ["Zoo"]
    client.delete(f"/api/calendar/trash/{bin_it()}")
    assert _shared() == []

    # An account that is removed takes its invitations with it.
    _add(client, home, "Cinema", share_with=[kim])
    assert client.delete(f"/api/users/{kim}").status_code == 204
    assert _shared() == []


def test_invitation_follows_a_changed_appointment(client, family):
    people, home, _ = family
    sam, sam_in = people["sam"]
    _add(client, home, "Swimming", rrule="FREQ=WEEKLY;COUNT=3", share_with=[sam], start="2026-12-07T16:00", end="2026-12-07T17:00")
    seen = _events(client, sam_in)
    assert [e["start"][:10] for e in seen] == ["2026-12-07", "2026-12-14", "2026-12-21"]
    client.put(f"/api/calendar/event-shares/{seen[0]['share_id']}/answer", headers=sam_in, json={"answer": "maybe"})

    # "This and the following" makes a new series: Sam stays invited to both.
    second = _events(client)[1]
    _change(client, second, title="Diving", following=True)
    assert [(e["title"], e["my_answer"]) for e in _events(client, sam_in)] == [("Swimming", "maybe"), ("Diving", "maybe"), ("Diving", "maybe")]

    # Moved to another calendar.
    other = client.post("/api/calendar/calendars", json={"name": "Sport"}).json()["url"]
    first = next(e for e in _events(client) if e["title"] == "Swimming")
    _change(client, first, title="Swim meet", calendar_url=other)
    assert [e["title"] for e in _events(client, sam_in)] == ["Swim meet", "Diving", "Diving"]
    assert [x[0] for x in _shared()] == ["Diving", "Swim meet"]
    # One repeat with a name of its own doesn't rename what is shared.
    _change(client, _events(client)[1], title="Diving test", only_this=True)
    assert [x[0] for x in _shared()] == ["Diving", "Swim meet"]
