"""TUDU's own calendars: over CalDAV from the outside, in TUDU's Calendar, and copied from Nextcloud."""

import socket
import threading
import time
from datetime import date, datetime, timedelta, timezone
from xml.etree import ElementTree as ET

import caldav
import httpx
import icalendar
import pytest
import uvicorn
from fastapi.testclient import TestClient
from sqlmodel import Session

from app import calendar_routes, db, invite_mail
from app.config import settings
from app.models import PublicLink
from app.open_routes import open_app
from tests.test_calendar import PASSWORD, USER, WEEKLY, put_ics, server  # noqa: F401  (fixture)

D, C, CS = "{DAV:}", "{urn:ietf:params:xml:ns:caldav}", "{http://calendarserver.org/ns/}"


def ics(uid="a-1", title="Dentist", start="20261215T100000Z", end="20261215T110000Z", extra=""):
    return (
        "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//phone//EN\r\nBEGIN:VEVENT\r\n"
        f"UID:{uid}\r\nDTSTAMP:20261101T000000Z\r\nDTSTART:{start}\r\nDTEND:{end}\r\nSUMMARY:{title}\r\n{extra}"
        "END:VEVENT\r\nEND:VCALENDAR\r\n"
    )


def person(client, name):
    r = client.post("/api/users", json={"username": name, "password": f"{name}s-pass"})
    token = client.post("/api/login", json={"username": name, "password": f"{name}s-pass"}).json()["token"]
    return r.json()["id"], {"Authorization": f"Bearer {token}"}


class Phone:
    """A calendar app with a password of its own."""

    def __init__(self, client, headers=None, name="Phone"):
        made = client.post("/api/calendar/passwords", json={"name": name}, headers=headers).json()
        self.client, self.id, self.auth = client, made["id"], (made["username"], made["password"])
        self.home = f"/dav/calendars/{client.get('/api/me', headers=headers).json()['id']}/"

    def __call__(self, method, path, body=None, **headers):
        url = path if path.startswith("/") else self.home + path
        return self.client.request(method, url, content=body, headers={k.replace("_", "-"): v for k, v in headers.items()}, auth=self.auth)

    def xml(self, method, path, body, **headers):
        r = self(method, path, body, **headers)
        assert r.status_code == 207, (r.status_code, r.text)
        return ET.fromstring(r.content)

    def names(self):
        root = self.xml("PROPFIND", "", '<propfind xmlns="DAV:"><prop><displayname/></prop></propfind>', Depth="1")
        return {r.findtext(f"{D}href"): r.findtext(f".//{D}displayname") for r in list(root)[1:]}

    def sync(self, path, token=""):
        root = self.xml("REPORT", path, f"""<sync-collection xmlns="DAV:"><sync-token>{token}</sync-token>
            <sync-level>1</sync-level><prop><getetag/></prop></sync-collection>""")
        new = [r.findtext(f"{D}href").rsplit("/", 1)[1] for r in root.findall(f"{D}response") if r.find(f"{D}propstat") is not None]
        gone = [r.findtext(f"{D}href").rsplit("/", 1)[1] for r in root.findall(f"{D}response") if r.find(f"{D}status") is not None]
        return sorted(new), sorted(gone), root.findtext(f"{D}sync-token")


def events(client, headers=None, start="2026-12-01", end="2026-12-31"):
    r = client.get("/api/calendar/events", headers=headers, params={"start": start, "end": end})
    assert r.status_code == 200, r.text
    return r.json()


def home(client, headers=None):
    return client.get("/api/calendar", headers=headers).json()["calendars"][0]["url"]


def add(client, title, headers=None, **extra):
    r = client.post("/api/calendar/events", headers=headers, json={
        "title": title, "start": "2026-12-15T10:00", "end": "2026-12-15T11:00", "timezone": "Europe/Copenhagen",
        "calendar_url": home(client, headers), **extra,
    })
    assert r.status_code == 204, r.text


# ---------- TUDU's own Calendar on top of it ----------


def test_everyone_has_a_calendar(client):
    status = client.get("/api/calendar").json()
    assert status["own"] and [(c["name"], c["writable"]) for c in status["calendars"]] == [("Personal", True)]
    add(client, "Lunch", rrule="FREQ=WEEKLY;COUNT=3")
    got = events(client)
    assert [e["start"][:10] for e in got] == ["2026-12-15", "2026-12-22", "2026-12-29"]
    second = got[1]
    # One repeat changes, one is deleted, and the bin brings the whole back.
    body = {k: second[k] for k in ("href", "etag", "occurrence", "title", "start", "end")}
    assert client.post("/api/calendar/events/update", json={**body, "title": "Brunch", "only_this": True}).status_code == 204
    assert [e["title"] for e in events(client)] == ["Lunch", "Brunch", "Lunch"]
    # The version that was open is old now.
    r = client.post("/api/calendar/events/update", json={**body, "title": "x"})
    assert r.status_code == 502 and "changed somewhere else" in r.json()["detail"]
    now = events(client)[0]
    client.post("/api/calendar/events/delete", json={"href": now["href"], "etag": now["etag"], "title": "Lunch"})
    assert events(client) == []
    [binned] = client.get("/api/calendar/trash").json()
    assert client.post(f"/api/calendar/trash/{binned['id']}/restore").status_code == 204
    assert [e["title"] for e in events(client)] == ["Lunch", "Brunch", "Lunch"]


def test_more_calendars_import_and_export(client):
    work = client.post("/api/calendar/calendars", json={"name": "Arbejde & møder", "color": "#112233"}).json()
    names = lambda: [(c["name"], c["color"]) for c in client.get("/api/calendar").json()["calendars"]]  # noqa: E731
    assert names() == [("Personal", "#0082c9"), ("Arbejde & møder", "#112233")]
    client.post("/api/calendar/calendars/update", json={"url": work["url"], "name": "Work", "color": "#445566"})
    assert names()[1] == ("Work", "#445566")
    assert client.post("/api/calendar/import", json={"calendar_url": work["url"], "ics": WEEKLY}).json() == {"added": 1, "skipped": 0}
    assert client.post("/api/calendar/import", json={"calendar_url": work["url"], "ics": WEEKLY}).json() == {"added": 0, "skipped": 1}
    assert "SUMMARY:Standup" in client.get("/api/calendar/export", params={"url": work["url"]}).text
    e = events(client)[0]
    r = client.post("/api/calendar/events/update", json={**{k: e[k] for k in ("href", "etag", "title", "start", "end")}, "calendar_url": home(client)})
    assert r.status_code == 204 and {x["calendar"] for x in events(client)} == {"Personal"}
    assert client.post("/api/calendar/calendars/delete", json={"url": work["url"]}).status_code == 204
    assert len(names()) == 1 and len(events(client)) > 3


def test_sharing_between_people(client):
    sam_id, sam = person(client, "sam")
    add(client, "Doctor", private=True)
    add(client, "Zoo", share_with=[sam_id])
    assert [(e["title"], e["calendar"]) for e in events(client, sam)] == [("Zoo", "Invitations")]
    client.put("/api/calendar/shares", json={"calendar_url": home(client), "user_ids": [sam_id]})
    assert sorted(e["title"] for e in events(client, sam)) == ["Busy", "Zoo"]
    # Sam can't reach into someone else's calendar.
    e = events(client)[0]
    assert client.post("/api/calendar/events/delete", headers=sam, json={"href": e["href"]}).status_code == 502
    assert len(events(client)) == 2
    # An account with calendars, a bin and passwords can be deleted.
    phone = Phone(client, sam)
    phone("PUT", "personal/x.ics", ics())
    phone("DELETE", "personal/x.ics")
    phone("PUT", "personal/x.ics", ics())
    assert client.delete(f"/api/users/{sam_id}").status_code == 204
    assert phone("PROPFIND", "").status_code == 401


def test_changing_a_shared_calendar(client, outbox):
    """Someone allowed to change a calendar does so in TUDU: guests, reminders and secrets stay the owner's."""
    sam_id, sam = person(client, "sam")
    kim_id, kim = person(client, "kim")
    url, trips = home(client), client.post("/api/calendar/calendars", json={"name": "Trips"}).json()["url"]
    share = lambda **k: client.put("/api/calendar/shares", json={"calendar_url": url, "user_ids": [sam_id, kim_id], **k}).json()  # noqa: E731
    assert [s["can_edit"] for s in share()] == [False, False]
    assert [s["can_edit"] for s in share(editor_ids=[sam_id])] == [True, False]
    assert [s["can_edit"] for s in share()] == [True, False]  # an older app, that doesn't know about it
    seen = lambda who: {c["owner"]: c["writable"] for c in client.get("/api/calendar", headers=who).json()["calendars"]}  # noqa: E731
    assert seen(sam) == {"": True, "admin": True} and seen(kim) == {"": True, "admin": False}

    new = {"calendar_url": url, "title": "Football", "start": "2026-12-15T10:00", "end": "2026-12-15T11:00", "timezone": "Europe/Copenhagen"}
    post = lambda path, who, **body: client.post(f"/api/calendar/events{path}", headers=who, json=body).status_code  # noqa: E731
    assert post("", kim, **new) == 502
    assert post("", sam, **new, attendees=["bo@example.com"]) == 403 and post("", sam, **new, share_with=[kim_id]) == 403
    assert post("", sam, **new, alarms=[{"minutes": 5}], private=True, project_id=1) == 204
    [mine], [theirs] = events(client), events(client, sam)
    assert (mine["title"], mine["alarms"], mine["private"], mine["project_id"]) == ("Football", [], False, None)
    assert (theirs["owner"], theirs["writable"], events(client, kim)[0]["writable"]) == ("admin", True, False)

    # The owner's own things survive a change by Sam, and the guests hear of it in the owner's name.
    client.post("/api/calendar/events/delete", json={"href": mine["href"], "title": "Football"})
    far = {"start": "2099-12-15T10:00", "end": "2099-12-15T11:00"}
    add(client, "Dinner", **far, attendees=["bo@example.com"], alarms=[{"minutes": 30}], share_with=[kim_id])
    outbox()
    in_2099 = {"start": "2099-12-01", "end": "2099-12-31"}
    [e] = events(client, sam, **in_2099)
    change = {"href": e["href"], "etag": e["etag"], "timezone": "Europe/Copenhagen", **far, "title": "Late dinner"}
    assert post("/update", kim, **change) == 502
    assert post("/update", sam, **change, attendees=[], alarms=[], private=True) == 204
    assert outbox()[0] == [("bo@example.com", "Changed: Late dinner")]
    [e] = events(client, **in_2099)
    assert (e["title"], [a["email"] for a in e["attendees"]], e["alarms"][0]["minutes"], e["private"]) == ("Late dinner", ["bo@example.com"], 30, False)
    assert [p["username"] for p in e["shared_with"]] == ["kim"]
    # Not to another person's calendar, nor to the owner's other ones.
    change["etag"] = e["etag"]
    assert post("/update", sam, **change, calendar_url=home(client, sam)) == 422
    assert post("/update", sam, **change, calendar_url=trips) == 422
    # Deleting puts it in the owner's bin.
    assert post("/delete", kim, href=e["href"]) == 502
    assert post("/delete", sam, href=e["href"], title=e["title"]) == 204
    assert outbox()[0] == [("bo@example.com", "Cancelled: Late dinner")]
    assert "Late dinner" in {t["title"] for t in client.get("/api/calendar/trash").json()}
    assert client.get("/api/calendar/trash", headers=sam).json() == []

    # A private appointment is only "Busy", and a clever address doesn't lead elsewhere.
    add(client, "Doctor", private=True)
    [busy] = events(client, sam)
    assert (busy["title"], busy["writable"]) == ("Busy", False)
    assert post("/update", sam, **{**change, "href": busy["href"], "etag": ""}) == 403 and post("/delete", sam, href=busy["href"]) == 403
    add(client, "Secret trip", calendar_url=trips)
    secret = next(e["href"] for e in events(client) if e["title"] == "Secret trip")
    slug, name = secret.rsplit("/", 2)[1:]
    for href in (secret, f"{url}../{slug}/{name}", f"{url}..%2F{slug}%2F{name}", f"{url}%2e%2e/{slug}/{name}"):
        assert post("/delete", sam, href=href) in (403, 502), href
    assert {e["title"] for e in events(client)} == {"Doctor", "Secret trip"}
    # The calendar itself stays the owner's.
    assert client.post("/api/calendar/calendars/delete", headers=sam, json={"url": url}).status_code == 502
    # Back to only looking.
    share(editor_ids=[])
    assert seen(sam)["admin"] is False and post("", sam, **new) == 502


def test_an_invitation_in_a_calendar_to_change(client):
    sam_id, sam = person(client, "sam")
    add(client, "Zoo", share_with=[sam_id])
    client.put("/api/calendar/shares", json={"calendar_url": home(client), "user_ids": [sam_id], "editor_ids": [sam_id]})
    [e] = events(client, sam)
    assert (e["writable"], e["my_answer"], e["calendar_url"]) == (True, "waiting", home(client))


# ---------- Phones ----------


def test_only_calendar_passwords_work(client):
    assert client.request("PROPFIND", "/dav/").status_code == 401
    assert client.request("PROPFIND", "/dav/", auth=("admin", "secret")).status_code == 401
    phone = Phone(client)
    assert phone("PROPFIND", "/dav/").status_code == 207
    # Typed without the dashes and in capitals, it is the same password; with another name it isn't.
    name, password = phone.auth
    assert client.request("PROPFIND", "/dav/", auth=("Admin", password.replace("-", "").upper())).status_code == 207
    person(client, "sam")
    assert client.request("PROPFIND", "/dav/", auth=("sam", password)).status_code == 401
    # It opens nothing else, and isn't kept.
    assert client.get("/api/me", headers={"Authorization": f"Bearer {password}"}).status_code == 401
    [listed] = client.get("/api/calendar/passwords").json()
    assert listed["name"] == "Phone" and "password" not in listed and client.get("/api/me/api-keys").json() == []
    assert client.delete(f"/api/calendar/passwords/{phone.id}").status_code == 204
    assert phone("PROPFIND", "/dav/").status_code == 401


def test_finding_the_calendars(client):
    r = client.request("PROPFIND", "/.well-known/caldav", follow_redirects=False)
    assert r.status_code == 301 and r.headers["location"] == "/dav/"
    assert "calendar-access" in client.options("/dav/").headers["dav"]
    phone = Phone(client)
    root = phone.xml("PROPFIND", "/dav/", '<propfind xmlns="DAV:"><prop><current-user-principal/><nope/></prop></propfind>', Depth="0")
    principal = root.findtext(f".//{D}current-user-principal/{D}href")
    assert "404" in root.findall(f".//{D}status")[1].text
    root = phone.xml("PROPFIND", principal, f'<propfind xmlns="DAV:"><prop><c:calendar-home-set xmlns:c="{C[1:-1]}"/></prop></propfind>')
    assert root.findtext(f".//{C}calendar-home-set/{D}href") == phone.home
    assert phone.names() == {phone.home + "personal/": "Personal"}
    _, sam = person(client, "sam")
    assert Phone(client, sam)("PROPFIND", phone.home, Depth="1").status_code == 404


def test_saving_and_changing(client):
    phone = Phone(client)
    phone.names()
    r = phone("PUT", "personal/a.ics", ics(), If_None_Match="*")
    assert r.status_code == 201
    etag = r.headers["etag"]
    assert phone("PUT", "personal/a.ics", ics(), If_None_Match="*").status_code == 412
    assert phone("GET", "personal/a.ics").text == ics()
    assert [e["title"] for e in events(client)] == ["Dentist"]

    # Changed in TUDU: the phone's older version may not overwrite it, but sees that it changed.
    e = events(client)[0]
    client.post("/api/calendar/events/update", json={**{k: e[k] for k in ("href", "etag", "start", "end")}, "title": "Dentist moved"})
    assert phone("PUT", "personal/a.ics", ics(title="Old"), If_Match=etag).status_code == 412
    etag = phone("GET", "personal/a.ics").headers["etag"]
    assert phone("PUT", "personal/a.ics", ics(title="From the phone"), If_Match=etag).status_code == 204
    assert [e["title"] for e in events(client)] == ["From the phone"]

    r = phone("PUT", "personal/b.ics", ics())
    assert r.status_code == 409 and "personal/a.ics" in r.text  # the same appointment twice
    for bad in ("hello", ics().replace("VEVENT", "VTODO"), ics().replace("UID:a-1\r\n", ""), "BEGIN:VCALENDAR\r\nEND:VCALENDAR\r\n"):
        assert phone("PUT", "personal/c.ics", bad).status_code == 403

    # Deleted on the phone: in TUDU's bin.
    assert phone("DELETE", "personal/a.ics", If_Match='"other"').status_code == 412
    assert phone("DELETE", "personal/a.ics").status_code == 204
    assert phone("DELETE", "personal/a.ics").status_code == 404
    [binned] = client.get("/api/calendar/trash").json()
    assert binned["title"] == "From the phone" and binned["start"].startswith("2026-12-15T10:00")
    client.post(f"/api/calendar/trash/{binned['id']}/restore")
    assert phone("GET", "personal/a.ics").status_code == 200


def test_asking_for_what_changed(client):
    phone = Phone(client)
    phone.names()
    for n in "abc":
        phone("PUT", f"personal/{n}.ics", ics(uid=n))
    new, gone, token = phone.sync("personal/")
    assert (new, gone) == (["a.ics", "b.ics", "c.ics"], [])
    assert phone.sync("personal/", token) == ([], [], token)
    phone("PUT", "personal/a.ics", ics(uid="a", title="New"))
    phone("DELETE", "personal/b.ics")
    add(client, "In TUDU")
    new, gone, later = phone.sync("personal/", token)
    assert len(new) == 2 and "a.ics" in new and gone == ["b.ics"] and later != token
    # Back again: not both there and gone.
    phone("PUT", "personal/b.ics", ics(uid="b"))
    assert phone.sync("personal/", later)[:2] == (["b.ics"], [])
    bad = phone("REPORT", "personal/", '<sync-collection xmlns="DAV:"><sync-token>http://x/9</sync-token><prop/></sync-collection>')
    assert bad.status_code == 403 and "valid-sync-token" in bad.text


def query(phone, path, start, end=None, extra="", data=""):
    until = f'end="{end}"' if end else ""
    root = phone.xml("REPORT", path, f"""<c:calendar-query xmlns:d="DAV:" xmlns:c="{C[1:-1]}">
      <d:prop><d:getetag/><c:calendar-data>{data}</c:calendar-data></d:prop>
      <c:filter><c:comp-filter name="VCALENDAR"><c:comp-filter name="VEVENT"><c:time-range start="{start}" {until}/>{extra}
      </c:comp-filter></c:comp-filter></c:filter></c:calendar-query>""", Depth="1")
    return {r.findtext(f"{D}href").rsplit("/", 1)[1]: r.findtext(f".//{C}calendar-data") for r in root}


def test_searching_by_time(client):
    phone = Phone(client)
    phone.names()
    phone("PUT", "personal/one.ics", ics(uid="one"))
    phone("PUT", "personal/weekly.ics", WEEKLY)
    phone("PUT", "personal/ended.ics", ics(uid="ended", start="20200101T100000Z", end="20200101T110000Z", extra="RRULE:FREQ=DAILY;COUNT=3\r\n"))
    phone("PUT", "personal/day.ics", ics(uid="day").replace("DTSTART:20261215T100000Z", "DTSTART;VALUE=DATE:20261224").replace("DTEND:20261215T110000Z", "DTEND;VALUE=DATE:20261225"))
    assert set(query(phone, "personal/", "20261215T103000Z", "20261215T104000Z")) == {"one.ics"}
    assert set(query(phone, "personal/", "20261215T120000Z", "20261215T130000Z")) == set()
    assert set(query(phone, "personal/", "20301201T000000Z", "20301210T000000Z")) == {"weekly.ics"}
    assert set(query(phone, "personal/", "20261224T080000Z", "20261224T090000Z")) == {"day.ics"}
    assert set(query(phone, "personal/", "20261201T000000Z")) == {"one.ics", "weekly.ics", "day.ics"}
    by_uid = '<c:prop-filter name="UID"><c:text-match>one</c:text-match></c:prop-filter>'
    assert set(query(phone, "personal/", "20261201T000000Z", "20270101T000000Z", by_uid)) == {"one.ics"}
    # Repeats written out, for apps that can't work them out.
    span = '<c:expand start="20261207T000000Z" end="20261221T000000Z"/>'
    text = query(phone, "personal/", "20261207T000000Z", "20261221T000000Z", data=span)["weekly.ics"]
    found = [(e["DTSTART"].dt.isoformat(), "RRULE" in e) for e in icalendar.Calendar.from_ical(text).walk("VEVENT")]
    assert found == [("2026-12-07T08:00:00+00:00", False), ("2026-12-14T08:00:00+00:00", False)]


def test_fetching_several(client):
    phone = Phone(client)
    phone.names()
    phone("PUT", "personal/a%40b.ics", ics())
    root = phone.xml("REPORT", "personal/", f"""<c:calendar-multiget xmlns:d="DAV:" xmlns:c="{C[1:-1]}"><d:prop><c:calendar-data/></d:prop>
      <d:href>{phone.home}personal/a@b.ics</d:href><d:href>{phone.home}personal/nope.ics</d:href><d:href>/dav/calendars/99/x/y.ics</d:href>
    </c:calendar-multiget>""")
    assert [r.find(f"{D}status") is None for r in root] == [True, False, False]
    assert root.findtext(f".//{C}calendar-data").splitlines() == ics().splitlines()


def test_making_and_changing_calendars(client):
    phone = Phone(client)
    make = f"""<c:mkcalendar xmlns:d="DAV:" xmlns:c="{C[1:-1]}" xmlns:a="http://apple.com/ns/ical/"><d:set><d:prop>
      <d:displayname>Family</d:displayname><a:calendar-color>#AABBCCFF</a:calendar-color>
      <c:supported-calendar-component-set><c:comp name="VEVENT"/></c:supported-calendar-component-set></d:prop></d:set></c:mkcalendar>"""
    assert phone("MKCALENDAR", "f1/", make).status_code == 201
    assert phone("MKCALENDAR", "f1/", make).status_code == 405
    assert phone("MKCALENDAR", "shared-1/", make).status_code == 403
    assert phone("MKCALENDAR", "tasks/", make.replace("VEVENT", "VTODO")).status_code == 403
    assert [(c["name"], c["color"]) for c in client.get("/api/calendar").json()["calendars"]] == [("Personal", "#0082c9"), ("Family", "#aabbcc")]
    change = '<propertyupdate xmlns="DAV:"><set><prop><displayname>Home</displayname>{}</prop></set></propertyupdate>'
    root = phone.xml("PROPPATCH", "f1/", change.format("<odd>1</odd>"))
    assert [s.text.split()[1] for s in root.iter(f"{D}status")] == ["424", "403"] and phone.names()[phone.home + "f1/"] == "Family"
    phone.xml("PROPPATCH", "f1/", change.format(""))
    assert client.get("/api/calendar").json()["calendars"][1]["name"] == "Home"
    assert phone("DELETE", "f1/").status_code == 204
    evil = '<!DOCTYPE x [<!ENTITY a "b">]><propfind xmlns="DAV:"/>'
    assert phone("PROPFIND", "", evil).status_code == 400


def test_shared_calendars_on_the_phone(client):
    sam_id, sam = person(client, "sam")
    add(client, "Doctor", private=True, location="Clinic", alarms=[{"minutes": 10}])
    add(client, "Lunch", alarms=[{"minutes": 10}])
    add(client, "Zoo", share_with=[sam_id], calendar_url=client.post("/api/calendar/calendars", json={"name": "Trips"}).json()["url"])
    [share] = client.put("/api/calendar/shares", json={"calendar_url": home(client), "user_ids": [sam_id]}).json()
    phone = Phone(client, sam)
    where = f"shared-{share['id']}/"
    assert phone.names() == {
        phone.home + "personal/": "Personal", phone.home + where: "Personal (admin)", phone.home + "invitations/": "Invitations",
    }
    seen = "".join(query(phone, where, "20261201T000000Z", "20270101T000000Z").values())
    assert "SUMMARY:Busy" in seen and "SUMMARY:Lunch" in seen
    assert not any(secret in seen for secret in ("Doctor", "Clinic", "VALARM"))
    [zoo] = query(phone, "invitations/", "20261201T000000Z", "20270101T000000Z").values()
    assert "Zoo" in zoo
    # Read only, and that is what the phone is told.
    names, _, token = phone.sync(where)
    root = phone.xml("PROPFIND", where, '<propfind xmlns="DAV:"><prop><current-user-privilege-set/></prop></propfind>', Depth="0")
    assert root.find(f".//{D}read") is not None and root.find(f".//{D}write") is None
    assert phone("PUT", where + "x.ics", ics()).status_code == 403
    assert phone("DELETE", where + names[0]).status_code == 403
    assert phone("DELETE", where).status_code == 403 and phone("DELETE", "invitations/").status_code == 403
    add(client, "Dinner")
    assert len(phone.sync(where, token)[0]) == 1
    client.put("/api/calendar/shares", json={"calendar_url": home(client), "user_ids": []})
    assert phone("PROPFIND", where).status_code == 404


def test_changing_a_shared_calendar_on_the_phone(client):
    sam_id, sam = person(client, "sam")
    client.put("/api/calendar/mail", json={"email": "m@example.org"})
    add(client, "Doctor", private=True)
    add(client, "Dinner", alarms=[{"minutes": 30}], attendees=["bo@example.com"], rrule="FREQ=DAILY;COUNT=3")
    [share] = client.put("/api/calendar/shares", json={"calendar_url": home(client), "user_ids": [sam_id], "editor_ids": [sam_id]}).json()
    phone, where = Phone(client, sam), f"shared-{share['id']}/"
    root = phone.xml("PROPFIND", where, '<propfind xmlns="DAV:"><prop><current-user-privilege-set/></prop></propfind>', Depth="0")
    assert root.find(f".//{D}write-content") is not None and root.find(f".//{D}write-properties") is None

    alarm = "BEGIN:VALARM\r\nACTION:DISPLAY\r\nDESCRIPTION:x\r\nTRIGGER:-PT5M\r\nEND:VALARM\r\n"
    r = phone("PUT", where + "f.ics", ics(uid="f", title="Football", extra="CLASS:PRIVATE\r\nATTENDEE:mailto:kim@example.com\r\n" + alarm))
    assert r.status_code == 201 and "etag" not in r.headers  # so the phone fetches what was kept
    ours = {e["title"]: e for e in events(client)}
    assert (ours["Football"]["private"], ours["Football"]["alarms"], ours["Football"]["attendees"]) == (False, [], [])
    assert phone("PUT", where + "g.ics", ics(uid="g")).headers["etag"]
    assert phone("PUT", where + "bad.ics", "nonsense").status_code == 403

    texts = {where + k: v for k, v in query(phone, where, "20261201T000000Z", "20270101T000000Z").items()}
    dinner, busy = (next(k for k, v in texts.items() if word in v) for word in ("Dinner", "Busy"))
    assert "VALARM" not in texts[dinner]
    text = texts[dinner].replace("SUMMARY:Dinner", "SUMMARY:Supper")
    # The phone changes one of the days too, with a reminder of its own.
    only = text[text.index("BEGIN:VEVENT"):text.index("END:VEVENT")]
    lines = [x for x in only.splitlines() if not x.startswith(("RRULE", "ATTENDEE", "ORGANIZER", " "))]
    start = next(x for x in lines if x.startswith("DTSTART"))
    lines = [x.replace("20261215", "20261216").replace("Supper", "Late supper") for x in lines]
    one = "\r\n".join([*lines, start.replace("DTSTART", "RECURRENCE-ID").replace("20261215", "20261216")]) + "\r\n" + alarm + "END:VEVENT\r\n"
    assert phone("PUT", dinner, text.replace("END:VCALENDAR", one + "END:VCALENDAR"), If_Match=phone("GET", dinner).headers["etag"]).status_code == 204
    days = [e for e in events(client) if "upper" in e["title"]]
    assert [e["title"] for e in days] == ["Supper", "Late supper", "Supper"]
    assert all([a["minutes"] for a in e["alarms"]] == [30] and [a["email"] for a in e["attendees"]] == ["bo@example.com"] for e in days)

    for path in (busy, where):
        assert phone("DELETE", path).status_code == 403
    assert phone("PUT", busy, ics(uid="z")).status_code == 403
    assert phone("PROPPATCH", where, '<propertyupdate xmlns="DAV:"><set><prop><displayname>Mine</displayname></prop></set></propertyupdate>').status_code == 403
    assert phone("DELETE", dinner).status_code == 204
    assert [t["title"] for t in client.get("/api/calendar/trash").json()] == ["Supper"]
    assert "Doctor" in {e["title"] for e in events(client)}


@pytest.fixture
def live(client):
    """The same TUDU on a real port, for a real CalDAV program."""
    with socket.socket() as s:
        s.bind(("127.0.0.1", 0))
        port = s.getsockname()[1]
    web = uvicorn.Server(uvicorn.Config(client.app, host="127.0.0.1", port=port, log_level="error", lifespan="off"))
    thread = threading.Thread(target=web.run)
    thread.start()
    while not web.started:
        time.sleep(0.02)
    yield f"http://127.0.0.1:{port}"
    web.should_exit = True
    thread.join()


def test_with_a_caldav_library(client, live):
    """python-caldav, which Home Assistant's calendar uses."""
    name, password = Phone(client).auth
    with caldav.DAVClient(url=f"{live}/dav/", username=name, password=password) as dav:
        me = dav.principal()
        [cal] = me.calendars()
        cal.save_event(ics(uid="lib-1", title="Swimming", extra="RRULE:FREQ=WEEKLY;COUNT=4\r\n"))
        assert [e["title"] for e in events(client)] == ["Swimming"] * 3
        found = cal.search(start=datetime(2026, 12, 20, tzinfo=timezone.utc), end=datetime(2027, 1, 20, tzinfo=timezone.utc), event=True, expand=True)
        assert len(found) == 3
        ev = cal.event_by_uid("lib-1")
        ev.icalendar_component["SUMMARY"] = "Diving"
        ev.save()
        assert events(client)[0]["title"] == "Diving"
        token = cal.objects_by_sync_token().sync_token
        add(client, "Lunch")
        assert len(list(cal.objects_by_sync_token(token))) == 1
        ev.delete()
        assert [e["title"] for e in events(client)] == ["Lunch"]
        other = me.make_calendar(name="Club")
        assert {c.get_display_name() for c in me.calendars()} == {"Personal", "Club"}
        other.delete()


# ---------- From Nextcloud ----------


def test_copy_from_another_server(client, server):  # noqa: F811
    calendar_routes._clients.clear()
    sam_id, sam = person(client, "sam")
    r = client.put("/api/calendar/settings", json={"url": server, "username": USER, "password": PASSWORD})
    assert r.json()["here"] is False
    old_home = home(client)
    put_ics(server, "weekly", WEEKLY)
    add(client, "Zoo", share_with=[sam_id])
    add(client, "Gone")
    gone = next(e for e in events(client) if e["title"] == "Gone")
    client.post("/api/calendar/events/delete", json={"href": gone["href"], "title": "Gone"})
    client.put("/api/calendar/shares", json={"calendar_url": old_home, "user_ids": [sam_id]})
    before = sorted((e["title"], e["start"], e["calendar"], e["color"]) for e in events(client))

    [offer] = client.get("/api/calendar/move").json()
    assert (offer["name"], offer["picked"], offer["here"], offer["shared_by"]) == ("Personal", True, False, "")
    done = client.post("/api/calendar/move", json={"urls": [offer["url"]]}).json()
    assert (done["calendars"], done["added"], done["problems"]) == (1, 2, [])
    assert client.get("/api/calendar/settings").json()["here"] is True
    new_home = done["urls"][old_home.rstrip("/")]
    assert [c["url"] for c in client.get("/api/calendar").json()["calendars"]] == [new_home]
    assert sorted((e["title"], e["start"], e["calendar"], e["color"]) for e in events(client)) == before
    # Sam still sees the shared calendar and the invitation, and the bin still works.
    assert {e["source"] for e in events(client, sam)} == {"shared"} and "Zoo" in {e["title"] for e in events(client, sam)}
    assert next(e for e in events(client, sam) if e["title"] == "Zoo")["my_answer"] == "waiting"
    [binned] = client.get("/api/calendar/trash").json()
    assert client.post(f"/api/calendar/trash/{binned['id']}/restore").status_code == 204
    assert "Gone" in {e["title"] for e in events(client)}

    # What happens in TUDU now leaves the other server alone.
    zoo = next(e for e in events(client) if e["title"] == "Zoo")
    client.post("/api/calendar/events/delete", json={"href": zoo["href"], "title": "Zoo"})
    client.put("/api/calendar/home", json={"here": False})
    assert {e["title"] for e in events(client)} == {"Zoo", "Standup"}
    # Again: only what is new comes along, and what was deleted here stays deleted.
    put_ics(server, "late", ics(uid="late", title="Added later"))
    done = client.post("/api/calendar/move", json={"urls": [offer["url"]]}).json()
    assert done["added"] == 1
    assert {e["title"] for e in events(client)} == {"Added later", "Standup", "Gone"}
    assert client.get("/api/calendar/move").json()[0]["here"] is True


def test_nothing_moves_when_the_server_fails(client, server):  # noqa: F811
    assert client.get("/api/calendar/move").status_code == 404
    client.put("/api/calendar/settings", json={"url": server, "username": USER, "password": PASSWORD})
    r = client.post("/api/calendar/move", json={"urls": ["http://elsewhere.example/"]})
    assert r.status_code == 502 and client.get("/api/calendar/settings").json()["here"] is False


# ---------- Emails to guests ----------


@pytest.fixture
def outbox(client, monkeypatch):
    sent = []
    monkeypatch.setattr(settings, "smtp_host", "mail.example.org")
    monkeypatch.setattr(settings, "smtp_from", "tudu@example.org")
    monkeypatch.setattr(invite_mail, "_send", sent.extend)
    assert client.put("/api/calendar/mail", json={"email": "not an address"}).status_code == 422
    assert client.put("/api/calendar/mail", json={"email": "M@example.org"}).json()["sends"] is True

    def take():
        out = [(m["To"], m["Subject"]) for m in sent]
        last = sent[-1] if sent else None
        sent.clear()
        return out, last

    return take


def test_guests_get_email(client, outbox):
    day = (date.today() + timedelta(days=30)).isoformat()
    at = {"start": f"{day}T18:00", "end": f"{day}T20:00"}
    find = lambda: next(iter(events(client, start=day, end=day)), None)  # noqa: E731
    add(client, "Dinner", **at, attendees=["bo@example.com", "kim@example.com"], alarms=[{"minutes": 5}], location="Home")
    told, m = outbox()
    assert told == [("bo@example.com", "Invitation: Dinner"), ("kim@example.com", "Invitation: Dinner")]
    assert m["Reply-To"] == "m@example.org" and "tudu@example.org" in m["From"]
    text, invite, _attached = m.walk(), None, None
    parts = {p.get_content_type(): p for p in text}
    assert "18:00 to 20:00 (Europe/Copenhagen)" in parts["text/plain"].get_content() and "Where: Home" in parts["text/plain"].get_content()
    invite = parts["text/calendar"].get_content()
    assert parts["text/calendar"].get_param("method") == "REQUEST" and "METHOD:REQUEST" in invite and "VALARM" not in invite

    def change(**new):
        e = find()
        body = {**{k: e[k] for k in ("href", "etag", "title", "location")}, **at, "timezone": "Europe/Copenhagen", **new}
        assert client.post("/api/calendar/events/update", json=body).status_code == 204
        return outbox()[0]

    assert change(alarms=[{"minutes": 30}]) == []  # nobody else's business
    assert change(start=f"{day}T19:00") == [("bo@example.com", "Changed: Dinner"), ("kim@example.com", "Changed: Dinner")]
    assert change(start=f"{day}T19:00", attendees=["kim@example.com", "lee@example.com"]) == [
        ("lee@example.com", "Invitation: Dinner"), ("bo@example.com", "Cancelled: Dinner"),
    ]
    other = client.post("/api/calendar/calendars", json={"name": "Other"}).json()["url"]
    assert change(start=f"{day}T19:00", calendar_url=other) == []  # moved to another calendar: the same to them
    e = find()
    client.post("/api/calendar/events/delete", json={"href": e["href"], "title": "Dinner"})
    told, m = outbox()
    assert told == [("kim@example.com", "Cancelled: Dinner"), ("lee@example.com", "Cancelled: Dinner")]
    assert "METHOD:CANCEL" in str(m)
    # Something that is over, and importing a file, send nothing.
    add(client, "Past", start="2020-01-01T10:00", end="2020-01-01T11:00", attendees=["bo@example.com"])
    client.post("/api/calendar/import", json={"calendar_url": other, "ics": WEEKLY.replace("SUMMARY", "ORGANIZER:mailto:m@example.org\nATTENDEE:mailto:bo@example.com\nSUMMARY")})
    assert outbox()[0] == []


def test_email_problems_are_told(client, monkeypatch):
    client.put("/api/calendar/mail", json={"email": "m@example.org"})
    assert client.get("/api/calendar").json()["guest_mail"] == ""
    monkeypatch.setattr(settings, "smtp_host", "127.0.0.1")
    monkeypatch.setattr(settings, "smtp_port", 1)
    monkeypatch.setattr(settings, "smtp_from", "tudu@example.org")
    assert client.get("/api/calendar").json()["guest_mail"] == "tudu"
    day = (date.today() + timedelta(days=3)).isoformat()
    add(client, "Dinner", start=f"{day}T18:00", end=f"{day}T20:00", attendees=["bo@example.com"])
    assert "couldn't be sent" in client.get("/api/calendar/mail").json()["error"]
    assert len(events(client, start=day, end=day)) == 1  # saved all the same
    assert client.post("/api/calendar/mail/test").status_code == 502
    invite_mail.last_error.clear()


def test_guests_answer_on_their_own_page(client, outbox, monkeypatch):
    told_me = []
    monkeypatch.setattr("app.push.send_to", lambda _session, _user, note: told_me.append(note()["body"]))
    monkeypatch.setattr(settings, "guest_url", "https://guests.example.org")
    day = (date.today() + timedelta(days=30)).isoformat()
    guests = {"attendees": ["bo@example.com", "kim@example.com"]}
    add(client, "Dinner", start=f"{day}T18:00", end=f"{day}T20:00", location="Home", description="Bring a hat", **guests)
    _, m = outbox()
    text = next(p for p in m.walk() if p.get_content_type() == "text/plain").get_content()
    token = text.split("https://guests.example.org/open/")[1].split()[0]
    find = lambda: next(iter(events(client, start=day, end=day)), None)  # noqa: E731
    e = find()
    link = lambda email, **k: client.post("/api/calendar/guest-link", json={"href": e["href"], "email": email}, **k)  # noqa: E731
    assert link("kim@example.com").json()["url"].endswith(token) and not link("bo@example.com").json()["url"].endswith(token)
    _, sam = person(client, "sam")
    assert link("lee@example.com").status_code == 404 and link("kim@example.com", headers=sam).status_code == 404

    guest = TestClient(open_app())
    page = lambda: guest.get(f"/api/open/{token}")  # noqa: E731
    say = lambda answer: guest.post(f"/api/open/{token}/coming", json={"answer": answer}).status_code  # noqa: E731
    seen = page().json()
    assert seen["kind"] == "event" and "bo@" not in str(seen) and "m@example" not in str(seen)
    data = seen["data"]
    assert (data["title"], data["place"], data["text"], data["answer"], data["repeats"], data["host"]) == ("Dinner", "Home", "Bring a hat", "", False, "")
    assert "18:00 to 20:00 (Europe/Copenhagen)" in data["when"]
    assert say("never") == 422 and say("yes") == 200 and say("yes") == 200 and say("no") == 200
    assert told_me == ["kim@example.com is going.", "kim@example.com is not going."]
    assert {a["email"]: a["answer"] for a in find()["attendees"]} == {"bo@example.com": "waiting", "kim@example.com": "no"}
    assert page().json()["data"]["answer"] == "no" and outbox()[0] == []

    # The answer stays when the owner changes the appointment, and the link works in another calendar too.
    other = client.post("/api/calendar/calendars", json={"name": "Other"}).json()["url"]
    e = find()
    change = {"href": e["href"], "etag": e["etag"], "title": "Supper", "start": f"{day}T18:00", "end": f"{day}T20:00", "calendar_url": other}
    assert client.post("/api/calendar/events/update", json={**change, **guests}).status_code == 204
    assert page().json()["data"]["title"] == "Supper" and page().json()["data"]["answer"] == "no"
    e = find()
    client.post("/api/calendar/events/update", json={**change, "href": e["href"], "etag": e["etag"], "status": "cancelled"})
    assert page().json()["data"]["cancelled"] and say("yes") == 409
    # Off the list: the link is dead.
    e = find()
    client.post("/api/calendar/events/update", json={**change, "href": e["href"], "etag": e["etag"], "attendees": ["bo@example.com"]})
    assert page().status_code == 404 and say("yes") == 404


def test_guest_links_stop_after_the_appointment(client):
    client.put("/api/calendar/mail", json={"email": "m@example.org"})
    guest = TestClient(open_app())

    def link(title, days, **extra):
        day = (date.today() - timedelta(days=days)).isoformat()
        add(client, title, start=f"{day}T18:00", end=f"{day}T20:00", attendees=["bo@example.com"], **extra)
        e = next(e for e in events(client, start=day, end=day) if e["title"] == title)
        return client.post("/api/calendar/guest-link", json={"href": e["href"], "email": "bo@example.com"}).json()["url"].rsplit("/", 1)[1]

    page = lambda token: guest.get(f"/api/open/{token}")  # noqa: E731
    weekly, lately, long_ago = link("Choir", 50, rrule="FREQ=WEEKLY"), link("Lunch", 5), link("Party", 50)
    assert page(lately).json()["data"]["over"] and guest.post(f"/api/open/{lately}/coming", json={"answer": "yes"}).status_code == 409
    assert page(long_ago).status_code == 404
    assert page(weekly).json()["data"]["repeats"] and guest.post(f"/api/open/{weekly}/coming", json={"answer": "maybe"}).status_code == 200
    link("Another", 1)  # making a link clears out the dead ones
    with Session(db.engine) as s:
        assert s.get(PublicLink, long_ago) is None and s.get(PublicLink, lately) is not None
