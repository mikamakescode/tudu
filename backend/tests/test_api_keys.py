from datetime import date, timedelta


def _key(client, name="My assistant"):
    r = client.post("/api/me/api-keys", json={"name": name})
    assert r.status_code == 201, r.text
    return r.json()


def _as(client, key):
    return {"Authorization": f"Bearer {key}"}


def test_api_key_works_like_login(client):
    made = _key(client)
    assert made["key"].startswith("tudu_")
    h = _as(client, made["key"])
    r = client.post("/api/tasks", json={"title": "From the assistant"}, headers=h)
    assert r.status_code == 201
    assert [t["title"] for t in client.get("/api/tasks").json()] == ["From the assistant"]
    keys = client.get("/api/me/api-keys").json()
    assert [k["name"] for k in keys] == ["My assistant"]
    assert "key" not in keys[0]


def test_api_key_can_be_revoked(client):
    made = _key(client)
    h = _as(client, made["key"])
    assert client.delete(f"/api/me/api-keys/{made['id']}").status_code == 204
    assert client.get("/api/tasks", headers=h).status_code == 401
    assert client.get("/api/me/api-keys").json() == []


def test_key_hash_is_not_a_login(client):
    made = _key(client)
    # The stored hash (whose start is the public id) can't be used as a token.
    from app.auth import hash_key

    assert client.get("/api/tasks", headers=_as(client, hash_key(made["key"]))).status_code == 401
    assert client.get("/api/tasks", headers=_as(client, "tudu_wrong")).status_code == 401


def test_api_key_cannot_manage_account(client):
    h = _as(client, _key(client)["key"])
    assert client.post("/api/me/api-keys", json={"name": "x"}, headers=h).status_code == 403
    assert client.get("/api/me/api-keys", headers=h).status_code == 403
    assert client.get("/api/users", headers=h).status_code == 403
    r = client.post("/api/me/password", json={"current_password": "secret", "new_password": "secret2"}, headers=h)
    assert r.status_code == 403


def test_password_change_keeps_api_keys(client):
    h = _as(client, _key(client)["key"])
    r = client.post("/api/me/password", json={"current_password": "secret", "new_password": "secret2"})
    assert r.status_code == 204
    assert client.get("/api/tasks", headers=h).status_code == 200


def _rpc(client, key, method, params=None, msg_id=1, url="/mcp"):
    body = {"jsonrpc": "2.0", "id": msg_id, "method": method}
    if params is not None:
        body["params"] = params
    headers = _as(client, key) if key else {}
    return client.post(url, json=body, headers=headers)


def _call(client, key, tool, **args):
    r = _rpc(client, key, "tools/call", {"name": tool, "arguments": args})
    assert r.status_code == 200, r.text
    return r.json()["result"]


def test_mcp_needs_a_key(client):
    client.headers.pop("Authorization")
    assert _rpc(client, None, "tools/list").status_code == 401


def test_mcp_handshake_and_tools(client):
    key = _key(client)["key"]
    r = _rpc(client, key, "initialize", {"protocolVersion": "2025-06-18", "capabilities": {}, "clientInfo": {"name": "t", "version": "1"}})
    res = r.json()["result"]
    assert res["protocolVersion"] == "2025-06-18"
    assert "tools" in res["capabilities"]
    note = client.post("/mcp", json={"jsonrpc": "2.0", "method": "notifications/initialized"}, headers=_as(client, key))
    assert note.status_code == 202
    names = {t["name"] for t in _rpc(client, key, "tools/list").json()["result"]["tools"]}
    assert {"list_tasks", "create_task", "update_task", "complete_task", "list_projects"} <= names
    assert _rpc(client, key, "nope").json()["error"]["code"] == -32601


def test_mcp_key_in_address(client):
    key = _key(client)["key"]
    client.headers.pop("Authorization")
    assert _rpc(client, None, "ping", url=f"/mcp?key={key}").json()["result"] == {}


def test_mcp_task_flow(client):
    key = _key(client)["key"]
    today = date(2026, 12, 9)
    _call(client, key, "create_project", name="Home")
    made = _call(client, key, "create_task", title="Buy milk", due_date=today.isoformat(), project="home",
                 priority="high", labels=["errands"])["structuredContent"]
    assert made["project"] == "Home" and made["priority"] == "high" and made["labels"] == ["errands"]
    _call(client, key, "create_task", title="Someday")
    _call(client, key, "create_task", title="Later", due_date=(today + timedelta(days=3)).isoformat())

    todays = _call(client, key, "list_tasks", view="today", today=today.isoformat())["structuredContent"]
    assert [t["title"] for t in todays["tasks"]] == ["Buy milk"]
    inbox = _call(client, key, "list_tasks", view="inbox")["structuredContent"]
    assert [t["title"] for t in inbox["tasks"]] == ["Someday"]
    soon = _call(client, key, "list_tasks", view="upcoming", today=today.isoformat())["structuredContent"]
    assert {t["title"] for t in soon["tasks"]} == {"Buy milk", "Later"}
    found = _call(client, key, "list_tasks", view="all", search="milk")["structuredContent"]
    assert found["count"] == 1

    done = _call(client, key, "complete_task", task_id=made["id"])["structuredContent"]
    assert done["done"] is True
    moved = _call(client, key, "update_task", task_id=made["id"], due_date=None, project=None)["structuredContent"]
    assert "due_date" not in moved and "project" not in moved

    projects = _call(client, key, "list_projects")
    assert "Home" in projects["content"][0]["text"]
    assert _call(client, key, "delete_task", task_id=made["id"])["structuredContent"]["deleted"]


def test_mcp_errors_are_tool_results(client):
    key = _key(client)["key"]
    res = _call(client, key, "get_task", task_id=999)
    assert res["isError"] and "not found" in res["content"][0]["text"]
    res = _call(client, key, "create_task", title="x", project="Nope")
    assert res["isError"]
    res = _call(client, key, "create_task", title="x", due_time="25:00")
    assert res["isError"]
    res = _call(client, key, "list_calendar_events", start="2026-12-01", end="2026-12-31")
    assert res["isError"] and "calendar" in res["content"][0]["text"].lower()
    assert _rpc(client, key, "tools/call", {"name": "nope"}).json()["error"]["code"] == -32602


def test_mcp_repeating_task(client):
    key = _key(client)["key"]
    t = _call(client, key, "create_task", title="Water plants", due_date="2026-12-09", recurrence="weekly")["structuredContent"]
    _call(client, key, "complete_task", task_id=t["id"], today="2026-12-09")
    open_ = _call(client, key, "list_tasks", view="all")["structuredContent"]["tasks"]
    assert [x["due_date"] for x in open_] == ["2026-12-16"]
