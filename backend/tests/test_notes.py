from app.notes import merge3


def _login(client, name):
    client.post("/api/users", json={"username": name, "password": name * 3})
    token = client.post("/api/login", json={"username": name, "password": name * 3}).json()["token"]
    return {"Authorization": f"Bearer {token}"}


def test_merge3():
    base = "Shopping\n- milk\n- eggs\n- bread"
    theirs = "Shopping\n- oat milk\n- eggs\n- bread"
    mine = "Shopping\n- milk\n- eggs\n- bread\n- butter"
    assert merge3(base, theirs, mine) == ("Shopping\n- oat milk\n- eggs\n- bread\n- butter", False)
    # Same line changed by both: both kept, theirs first, and it says so.
    text, clashed = merge3("a\nb\nc", "a\nB1\nc", "a\nB2\nc")
    assert clashed and text == "a\nB1\nB2\nc"
    # Both made the same change.
    assert merge3("a\nb", "a\nc", "a\nc") == ("a\nc", False)
    assert merge3("a", "a", "b") == ("b", False)
    # Both added at the end.
    text, clashed = merge3("x\n", "x\ny\n", "x\nz\n")
    assert text == "x\ny\nz\n" and clashed


def test_notes_crud_and_search(client):
    assert client.get("/api/notes").json() == []
    r = client.post("/api/notes", json={"title": " Ideas ", "body": "# Garden\n- [ ] Plant herbs", "uid": "phone-1", "notebook": "Home"})
    assert r.status_code == 201, r.text
    n = r.json()
    assert n["title"] == "Ideas" and n["mine"] and n["can_edit"] and n["version"] == 1 and n["owner"] == "admin"
    # The phone sending it again doesn't make a second note.
    assert client.post("/api/notes", json={"title": "Ideas", "uid": "phone-1"}).json()["id"] == n["id"]
    client.post("/api/notes", json={"title": "Recipes", "body": "Bread: flour, water"})
    assert len(client.get("/api/notes").json()) == 2
    assert [x["title"] for x in client.get("/api/notes", params={"q": "HERBS garden"}).json()] == ["Ideas"]

    r = client.patch(f"/api/notes/{n['id']}", json={"body": "# Garden\n- [x] Plant herbs", "base_version": 1, "pinned": True})
    assert r.json()["version"] == 2 and r.json()["pinned"] and r.json()["merge"] == ""
    # Only filing changes: the version stays.
    assert client.patch(f"/api/notes/{n['id']}", json={"icon": "🌱"}).json()["version"] == 2

    # Projects: own ones only; 0 takes it off.
    p = client.post("/api/projects", json={"name": "Garden"}).json()
    assert client.patch(f"/api/notes/{n['id']}", json={"project_id": p["id"]}).json()["project_id"] == p["id"]
    assert client.patch(f"/api/notes/{n['id']}", json={"project_id": 0}).json()["project_id"] is None
    assert client.patch(f"/api/notes/{n['id']}", json={"project_id": 999}).status_code == 422

    hist = client.get(f"/api/notes/{n['id']}/history").json()
    assert [h["version"] for h in hist] == [2, 1] and hist[1]["body"].endswith("[ ] Plant herbs")

    # Trash, restore, delete for good.
    assert client.delete(f"/api/notes/{n['id']}").status_code == 204
    assert [x["title"] for x in client.get("/api/notes").json()] == ["Recipes"]
    assert [x["title"] for x in client.get("/api/notes", params={"trash": True}).json()] == ["Ideas"]
    assert client.post(f"/api/notes/{n['id']}/restore").json()["trashed"] is False
    assert client.delete(f"/api/notes/{n['id']}", params={"forever": True}).status_code == 204
    assert client.get(f"/api/notes/{n['id']}").status_code == 404


def test_two_people_writing_at_once_are_merged(client):
    kim = _login(client, "kim")
    n = client.post("/api/notes", json={"title": "Trip", "body": "Packing\n- tent\n- stove"}).json()
    people = {p["username"]: p["id"] for p in client.get("/api/chat/people").json()}
    r = client.put(f"/api/notes/{n['id']}/shares", json=[{"user_id": people["kim"], "can_edit": True}])
    assert r.json()["shares"] == [{"user_id": people["kim"], "username": "kim", "can_edit": True}]

    seen = client.get("/api/notes", headers=kim).json()
    assert len(seen) == 1 and not seen[0]["mine"] and seen[0]["can_edit"] and seen[0]["owner"] == "admin"

    # Both start from version 1.
    a = client.patch(f"/api/notes/{n['id']}", json={"body": "Packing\n- tent\n- stove\n- matches", "base_version": 1})
    assert a.json()["version"] == 2
    b = client.patch(f"/api/notes/{n['id']}", headers=kim, json={"body": "Packing\n- big tent\n- stove", "base_version": 1})
    assert b.json()["merge"] == "merged" and b.json()["merged_with"] == "admin"
    assert b.json()["body"] == "Packing\n- big tent\n- stove\n- matches"
    assert b.json()["version"] == 3 and b.json()["updated_by"] == "kim"
    # Catching up with one's own earlier save isn't reported as a merge.
    c = client.patch(f"/api/notes/{n['id']}", headers=kim, json={"body": b.json()["body"] + "\n- rope", "base_version": 2})
    assert c.json()["merge"] == "" and c.json()["body"].endswith("- matches\n- rope")
    # Kim can't refile the owner's note.
    assert client.patch(f"/api/notes/{n['id']}", headers=kim, json={"pinned": True}).json()["pinned"] is False


def test_notes_are_private_unless_shared(client):
    kim = _login(client, "kim")
    n = client.post("/api/notes", json={"title": "Secret", "body": "Only me"}).json()
    assert client.get("/api/notes", headers=kim).json() == []
    assert client.get(f"/api/notes/{n['id']}", headers=kim).status_code == 404
    assert client.patch(f"/api/notes/{n['id']}", headers=kim, json={"body": "x"}).status_code == 404

    people = {p["username"]: p["id"] for p in client.get("/api/chat/people").json()}
    client.put(f"/api/notes/{n['id']}/shares", json=[{"user_id": people["kim"], "can_edit": False}])
    assert client.get(f"/api/notes/{n['id']}", headers=kim).json()["can_edit"] is False
    assert client.patch(f"/api/notes/{n['id']}", headers=kim, json={"body": "x"}).status_code == 403
    assert client.put(f"/api/notes/{n['id']}/shares", headers=kim, json=[]).status_code == 404
    # Kim takes it off their list; the note itself stays.
    assert client.delete(f"/api/notes/{n['id']}", headers=kim).status_code == 204
    assert client.get("/api/notes", headers=kim).json() == []
    assert client.get(f"/api/notes/{n['id']}").json()["shares"] == []

    # A trashed note is hidden from the people it's shared with.
    client.put(f"/api/notes/{n['id']}/shares", json=[{"user_id": people["kim"], "can_edit": True}])
    client.delete(f"/api/notes/{n['id']}")
    assert client.get("/api/notes", headers=kim).json() == []

    # Deleting Kim's account takes their notes and shares with it.
    client.post("/api/notes", headers=kim, json={"title": "Kim's"})
    client.post(f"/api/notes/{n['id']}/restore")
    assert client.delete(f"/api/users/{people['kim']}").status_code == 204
    assert client.get(f"/api/notes/{n['id']}").json()["shares"] == []


def test_notes_over_mcp(client):
    from .test_api_keys import _call, _key

    key = _key(client)["key"]
    out = _call(client, key, "write_note", title="Books", text="- Dune")["structuredContent"]
    assert out["title"] == "Books" and out["mine"]
    out = _call(client, key, "write_note", id=out["id"], text="- Emma")["structuredContent"]
    assert out["body"] == "- Dune\n\n- Emma"
    res = _call(client, key, "read_notes", search="emma")["structuredContent"]
    assert [n["title"] for n in res["notes"]] == ["Books"]


def test_hidden_contents(client):
    n = client.post("/api/notes", json={"title": "Gifts", "body": "A scarf"}).json()
    assert n["hidden"] is False
    n = client.patch(f"/api/notes/{n['id']}", json={"hidden": True}).json()
    # Hiding isn't an edit of the text, and the text is still there to show.
    assert n["hidden"] and n["version"] == 1 and n["body"] == "A scarf"

    # Someone it's shared with gets it covered too, but only the owner decides.
    kim = _login(client, "kim")
    people = {p["username"]: p["id"] for p in client.get("/api/chat/people").json()}
    client.put(f"/api/notes/{n['id']}/shares", json=[{"user_id": people["kim"], "can_edit": True}])
    assert client.patch(f"/api/notes/{n['id']}", headers=kim, json={"hidden": False}).json()["hidden"] is True
    assert client.patch(f"/api/notes/{n['id']}", json={"hidden": False}).json()["hidden"] is False


def test_mcp_leaves_hidden_text_out_of_lists(client):
    from .test_api_keys import _call, _key

    key = _key(client)["key"]
    n = client.post("/api/notes", json={"title": "Gifts", "body": "A scarf", "hidden": True}).json()
    listed = _call(client, key, "read_notes")["structuredContent"]["notes"][0]
    assert listed["hidden"] and "body" not in listed
    assert _call(client, key, "read_notes", id=n["id"])["structuredContent"]["body"] == "A scarf"


def test_typing_on_while_a_save_is_on_its_way(client):
    """The next save still names the old version; it continues the first one, it doesn't clash with it."""
    n = client.post("/api/notes", json={"title": "List", "body": "Shopping"}).json()
    url = f"/api/notes/{n['id']}"
    for text in ("Shopping\nmilk", "Shopping\nmilk and bread", "Shopping\nmilk and bread\njam"):
        r = client.patch(url, json={"body": text, "base_version": 1, "writer": "w1"}).json()
        assert r["body"] == text
    # Sent again because the answer got lost, then typed on.
    assert client.patch(url, json={"body": text, "base_version": 1, "writer": "w1"}).json()["version"] == r["version"]
    assert client.patch(url, json={"body": "Shopping", "base_version": 1, "writer": "w1"}).json()["body"] == "Shopping"


def test_typing_on_with_someone_else_in_the_note(client):
    kim = _login(client, "kim")
    n = client.post("/api/notes", json={"title": "Trip", "body": "Packing\n- tent\n- stove"}).json()
    url = f"/api/notes/{n['id']}"
    people = {p["username"]: p["id"] for p in client.get("/api/chat/people").json()}
    client.put(f"{url}/shares", json=[{"user_id": people["kim"], "can_edit": True}])
    client.patch(url, headers=kim, json={"body": "Packing\n- big tent\n- stove", "base_version": 1, "writer": "k"})
    # Two saves from version 1: Kim's line stays, and the line being typed is there once.
    client.patch(url, json={"body": "Packing\n- tent\n- stove\n- ro", "base_version": 1, "writer": "w1"})
    # Only the title: the text it was typed on is still remembered.
    client.patch(url, json={"title": "Camping", "base_version": 1, "writer": "w1"})
    r = client.patch(url, json={"title": "Camping", "body": "Packing\n- tent\n- stove\n- rope", "base_version": 1, "writer": "w1"}).json()
    assert r["body"] == "Packing\n- big tent\n- stove\n- rope" and r["title"] == "Camping"
    # A real clash still keeps both.
    r = client.patch(url, headers=kim, json={"body": "Packing\n- tiny tent\n- stove", "base_version": 1, "writer": "k2"}).json()
    assert r["merge"] == "conflict" and "- big tent\n- tiny tent" in r["body"]


def test_new_note_sent_twice_keeps_what_was_added(client):
    first = client.post("/api/notes", json={"uid": "u1", "title": "A", "body": "one", "writer": "w"}).json()
    again = client.post("/api/notes", json={"uid": "u1", "title": "A", "body": "one two", "writer": "w"}).json()
    assert again["id"] == first["id"] and again["body"] == "one two"
    more = client.patch(f"/api/notes/{first['id']}", json={"body": "one two three", "base_version": 1, "writer": "w"}).json()
    assert more["body"] == "one two three"
