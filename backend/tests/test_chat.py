def _login(client, name):
    client.post("/api/users", json={"username": name, "password": f"{name}pass1"})
    token = client.post("/api/login", json={"username": name, "password": f"{name}pass1"}).json()["token"]
    return {"Authorization": f"Bearer {token}"}


def test_everyone_room(client):
    bob = _login(client, "bob")
    rooms = client.get("/api/chat/rooms").json()
    assert [r["name"] for r in rooms] == ["Everyone"]
    room = rooms[0]
    assert room["everyone"] and room["is_default"] and {p["username"] for p in room["members"]} == {"admin", "bob"}

    m = client.post(f"/api/chat/rooms/{room['id']}/messages", json={"body": "  Hej alle 🎄 "}).json()
    assert m["body"] == "Hej alle 🎄" and m["author"] == "admin" and m["mine"]
    # Your own message isn't unread to you; it is to Bob.
    assert client.get("/api/chat/rooms").json()[0]["unread"] == 0
    bobs = client.get("/api/chat/rooms", headers=bob).json()[0]
    assert bobs["unread"] == 1 and bobs["last_message"]["body"] == "Hej alle 🎄" and not bobs["last_message"]["mine"]

    msgs = client.get(f"/api/chat/rooms/{room['id']}/messages", headers=bob).json()
    assert [x["body"] for x in msgs] == ["Hej alle 🎄"]
    r = client.post(f"/api/chat/rooms/{room['id']}/read", json={"last_read_id": msgs[-1]["id"]}, headers=bob).json()
    assert r["unread"] == 0

    # New messages since the last one seen.
    client.post(f"/api/chat/rooms/{room['id']}/messages", json={"body": "Second"}, headers=bob)
    new = client.get(f"/api/chat/rooms/{room['id']}/messages", params={"after": m["id"]}).json()
    assert [x["body"] for x in new] == ["Second"] and new[0]["author"] == "bob"

    # Accounts made later are in it too, and the Everyone room stays.
    carl = _login(client, "carl")
    assert client.get("/api/chat/rooms", headers=carl).json()[0]["unread"] == 2
    assert client.delete(f"/api/chat/rooms/{room['id']}").status_code == 409
    assert client.post(f"/api/chat/rooms/{room['id']}/leave", headers=bob).status_code == 409
    assert client.post(f"/api/chat/rooms/{room['id']}/messages", json={"body": "   "}).status_code == 422


def test_private_room(client):
    bob = _login(client, "bob")
    carl = _login(client, "carl")
    people = {p["username"]: p["id"] for p in client.get("/api/chat/people", headers=bob).json()}
    assert set(people) == {"admin", "bob", "carl"}

    r = client.post("/api/chat/rooms", json={"name": "Jul", "icon": "🎁", "member_ids": [people["carl"]]}, headers=bob).json()
    assert {p["username"] for p in r["members"]} == {"bob", "carl"} and r["can_manage"]
    # Admin isn't in it and can't see it.
    assert [x["name"] for x in client.get("/api/chat/rooms").json()] == ["Everyone"]
    assert client.get(f"/api/chat/rooms/{r['id']}/messages").status_code == 404
    assert "Jul" in [x["name"] for x in client.get("/api/chat/rooms", headers=carl).json()]

    # Only the maker changes it; the maker always stays in.
    assert client.patch(f"/api/chat/rooms/{r['id']}", json={"name": "x"}, headers=carl).status_code == 403
    r = client.patch(f"/api/chat/rooms/{r['id']}", json={"member_ids": [people["admin"]]}, headers=bob).json()
    assert {p["username"] for p in r["members"]} == {"admin", "bob"}
    assert client.get(f"/api/chat/rooms/{r['id']}", headers=carl).status_code == 404

    m = client.post(f"/api/chat/rooms/{r['id']}/messages", json={"body": "Gift ideas?"}, headers=bob).json()
    assert client.patch(f"/api/chat/rooms/{r['id']}/messages/{m['id']}", json={"body": "x"}).status_code == 403
    e = client.patch(f"/api/chat/rooms/{r['id']}/messages/{m['id']}", json={"body": "Gift ideas!"}, headers=bob).json()
    assert e["body"] == "Gift ideas!" and e["edited_at"]
    changed = client.get(f"/api/chat/rooms/{r['id']}/changes", params={"since": "2000-01-01T00:00:00Z"}).json()
    assert [x["body"] for x in changed] == ["Gift ideas!"]
    # Admins can remove anyone's message; it stays as deleted.
    d = client.delete(f"/api/chat/rooms/{r['id']}/messages/{m['id']}").json()
    assert d["deleted"] and d["body"] == ""
    assert client.get(f"/api/chat/rooms/{r['id']}/messages").json()[0]["deleted"]

    # Mute, leave, delete.
    assert client.post(f"/api/chat/rooms/{r['id']}/read", json={"muted": True}).json()["muted"]
    assert client.post(f"/api/chat/rooms/{r['id']}/leave").status_code == 204
    assert client.get(f"/api/chat/rooms/{r['id']}").status_code == 404
    assert client.delete(f"/api/chat/rooms/{r['id']}", headers=carl).status_code == 404
    assert client.delete(f"/api/chat/rooms/{r['id']}", headers=bob).status_code == 204


def test_room_for_everyone_and_deleted_account(client):
    bob = _login(client, "bob")
    r = client.post("/api/chat/rooms", json={"name": "Family", "everyone": True}, headers=bob).json()
    assert len(r["members"]) == 2
    client.post(f"/api/chat/rooms/{r['id']}/messages", json={"body": "Hi from Bob"}, headers=bob)
    bob_id = next(p["id"] for p in client.get("/api/chat/people").json() if p["username"] == "bob")
    assert client.delete(f"/api/users/{bob_id}").status_code == 204
    rooms = {x["name"]: x for x in client.get("/api/chat/rooms").json()}
    # Bob's words stay, with his name; his room stays too, and an admin can manage it.
    assert rooms["Family"]["unread"] == 1 and rooms["Family"]["can_manage"]
    msgs = client.get(f"/api/chat/rooms/{r['id']}/messages").json()
    assert msgs[0]["author"] == "bob" and msgs[0]["user_id"] is None
    # Making it a room for some starts from everyone who's here.
    r = client.patch(f"/api/chat/rooms/{r['id']}", json={"everyone": False}).json()
    assert [p["username"] for p in r["members"]] == ["admin"]


def test_notifies_others(client, monkeypatch):
    from app import push

    sent = []
    monkeypatch.setattr(push, "send_to", lambda session, uid, payload: sent.append((uid, payload())))
    bob = _login(client, "bob")
    room = client.get("/api/chat/rooms").json()[0]
    client.post(f"/api/chat/rooms/{room['id']}/messages", json={"body": "Dinner at 6"}, headers=bob)
    assert len(sent) == 1 and sent[0][1]["title"] == "bob" and sent[0][1]["body"] == "Dinner at 6"
    assert sent[0][1]["url"] == f"#/chat/{room['id']}"
    client.post(f"/api/chat/rooms/{room['id']}/read", json={"muted": True})
    client.post(f"/api/chat/rooms/{room['id']}/messages", json={"body": "Or 7"}, headers=bob)
    assert len(sent) == 1
    # An @mention comes through a muted room, and the room says so.
    client.post(f"/api/chat/rooms/{room['id']}/messages", json={"body": "@admin you there?"}, headers=bob)
    assert len(sent) == 2 and sent[1][1]["title"] == "bob mentioned you"
    assert client.get("/api/chat/rooms").json()[0]["mentioned"]
    # Not a mention: a longer name, or an email address.
    client.post(f"/api/chat/rooms/{room['id']}/messages", json={"body": "@administrator or me@admin"}, headers=bob)
    assert len(sent) == 2


def test_reactions(client):
    bob = _login(client, "bob")
    room = client.get("/api/chat/rooms").json()[0]["id"]
    m = client.post(f"/api/chat/rooms/{room}/messages", json={"body": "Cake at three"}).json()
    assert m["reactions"] == []
    url = f"/api/chat/rooms/{room}/messages/{m['id']}/reactions"

    # Bob reacts to someone else's message; the same emoji written slightly differently counts together.
    r = client.put(url, json={"emoji": "❤️"}, headers=bob).json()
    assert r["reactions"] == [{"emoji": "❤️", "people": ["bob"], "mine": True}] and r["edited_at"] is None
    client.put(url, json={"emoji": "❤"})
    r = client.put(url, json={"emoji": "my:goose"}).json()
    assert r["reactions"] == [
        {"emoji": "❤️", "people": ["bob", "admin"], "mine": True}, {"emoji": "my:goose", "people": ["admin"], "mine": True},
    ]
    # Twice is the same as once, and open rooms hear about it.
    assert client.put(url, json={"emoji": "my:goose"}).json()["reactions"] == r["reactions"]
    changed = client.get(f"/api/chat/rooms/{room}/changes", params={"since": "2020-01-01T00:00:00Z"}, headers=bob).json()
    assert [(x["emoji"], x["mine"]) for x in changed[0]["reactions"]] == [("❤️", True), ("my:goose", False)]
    # Reactions aren't unread messages.
    client.post(f"/api/chat/rooms/{room}/read", json={"last_read_id": m["id"]}, headers=bob)
    client.put(url, json={"emoji": "🎉"})
    assert client.get("/api/chat/rooms", headers=bob).json()[0]["unread"] == 0

    r = client.put(url, json={"emoji": "❤️", "on": False}).json()
    assert r["reactions"][0] == {"emoji": "❤️", "people": ["bob"], "mine": False}
    # An edit keeps them.
    e = client.patch(f"/api/chat/rooms/{room}/messages/{m['id']}", json={"body": "Cake at four"}).json()
    assert len(e["reactions"]) == 3

    for ok in ("ℹ️", "1️⃣", "🏴󠁧󠁢󠁳󠁣󠁴󠁿", "👩🏽‍🚀", "©️"):
        assert client.put(url, json={"emoji": ok}).status_code == 200, ok
    for bad in ("hello", "my:Not ok", "7", "", "👍 yes", "é"):
        assert client.put(url, json={"emoji": bad}).status_code == 422, bad

    # Deleting an account takes its reactions along; deleting a message all of them.
    uid = next(p["id"] for p in client.get("/api/chat/people").json() if p["username"] == "bob")
    assert client.delete(f"/api/users/{uid}").status_code in (200, 204)
    msgs = client.get(f"/api/chat/rooms/{room}/messages").json()
    assert all("bob" not in x["people"] for x in msgs[0]["reactions"])
    assert client.delete(f"/api/chat/rooms/{room}/messages/{m['id']}").json()["reactions"] == []
    assert client.put(url, json={"emoji": "👍"}).status_code == 404


def test_reactions_private_room(client):
    bob = _login(client, "bob")
    r = client.post("/api/chat/rooms", json={"name": "Mine"}, headers=bob).json()
    m = client.post(f"/api/chat/rooms/{r['id']}/messages", json={"body": "Secret"}, headers=bob).json()
    url = f"/api/chat/rooms/{r['id']}/messages/{m['id']}/reactions"
    assert client.put(url, json={"emoji": "👍"}).status_code == 404
    assert client.put(url, json={"emoji": "👍"}, headers=bob).status_code == 200
    # A message can't be reached through another room.
    other = client.get("/api/chat/rooms").json()[0]["id"]
    assert client.put(f"/api/chat/rooms/{other}/messages/{m['id']}/reactions", json={"emoji": "👍"}).status_code == 404
    assert client.delete(f"/api/chat/rooms/{r['id']}", headers=bob).status_code == 204
