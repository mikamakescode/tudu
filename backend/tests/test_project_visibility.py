from .test_api_keys import _call, _key


def _inbox(client):
    return {t["title"] for t in client.get("/api/tasks", params={"inbox": True}).json()}


def test_project_tasks_show_where_chosen(client):
    p = client.post("/api/projects", json={"name": "House"}).json()
    assert p["show_tasks"] == "dated"
    client.post("/api/tasks", json={"title": "Paint", "project_id": p["id"]})
    client.post("/api/tasks", json={"title": "Loose"})
    assert _inbox(client) == {"Loose"}

    r = client.patch(f"/api/projects/{p['id']}", json={"show_tasks": "everywhere"})
    assert r.json()["show_tasks"] == "everywhere"
    assert _inbox(client) == {"Loose", "Paint"}

    client.patch(f"/api/projects/{p['id']}", json={"show_tasks": "project"})
    assert _inbox(client) == {"Loose"}
    # The project itself still lists everything.
    assert len(client.get("/api/tasks", params={"project_id": p["id"]}).json()) == 1

    assert client.patch(f"/api/projects/{p['id']}", json={"show_tasks": "nowhere"}).status_code == 422
    assert client.post("/api/projects", json={"name": "X", "show_tasks": "nope"}).status_code == 422


def test_assistant_follows_the_choice(client):
    key = _key(client)["key"]
    day = "2026-12-09"
    hidden = client.post("/api/projects", json={"name": "Work", "show_tasks": "project"}).json()
    client.post("/api/tasks", json={"title": "Report", "project_id": hidden["id"], "due_date": day})
    client.post("/api/tasks", json={"title": "Milk", "due_date": day})
    todays = _call(client, key, "list_tasks", view="today", today=day)["structuredContent"]
    assert [t["title"] for t in todays["tasks"]] == ["Milk"]
    mine = _call(client, key, "list_tasks", view="project", project="Work")["structuredContent"]
    assert [t["title"] for t in mine["tasks"]] == ["Report"]
