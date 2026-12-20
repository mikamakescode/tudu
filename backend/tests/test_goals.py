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
