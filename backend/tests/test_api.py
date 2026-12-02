import pytest
from fastapi.testclient import TestClient

from app.config import settings
from app.main import create_app


@pytest.fixture
def client(tmp_path, monkeypatch):
    monkeypatch.setattr(settings, "password", "secret")
    monkeypatch.setattr(settings, "data_dir", tmp_path)
    app = create_app(f"sqlite:///{tmp_path / 'test.db'}", reminders=False)
    with TestClient(app) as c:
        token = c.post("/api/login", json={"password": "secret"}).json()["token"]
        c.headers["Authorization"] = f"Bearer {token}"
        yield c


def test_login_rejects_wrong_password(client):
    r = client.post("/api/login", json={"password": "nope"})
    assert r.status_code == 401


def test_requires_auth(client):
    del client.headers["Authorization"]
    assert client.get("/api/tasks").status_code == 401


def test_task_lifecycle(client):
    r = client.post("/api/tasks", json={"title": "Buy milk"})
    assert r.status_code == 201
    task = r.json()
    assert task["done"] is False and task["due_date"] is None

    inbox = client.get("/api/tasks", params={"inbox": True}).json()
    assert [t["id"] for t in inbox] == [task["id"]]

    r = client.patch(f"/api/tasks/{task['id']}", json={"due_date": "2026-12-03", "done": True})
    assert r.json()["done"] is True and r.json()["done_at"] is not None
    assert client.get("/api/tasks", params={"inbox": True}).json() == []

    week = client.get("/api/tasks", params={"start": "2026-12-01", "end": "2026-12-07"}).json()
    assert len(week) == 1

    # Clearing the date puts it back in the inbox.
    client.patch(f"/api/tasks/{task['id']}", json={"due_date": None, "done": False})
    assert len(client.get("/api/tasks", params={"inbox": True}).json()) == 1

    assert client.delete(f"/api/tasks/{task['id']}").status_code == 204
    assert client.get(f"/api/tasks/{task['id']}").status_code == 404


def test_projects_and_progress(client):
    p = client.post("/api/projects", json={"name": "House"}).json()
    a = client.post("/api/tasks", json={"title": "Paint", "project_id": p["id"]}).json()
    client.post("/api/tasks", json={"title": "Clean", "project_id": p["id"]})
    client.patch(f"/api/tasks/{a['id']}", json={"done": True})

    got = client.get(f"/api/projects/{p['id']}").json()
    assert got["task_count"] == 2 and got["done_count"] == 1

    # Deleting a project keeps its tasks.
    client.delete(f"/api/projects/{p['id']}")
    assert len(client.get("/api/tasks").json()) == 2


def test_unknown_project_rejected(client):
    r = client.post("/api/tasks", json={"title": "x", "project_id": 999})
    assert r.status_code == 404
