import sqlite3
from datetime import datetime, timedelta, timezone

import pytest
from fastapi.testclient import TestClient

from app import db, push
from app.config import settings
from app.main import create_app
from app.models import Task
from sqlmodel import Session


@pytest.fixture
def client(tmp_path, monkeypatch):
    monkeypatch.setattr(settings, "password", "secret")
    monkeypatch.setattr(settings, "data_dir", tmp_path)
    app = create_app(f"sqlite:///{tmp_path / 'test.db'}", reminders=False)
    with TestClient(app) as c:
        token = c.post("/api/login", json={"password": "secret"}).json()["token"]
        c.headers["Authorization"] = f"Bearer {token}"
        yield c


def test_time_and_duration(client):
    t = client.post(
        "/api/tasks", json={"title": "Dentist", "due_date": "2026-12-03", "due_time": "14:30", "duration_min": 45}
    ).json()
    assert t["due_time"] == "14:30" and t["duration_min"] == 45
    assert client.post("/api/tasks", json={"title": "x", "due_time": "25:00"}).status_code == 422
    r = client.patch(f"/api/tasks/{t['id']}", json={"due_time": None, "duration_min": None})
    assert r.json()["due_time"] is None and r.json()["duration_min"] is None


def test_tasks_sorted_by_time(client):
    for title, time in [("late", "18:00"), ("none", None), ("early", "08:15")]:
        client.post("/api/tasks", json={"title": title, "due_date": "2026-12-03", "due_time": time})
    assert [t["title"] for t in client.get("/api/tasks").json()] == ["early", "late", "none"]


def test_subtasks(client):
    parent = client.post("/api/tasks", json={"title": "Move house", "due_date": "2026-12-05"}).json()
    a = client.post("/api/tasks", json={"title": "Boxes", "parent_id": parent["id"]}).json()
    client.post("/api/tasks", json={"title": "Van", "parent_id": parent["id"]})
    assert client.post("/api/tasks", json={"title": "deep", "parent_id": a["id"]}).status_code == 422
    subs = client.get("/api/tasks", params={"parent_id": parent["id"]}).json()
    assert [s["title"] for s in subs] == ["Boxes", "Van"]
    # Subtasks don't show up in the inbox and are removed with their parent.
    assert client.get("/api/tasks", params={"inbox": True}).json() == []
    client.delete(f"/api/tasks/{parent['id']}")
    assert client.get("/api/tasks").json() == []


def test_labels(client):
    home = client.post("/api/labels", json={"name": "home", "color": "#b9ec9c"}).json()
    work = client.post("/api/labels", json={"name": "Work"}).json()
    t = client.post("/api/tasks", json={"title": "Fix sink", "label_ids": [home["id"]]}).json()
    assert t["label_ids"] == [home["id"]]
    t = client.patch(f"/api/tasks/{t['id']}", json={"label_ids": [home["id"], work["id"]]}).json()
    assert t["label_ids"] == sorted([home["id"], work["id"]])
    assert len(client.get("/api/tasks", params={"label_id": work["id"]}).json()) == 1
    assert [x["name"] for x in client.get("/api/labels").json()] == ["home", "Work"]
    client.delete(f"/api/labels/{work['id']}")
    assert client.get(f"/api/tasks/{t['id']}").json()["label_ids"] == [home["id"]]
    assert client.post("/api/tasks", json={"title": "x", "label_ids": [999]}).status_code == 404


def test_repeating_task(client):
    lbl = client.post("/api/labels", json={"name": "health"}).json()
    t = client.post(
        "/api/tasks",
        json={
            "title": "Run",
            "due_date": "2026-11-28",
            "due_time": "07:00",
            "recurrence": "daily",
            "label_ids": [lbl["id"]],
            "remind_at": "2026-11-28T06:45:00Z",
        },
    ).json()
    client.post("/api/tasks", json={"title": "Shoes", "parent_id": t["id"]})
    done = client.patch(
        f"/api/tasks/{t['id']}", json={"done": True}, headers={"X-Local-Date": "2026-12-02"}
    ).json()
    assert done["done"] and done["recurrence"] is None
    tasks = client.get("/api/tasks", params={"done": False}).json()
    nxt = [x for x in tasks if x["parent_id"] is None][0]
    # Ticked off late, so it comes back tomorrow rather than on every missed day.
    assert nxt["due_date"] == "2026-12-03" and nxt["recurrence"] == "daily"
    assert nxt["due_time"] == "07:00" and nxt["label_ids"] == [lbl["id"]]
    assert nxt["remind_at"] == "2026-12-03T06:45:00Z"
    subs = [x for x in tasks if x["parent_id"] == nxt["id"]]
    assert [s["title"] for s in subs] == ["Shoes"] and not subs[0]["done"]
    assert client.patch(f"/api/tasks/{t['id']}", json={"recurrence": "hourly"}).status_code == 422


def test_timer(client):
    a = client.post("/api/tasks", json={"title": "Write", "duration_min": 25}).json()
    b = client.post("/api/tasks", json={"title": "Read"}).json()
    r = client.post(f"/api/tasks/{a['id']}/timer/start").json()
    assert r[-1]["timer_started_at"].endswith("Z")
    # Starting another timer stops the first one.
    r = client.post(f"/api/tasks/{b['id']}/timer/start").json()
    stopped = next(x for x in r if x["id"] == a["id"])
    assert stopped["timer_started_at"] is None
    # Pretend the timer on b started 10 minutes ago.
    with Session(db.engine) as s:
        task = s.get(Task, b["id"])
        task.timer_started_at = task.timer_started_at - timedelta(minutes=10)
        s.add(task)
        s.commit()
    r = client.post(f"/api/tasks/{b['id']}/timer/stop").json()
    assert r["timer_started_at"] is None and 599 <= r["time_spent_sec"] <= 602
    # Ticking off a task stops its timer.
    client.post(f"/api/tasks/{a['id']}/timer/start")
    r = client.patch(f"/api/tasks/{a['id']}", json={"done": True}).json()
    assert r["timer_started_at"] is None


def test_reminders_are_sent_once(client, monkeypatch):
    sent = []
    monkeypatch.setattr(push, "webpush", lambda sub, data, **kw: sent.append(data))
    client.post("/api/push/subscribe", json={"endpoint": "https://push.example/1", "keys": {"p256dh": "k", "auth": "a"}})
    past = (datetime.now(timezone.utc) - timedelta(minutes=1)).isoformat()
    future = (datetime.now(timezone.utc) + timedelta(hours=1)).isoformat()
    client.post("/api/tasks", json={"title": "Call mum", "remind_at": past})
    client.post("/api/tasks", json={"title": "Later", "remind_at": future})
    push.check_once()
    push.check_once()
    assert len(sent) == 1 and "Call mum" in sent[0]
    assert client.get("/api/push/key").json()["key"]


def test_old_database_is_upgraded(tmp_path, monkeypatch):
    """A database from version 0.1 keeps its tasks and gains the new columns."""
    path = tmp_path / "old.db"
    con = sqlite3.connect(path)
    con.executescript(
        """
        CREATE TABLE project (name VARCHAR(200) NOT NULL, color VARCHAR(20) NOT NULL, archived BOOLEAN NOT NULL,
            id INTEGER PRIMARY KEY, created_at DATETIME NOT NULL, updated_at DATETIME NOT NULL);
        CREATE TABLE task (title VARCHAR(500) NOT NULL, notes VARCHAR NOT NULL, due_date DATE, priority INTEGER NOT NULL,
            project_id INTEGER REFERENCES project(id) ON DELETE SET NULL, sort_order FLOAT NOT NULL,
            id INTEGER PRIMARY KEY, done BOOLEAN NOT NULL, done_at DATETIME,
            created_at DATETIME NOT NULL, updated_at DATETIME NOT NULL);
        CREATE TABLE authtoken (token VARCHAR PRIMARY KEY, created_at DATETIME NOT NULL, last_used_at DATETIME NOT NULL);
        INSERT INTO task VALUES ('Old task', 'keep me', '2026-12-01', 2, NULL, 0, 1, 0, NULL,
            '2026-12-01 10:00:00', '2026-12-01 10:00:00');
        """
    )
    con.commit()
    con.close()
    monkeypatch.setattr(settings, "password", "secret")
    monkeypatch.setattr(settings, "data_dir", tmp_path)
    with TestClient(create_app(f"sqlite:///{path}", reminders=False)) as c:
        c.headers["Authorization"] = "Bearer " + c.post("/api/login", json={"password": "secret"}).json()["token"]
        [task] = c.get("/api/tasks").json()
        assert task["title"] == "Old task" and task["notes"] == "keep me" and task["priority"] == 2
        assert task["time_spent_sec"] == 0 and task["recur_every"] == 1 and task["label_ids"] == []
        r = c.patch(f"/api/tasks/{task['id']}", json={"due_time": "09:00", "recurrence": "weekly"})
        assert r.status_code == 200
    assert (tmp_path / "old.db.before-upgrade").exists()
