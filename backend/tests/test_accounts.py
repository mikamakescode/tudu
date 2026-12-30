import sqlite3

from fastapi.testclient import TestClient

from app.config import settings
from app.main import create_app


def _login(client, username, password):
    r = client.post("/api/login", json={"username": username, "password": password})
    assert r.status_code == 200, r.text
    return {"Authorization": f"Bearer {r.json()['token']}"}


def test_first_account_is_admin(client):
    me = client.get("/api/me").json()
    assert me["username"] == "admin" and me["is_admin"] and me["is_owner"]
    # The same password also works with the name, in any case.
    _login(client, "Admin", "secret")


def test_wrong_name_rejected(client):
    r = client.post("/api/login", json={"username": "nobody", "password": "secret"})
    assert r.status_code == 401


def test_admin_adds_account_and_data_is_separate(client):
    r = client.post("/api/users", json={"username": "Sam", "password": "sams-pass"})
    assert r.status_code == 201 and r.json()["username"] == "sam"
    assert client.post("/api/users", json={"username": "sam", "password": "another"}).status_code == 409

    mine = client.post("/api/tasks", json={"title": "Mine"}).json()
    project = client.post("/api/projects", json={"name": "Mine"}).json()
    label = client.post("/api/labels", json={"name": "mine"}).json()

    sam = _login(client, "sam", "sams-pass")
    assert client.get("/api/me", headers=sam).json()["is_admin"] is False
    assert client.get("/api/tasks", headers=sam).json() == []
    assert client.get("/api/projects", headers=sam).json() == []
    assert client.get("/api/labels", headers=sam).json() == []
    assert client.get(f"/api/tasks/{mine['id']}", headers=sam).status_code == 404
    assert client.patch(f"/api/tasks/{mine['id']}", headers=sam, json={"done": True}).status_code == 404
    assert client.delete(f"/api/projects/{project['id']}", headers=sam).status_code == 404
    # Can't file a task under someone else's project, label or parent.
    assert client.post("/api/tasks", headers=sam, json={"title": "x", "project_id": project["id"]}).status_code == 404
    assert client.post("/api/tasks", headers=sam, json={"title": "x", "label_ids": [label["id"]]}).status_code == 404
    assert client.post("/api/tasks", headers=sam, json={"title": "x", "parent_id": mine["id"]}).status_code == 404
    # Not an admin.
    assert client.get("/api/users", headers=sam).status_code == 403

    theirs = client.post("/api/tasks", headers=sam, json={"title": "Theirs", "recurrence": "daily"}).json()
    client.post(f"/api/tasks/{theirs['id']}/timer/start", headers=sam)
    # Starting my timer doesn't stop theirs.
    client.post(f"/api/tasks/{mine['id']}/timer/start")
    assert client.get(f"/api/tasks/{theirs['id']}", headers=sam).json()["timer_started_at"] is not None
    # A repeat copy stays theirs.
    client.patch(f"/api/tasks/{theirs['id']}", headers=sam, json={"done": True})
    assert len(client.get("/api/tasks", headers=sam).json()) == 2
    assert [t["title"] for t in client.get("/api/tasks").json()] == ["Mine"]


def test_admin_resets_password_and_deletes(client):
    sam_id = client.post("/api/users", json={"username": "sam", "password": "sams-pass"}).json()["id"]
    sam = _login(client, "sam", "sams-pass")
    client.post("/api/tasks", headers=sam, json={"title": "Theirs"})

    client.patch(f"/api/users/{sam_id}", json={"password": "new-pass"})
    assert client.get("/api/me", headers=sam).status_code == 401
    sam = _login(client, "sam", "new-pass")

    client.patch(f"/api/users/{sam_id}", json={"is_admin": True})
    assert client.get("/api/users", headers=sam).status_code == 200
    # The first account can't be demoted or deleted, even by another admin.
    owner_id = client.get("/api/me").json()["id"]
    assert client.patch(f"/api/users/{owner_id}", headers=sam, json={"is_admin": False}).status_code == 409
    assert client.delete(f"/api/users/{owner_id}", headers=sam).status_code == 409
    assert client.delete(f"/api/users/{owner_id}").status_code == 409

    assert client.delete(f"/api/users/{sam_id}").status_code == 204
    assert client.get("/api/me", headers=sam).status_code == 401
    assert [u["username"] for u in client.get("/api/users").json()] == ["admin"]


def test_change_own_password(client):
    other = _login(client, "admin", "secret")
    assert client.post("/api/me/password", json={"current_password": "nope", "new_password": "newpass"}).status_code == 403
    assert client.post("/api/me/password", json={"current_password": "secret", "new_password": "newpass"}).status_code == 204
    # This device stays logged in, the others are logged out.
    assert client.get("/api/me").status_code == 200
    assert client.get("/api/me", headers=other).status_code == 401
    _login(client, "admin", "newpass")


def test_own_calendar_settings(client, monkeypatch):
    monkeypatch.setattr(settings, "caldav_url", "https://cloud.example/dav")
    monkeypatch.setattr(settings, "caldav_user", "m")
    monkeypatch.setattr(settings, "caldav_password", "app-pass")
    got = client.get("/api/calendar/settings").json()
    assert got["from_server"] and got["url"] == "https://cloud.example/dav"

    client.post("/api/users", json={"username": "sam", "password": "sams-pass"})
    sam = _login(client, "sam", "sams-pass")
    # The server's calendar is only the first account's.
    assert client.get("/api/calendar/settings", headers=sam).json()["here"] is True
    r = client.put("/api/calendar/settings", headers=sam, json={"url": "https://x.example/dav", "username": "sam", "password": "pw", "calendars": "Home, Work"})
    got = r.json()
    assert got == {"url": "https://x.example/dav", "username": "sam", "has_password": True, "calendars": "Home, Work", "from_server": False, "here": False}
    # Saving again without a password keeps it.
    got = client.put("/api/calendar/settings", headers=sam, json={"url": "https://x.example/dav", "username": "sam2"}).json()
    assert got["has_password"] and got["username"] == "sam2"


def test_old_database_moves_to_first_account(tmp_path, monkeypatch):
    """A database from before accounts: everything goes to the first account and logins keep working."""
    monkeypatch.setattr(settings, "password", "secret")
    monkeypatch.setattr(settings, "data_dir", tmp_path)
    db = tmp_path / "old.db"
    con = sqlite3.connect(db)
    con.executescript(
        """
        CREATE TABLE project (name VARCHAR(200) NOT NULL, color VARCHAR(20) NOT NULL, archived BOOLEAN NOT NULL,
            id INTEGER PRIMARY KEY, created_at DATETIME NOT NULL, updated_at DATETIME NOT NULL);
        CREATE TABLE authtoken (token VARCHAR PRIMARY KEY, created_at DATETIME NOT NULL, last_used_at DATETIME NOT NULL);
        INSERT INTO project VALUES ('House', '#fff', 0, 1, '2026-12-01 10:00:00', '2026-12-01 10:00:00');
        INSERT INTO authtoken VALUES ('old-token', '2026-12-01 10:00:00', '2026-12-01 10:00:00');
        """
    )
    con.close()
    app = create_app(f"sqlite:///{db}", reminders=False)
    with TestClient(app) as c:
        c.headers["Authorization"] = "Bearer old-token"
        assert c.get("/api/me").json()["username"] == "admin"
        assert [p["name"] for p in c.get("/api/projects").json()] == ["House"]
        # Old apps log in with just the password.
        assert c.post("/api/login", json={"password": "secret"}).status_code == 200


def test_tabs_switched_off(client, monkeypatch):
    from app import db, push

    assert client.get("/api/me/tabs").json() == {"hidden": []}
    # Today can't be switched off; doubles are dropped.
    r = client.put("/api/me/tabs", json={"hidden": ["plants", "today", "chat", "plants"]})
    assert r.json() == {"hidden": ["plants", "chat"]}
    assert client.get("/api/me/tabs").json() == {"hidden": ["plants", "chat"]}
    assert client.put("/api/me/tabs", json={"hidden": ["a,b"]}).status_code == 422
    # Each person has their own choice.
    client.post("/api/users", json={"username": "sam", "password": "sams-pass"})
    sam = _login(client, "sam", "sams-pass")
    assert client.get("/api/me/tabs", headers=sam).json() == {"hidden": []}

    # With the Forum off, its notifications stay quiet; others still come.
    sent = []
    monkeypatch.setattr(push, "send", lambda session, sub, payload: sent.append(payload["title"]))
    r = client.post("/api/push/subscribe", json={"endpoint": "https://push.example/1", "keys": {"p256dh": "k", "auth": "a"}})
    assert r.status_code < 300, r.text
    me = client.get("/api/me").json()["id"]
    with db.Session(db.engine) as session:
        push.send_to(session, me, lambda: {"title": "chat", "body": "", "url": "#/chat/1"})
        push.send_to(session, me, lambda: {"title": "topic", "body": "", "url": "#/boards/1/2"})
        push.send_to(session, me, lambda: {"title": "task", "body": ""})
        client.put("/api/me/tabs", json={"hidden": []})
        session.expire_all()
        push.send_to(session, me, lambda: {"title": "chat again", "body": "", "url": "#/chat/1"})
    assert sent == ["task", "chat again"]


def test_evening_close(client):
    from datetime import date, timedelta

    today = date.today()
    url = "/api/me/evening"
    assert client.get(url).json() == {"evening_from": "19:00", "full_day_min": 360, "closed_day": None}
    r = client.patch(url, json={"evening_from": "21:30", "full_day_min": 240})
    assert r.json() == {"evening_from": "21:30", "full_day_min": 240, "closed_day": None}
    # Closing a day leaves the settings alone.
    r = client.patch(url, json={"closed_day": str(today)})
    assert r.json() == {"evening_from": "21:30", "full_day_min": 240, "closed_day": str(today)}
    # A phone that was offline sends an older day late.
    r = client.patch(url, json={"closed_day": str(today - timedelta(days=2))})
    assert r.json()["closed_day"] == str(today)
    # "" turns the offer off.
    assert client.patch(url, json={"evening_from": ""}).json()["evening_from"] == ""
    for bad in ({"evening_from": "25:00"}, {"full_day_min": 5}, {"closed_day": str(today + timedelta(days=5))}):
        assert client.patch(url, json=bad).status_code == 422
    # Each person has their own.
    client.post("/api/users", json={"username": "sam", "password": "sams-pass"})
    sam = _login(client, "sam", "sams-pass")
    assert client.get(url, headers=sam).json()["closed_day"] is None
