def test_goal_with_steps(client):
    r = client.post("/api/goals", json={"title": "Run a half marathon", "icon": "🏃", "steps": ["Buy shoes", " ", "Run 10 km"]})
    assert r.status_code == 201, r.text
    g = r.json()
    assert g["kind"] == "steps" and g["steps_total"] == 2 and g["progress"] == 0

    steps = [t for t in client.get("/api/tasks").json() if t["goal_id"] == g["id"]]
    assert [t["title"] for t in steps] == ["Buy shoes", "Run 10 km"]
    # Steps stay out of the inbox.
    assert client.get("/api/tasks", params={"inbox": True}).json() == []

    client.patch(f"/api/tasks/{steps[0]['id']}", json={"done": True})
    g = client.get(f"/api/goals/{g['id']}").json()
    assert g["steps_done"] == 1 and g["progress"] == 0.5

    # Any task can become a step.
    t = client.post("/api/tasks", json={"title": "Sign up", "goal_id": g["id"]}).json()
    assert t["goal_id"] == g["id"]
    assert client.get(f"/api/goals/{g['id']}").json()["steps_total"] == 3
    assert client.post("/api/tasks", json={"title": "x", "goal_id": 999}).status_code == 404

    g = client.patch(f"/api/goals/{g['id']}", json={"status": "achieved"}, headers={"X-Local-Date": "2026-12-19"}).json()
    assert g["achieved_on"] == "2026-12-19" and g["progress"] == 1

    assert client.delete(f"/api/goals/{g['id']}", params={"keep_steps": True}).status_code == 204
    assert client.get(f"/api/goals/{g['id']}").status_code == 404
    left = [t for t in client.get("/api/tasks").json() if t["title"] in ("Buy shoes", "Run 10 km", "Sign up")]
    assert len(left) == 3 and all(t["goal_id"] is None for t in left)


def test_number_goal(client):
    g = client.post("/api/goals", json={"title": "Read books", "kind": "number", "target": 12, "unit": "books"}).json()
    g = client.post(f"/api/goals/{g['id']}/entries", json={"amount": 3, "note": "holiday"}).json()
    assert g["amount"] == 3 and g["progress"] == 0.25
    entries = client.get(f"/api/goals/{g['id']}/entries").json()
    assert entries[0]["note"] == "holiday"
    g = client.delete(f"/api/goals/{g['id']}/entries/{entries[0]['id']}").json()
    assert g["amount"] == 0
    assert client.post(f"/api/goals/{g['id']}/entries", json={"amount": 0}).status_code == 422
    assert client.post("/api/goals", json={"title": "x", "kind": "vibes"}).status_code == 422


def test_goal_counts_linked_project(client):
    p = client.post("/api/projects", json={"name": "Garden", "icon": "🌻"}).json()
    assert p["icon"] == "🌻"
    client.post("/api/tasks", json={"title": "Dig", "project_id": p["id"]})
    g = client.post("/api/goals", json={"title": "Lovely garden", "project_id": p["id"], "steps": ["Plan beds"]}).json()
    assert g["steps_total"] == 2
    p = client.patch(f"/api/projects/{p['id']}", json={"icon": ""}).json()
    assert p["icon"] == ""


def test_goals_are_private(client):
    g = client.post("/api/goals", json={"title": "Mine"}).json()
    client.post("/api/users", json={"username": "bob", "password": "bobpass1"})
    token = client.post("/api/login", json={"username": "bob", "password": "bobpass1"}).json()["token"]
    bob = {"Authorization": f"Bearer {token}"}
    assert client.get("/api/goals", headers=bob).json() == []
    assert client.patch(f"/api/goals/{g['id']}", json={"title": "x"}, headers=bob).status_code == 404


def test_deleting_an_account_with_goals(client):
    client.post("/api/users", json={"username": "bob", "password": "bobpass1"})
    token = client.post("/api/login", json={"username": "bob", "password": "bobpass1"}).json()["token"]
    bob = {"Authorization": f"Bearer {token}"}
    g = client.post("/api/goals", json={"title": "Read", "kind": "number", "target": 5}, headers=bob).json()
    client.post(f"/api/goals/{g['id']}/entries", json={"amount": 1}, headers=bob)
    bob_id = next(u["id"] for u in client.get("/api/users").json() if u["username"] == "bob")
    assert client.delete(f"/api/users/{bob_id}").status_code == 204


def _history(client, g):
    return client.get(f"/api/goals/{g['id']}/history").json()


def _undo(client, g, event):
    return client.post(f"/api/goals/{g['id']}/history/{event['id']}/undo")


def _steps(client, g):
    return {t["title"]: t for t in client.get("/api/tasks").json() if t["goal_id"] == g["id"]}


def test_ticks_are_in_the_history_and_can_be_undone(client):
    g = client.post("/api/goals", json={"title": "Run", "steps": ["Buy shoes", "Run 5 km"]}).json()
    shoes = _steps(client, g)["Buy shoes"]
    client.patch(f"/api/tasks/{shoes['id']}", json={"done": True})
    client.patch(f"/api/tasks/{shoes['id']}", json={"done": True})  # nothing new
    client.patch(f"/api/tasks/{shoes['id']}", json={"done": False})
    h = _history(client, g)
    assert [e["kind"] for e in h] == ["unticked", "ticked", "created"]
    assert [e["can_undo"] for e in h] == [True, False, False]
    # Undo the untick, then the tick.
    assert _undo(client, g, h[1]).status_code == 409
    assert _undo(client, g, h[0]).json()["steps_done"] == 1
    h = _history(client, g)
    assert h[0]["undone"] and h[1]["can_undo"]
    assert _undo(client, g, h[1]).json()["steps_done"] == 0
    assert not any(e["can_undo"] for e in _history(client, g))
    # A deleted step stays in the list but can't be undone.
    client.patch(f"/api/tasks/{shoes['id']}", json={"done": True})
    client.delete(f"/api/tasks/{shoes['id']}")
    top = _history(client, g)[0]
    assert top["text"] == "Ticked off “Buy shoes”" and not top["can_undo"]


def test_undo_achieved_keeps_the_ticks(client):
    g = client.post("/api/goals", json={"title": "Run", "steps": ["A", "B"]}).json()
    a = _steps(client, g)["A"]
    client.patch(f"/api/tasks/{a['id']}", json={"done": True})
    client.patch(f"/api/goals/{g['id']}", json={"status": "achieved"})
    top = _history(client, g)[0]
    assert top["kind"] == "achieved" and top["can_undo"]
    g = _undo(client, g, top).json()
    assert g["status"] == "active" and g["achieved_on"] is None and g["steps_done"] == 1


def test_reset_and_undo_reset(client):
    g = client.post("/api/goals", json={"title": "Run", "steps": ["A", "B"]}).json()
    s = _steps(client, g)
    sub = client.post("/api/tasks", json={"title": "sub", "parent_id": s["A"]["id"]}).json()
    # B repeats: ticking it makes the next round.
    client.patch(f"/api/tasks/{s['B']['id']}", json={"recurrence": "daily", "due_date": "2026-12-20"})
    for t in (sub, s["A"], s["B"]):
        client.patch(f"/api/tasks/{t['id']}", json={"done": True})
    done_at = client.get(f"/api/tasks/{s['A']['id']}").json()["done_at"]
    client.patch(f"/api/goals/{g['id']}", json={"status": "achieved"}, headers={"X-Local-Date": "2026-12-19"})

    r = client.post(f"/api/goals/{g['id']}/reset").json()
    assert (r["status"], r["achieved_on"], r["steps_done"], r["steps_total"], r["progress"]) == ("active", None, 0, 2, 0)
    assert client.get(f"/api/tasks/{sub['id']}").json()["done"] is False

    top = _history(client, g)[0]
    assert top["kind"] == "reset" and top["can_undo"]
    r = _undo(client, g, top).json()
    assert (r["status"], r["achieved_on"], r["steps_done"], r["steps_total"]) == ("achieved", "2026-12-19", 2, 3)
    assert client.get(f"/api/tasks/{s['A']['id']}").json()["done_at"] == done_at
    assert client.get(f"/api/tasks/{sub['id']}").json()["done"] is True


def test_reset_a_number_goal(client):
    g = client.post("/api/goals", json={"title": "Read", "kind": "number", "target": 5, "unit": "books"}).json()
    client.post(f"/api/goals/{g['id']}/entries", json={"amount": 2, "note": "holiday"})
    client.post(f"/api/goals/{g['id']}/entries", json={"amount": 3})
    entry = client.get(f"/api/goals/{g['id']}/entries").json()[0]
    client.delete(f"/api/goals/{g['id']}/entries/{entry['id']}")
    h = _history(client, g)
    assert [e["text"] for e in h] == ["Removed 3 books", "Added 3 books", "Added 2 books (holiday)", "Goal started"]
    assert [e["can_undo"] for e in h] == [True, False, True, False]
    assert _undo(client, g, h[0]).json()["amount"] == 5
    assert client.post(f"/api/goals/{g['id']}/reset").json()["amount"] == 0
    assert _undo(client, g, _history(client, g)[0]).json()["amount"] == 5
    # The amounts can still be undone one by one after that.
    added = next(e for e in _history(client, g) if e["text"].startswith("Added 2"))
    assert _undo(client, g, added).json()["amount"] == 3


def test_delete_an_achieved_goal(client):
    g = client.post("/api/goals", json={"title": "Run", "steps": ["A"]}).json()
    a = _steps(client, g)["A"]
    label = client.post("/api/labels", json={"name": "sport", "color": "#fff"}).json()
    client.patch(f"/api/tasks/{a['id']}", json={"done": True, "label_ids": [label["id"]]})
    client.post("/api/tasks", json={"title": "sub", "parent_id": a["id"]})
    client.patch(f"/api/goals/{g['id']}", json={"status": "achieved"})
    assert client.delete(f"/api/goals/{g['id']}").status_code == 204
    assert client.get("/api/goals").json() == [] and client.get("/api/tasks").json() == []


def test_history_of_goals_from_before(client):
    from sqlmodel import Session, delete

    from app import db, goal_history
    from app.models import GoalEvent

    g = client.post("/api/goals", json={"title": "Run", "steps": ["A"]}).json()
    client.patch(f"/api/tasks/{_steps(client, g)['A']['id']}", json={"done": True})
    client.patch(f"/api/goals/{g['id']}", json={"status": "achieved"})
    with Session(db.engine) as s:
        s.exec(delete(GoalEvent))
        s.commit()
        goal_history.seed(s)
        goal_history.seed(s)
    h = _history(client, g)
    assert sorted(e["kind"] for e in h) == ["achieved", "created", "ticked"]
    assert _undo(client, g, next(e for e in h if e["kind"] == "achieved")).json()["status"] == "active"
    assert _undo(client, g, next(e for e in h if e["kind"] == "ticked")).json()["steps_done"] == 0


def test_history_is_private(client):
    g = client.post("/api/goals", json={"title": "Mine"}).json()
    client.post("/api/users", json={"username": "bob", "password": "bobpass1"})
    token = client.post("/api/login", json={"username": "bob", "password": "bobpass1"}).json()["token"]
    bob = {"Authorization": f"Bearer {token}"}
    assert client.get(f"/api/goals/{g['id']}/history", headers=bob).status_code == 404
    assert client.post(f"/api/goals/{g['id']}/reset", headers=bob).status_code == 404
