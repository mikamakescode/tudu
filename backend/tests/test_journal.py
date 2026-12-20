from .test_api_keys import _call, _key


def test_journal_pages(client):
    assert client.get("/api/journal").json() == []
    assert client.get("/api/journal/2026-12-20").status_code == 404

    r = client.put("/api/journal/2026-12-20", json={"mood": "🙂", "text": "Walked by the sea.\nCold but lovely."})
    assert r.status_code == 200, r.text
    page = r.json()
    assert page["day"] == "2026-12-20" and page["mood"] == "🙂" and page["updated_at"].endswith("Z")

    # PUT is "the page as it is now": a second write replaces, it doesn't add a page.
    client.put("/api/journal/2026-12-20", json={"mood": "my:fox", "text": "Walked by the sea."})
    client.put("/api/journal/2025-12-20", json={"text": "A year ago: baked cookies."})
    pages = client.get("/api/journal").json()
    assert [p["day"] for p in pages] == ["2026-12-20", "2025-12-20"]
    assert pages[0]["mood"] == "my:fox"

    assert [p["day"] for p in client.get("/api/journal", params={"q": "SEA walked"}).json()] == ["2026-12-20"]
    assert client.get("/api/journal", params={"q": "sea cookies"}).json() == []
    assert [p["day"] for p in client.get("/api/journal", params={"end": "2026-01-01"}).json()] == ["2025-12-20"]

    # An empty page is removed.
    r = client.put("/api/journal/2025-12-20", json={"mood": " ", "text": "  \n"})
    assert r.status_code == 200 and r.json() is None
    assert client.delete("/api/journal/2026-12-20").status_code == 204
    assert client.get("/api/journal").json() == []
    assert client.put("/api/journal/not-a-day", json={"text": "x"}).status_code == 422


def test_journal_is_private(client):
    client.put("/api/journal/2026-12-20", json={"text": "Secret"})
    client.post("/api/users", json={"username": "kim", "password": "kimkimkim"})
    token = client.post("/api/login", json={"username": "kim", "password": "kimkimkim"}).json()["token"]
    other = {"Authorization": f"Bearer {token}"}
    assert client.get("/api/journal", headers=other).json() == []
    assert client.get("/api/journal/2026-12-20", headers=other).status_code == 404
    # Deleting an account takes its journal (and goals) with it.
    client.put("/api/journal/2026-12-21", json={"text": "Kim's page"}, headers=other)
    client.post("/api/goals", json={"title": "Kim's goal", "kind": "number", "target": 3}, headers=other)
    kim = next(u for u in client.get("/api/users").json() if u["username"] == "kim")
    assert client.delete(f"/api/users/{kim['id']}").status_code == 204
    assert [p["day"] for p in client.get("/api/journal").json()] == ["2026-12-20"]


def test_journal_mcp(client):
    key = _key(client)["key"]
    out = _call(client, key, "write_journal", text="Morning: coffee.", mood="😄", today="2026-12-20")["structuredContent"]
    assert out == {"day": "2026-12-20", "mood": "😄", "text": "Morning: coffee."}
    out = _call(client, key, "write_journal", day="2026-12-20", text="Evening: a film.")["structuredContent"]
    assert out["text"] == "Morning: coffee.\n\nEvening: a film." and out["mood"] == "😄"
    res = _call(client, key, "read_journal", search="film")["structuredContent"]
    assert [p["day"] for p in res["pages"]] == ["2026-12-20"]
    assert _call(client, key, "read_journal", day="2026-12-19")["structuredContent"] == {"pages": []}
