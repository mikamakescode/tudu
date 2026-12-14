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


def test_reorder_tasks(client):
    ids = [client.post("/api/tasks", json={"title": t, "due_date": "2026-12-14"}).json()["id"] for t in "abc"]
    # A timed, high-priority task still follows the order the person chose.
    client.patch(f"/api/tasks/{ids[0]}", json={"due_time": "09:00", "priority": 3})
    r = client.post("/api/tasks/reorder", json={"ids": [ids[2], ids[1], ids[0]]})
    assert r.status_code == 200
    assert {t["id"]: t["sort_order"] for t in r.json()} == {ids[2]: 1, ids[1]: 2, ids[0]: 3}
    listed = [t["id"] for t in client.get("/api/tasks", params={"start": "2026-12-14", "end": "2026-12-14"}).json()]
    assert listed == [ids[2], ids[1], ids[0]]
    # Only tasks that move are touched.
    r = client.post("/api/tasks/reorder", json={"ids": [ids[2], ids[0], ids[1]]})
    assert sorted(t["id"] for t in r.json()) == sorted([ids[0], ids[1]])
    assert client.post("/api/tasks/reorder", json={"ids": [ids[0], 99999]}).status_code == 404


def test_upgrade_clears_old_task_order(tmp_path, monkeypatch):
    from sqlalchemy import text

    from app import db
    from app.config import settings

    monkeypatch.setattr(settings, "password", "secret")
    url = f"sqlite:///{tmp_path / 'old.db'}"
    engine = db.init_engine(url)
    from sqlmodel import Session

    from app.models import Task

    with Session(engine) as session:
        session.add(Task(title="x", sort_order=7))
        session.commit()
    with engine.begin() as conn:
        conn.exec_driver_sql("PRAGMA user_version = 0")
    engine = db.init_engine(url)
    with engine.begin() as conn:
        assert conn.execute(text("SELECT sort_order FROM task")).scalar() == 0
        conn.execute(text("UPDATE task SET sort_order = 3"))
    engine = db.init_engine(url)
    with engine.begin() as conn:
        assert conn.execute(text("SELECT sort_order FROM task")).scalar() == 3
