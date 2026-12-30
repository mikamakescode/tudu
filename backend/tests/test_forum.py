def _login(client, name):
    client.post("/api/users", json={"username": name, "password": f"{name}pass1"})
    token = client.post("/api/login", json={"username": name, "password": f"{name}pass1"}).json()["token"]
    return {"Authorization": f"Bearer {token}"}


def test_general_board_topics_and_replies(client):
    bob = _login(client, "bob")
    boards = client.get("/api/forum/boards").json()
    assert [b["name"] for b in boards] == ["General"] and boards[0]["is_default"] and boards[0]["can_manage"]
    general = boards[0]
    assert client.delete(f"/api/forum/boards/{general['id']}").status_code == 409

    t = client.post(f"/api/forum/boards/{general['id']}/topics", json={"title": " Christmas dinner ", "body": "Who brings what? 🎄"}, headers=bob).json()
    assert t["title"] == "Christmas dinner" and t["author"] == "bob" and t["replies"] == 0 and t["unread"] == 0
    assert t["excerpt"] == "Who brings what? 🎄" and t["can_edit"] and not t["can_moderate"]
    assert client.post(f"/api/forum/boards/{general['id']}/topics", json={"title": "x", "body": "  "}).status_code == 422

    # New to admin, not to Bob.
    assert client.get("/api/forum/boards").json()[0]["unread_topics"] == 1
    assert client.get("/api/forum/boards", headers=bob).json()[0]["unread_topics"] == 0
    seen = client.get(f"/api/forum/boards/{general['id']}/topics").json()[0]
    assert seen["unread"] == 1 and seen["can_moderate"]

    posts = client.get(f"/api/forum/topics/{t['id']}/posts").json()
    assert [p["body"] for p in posts] == ["Who brings what? 🎄"]
    r = client.post(f"/api/forum/topics/{t['id']}/posts", json={"body": "I'll bring the duck", "reply_to": posts[0]["id"]}).json()
    assert r["reply_to"]["author"] == "bob" and r["reply_to"]["body"] == "Who brings what? 🎄" and r["mine"]
    # Posting reads everything up to your post.
    assert client.get(f"/api/forum/topics/{t['id']}").json()["unread"] == 0
    bobs = client.get(f"/api/forum/topics/{t['id']}", headers=bob).json()
    assert bobs["unread"] == 1 and bobs["replies"] == 1 and bobs["last"]["author"] == "admin"
    # Bob started it, so the reply is news for him.
    assert [x["id"] for x in client.get("/api/forum/news", headers=bob).json()] == [t["id"]]
    client.post(f"/api/forum/topics/{t['id']}/read", json={"last_read_id": r["id"]}, headers=bob)
    assert client.get("/api/forum/news", headers=bob).json() == []

    new = client.get(f"/api/forum/topics/{t['id']}/posts", params={"after": posts[0]["id"]}).json()
    assert [p["body"] for p in new] == ["I'll bring the duck"]
    older = client.get(f"/api/forum/topics/{t['id']}/posts", params={"before": r["id"]}).json()
    assert [p["id"] for p in older] == [posts[0]["id"]]
    # Answering a post from another topic doesn't work.
    t2 = client.post(f"/api/forum/boards/{general['id']}/topics", json={"title": "Other", "body": "x"}).json()
    assert client.post(f"/api/forum/topics/{t2['id']}/posts", json={"body": "y", "reply_to": r["id"]}).status_code == 404


def test_moderation(client):
    bob = _login(client, "bob")
    carl = _login(client, "carl")
    b = client.post("/api/forum/boards", json={"name": "Garden", "icon": "🌻", "description": "Seeds and swaps"}, headers=bob).json()
    assert b["can_manage"] and b["description"] == "Seeds and swaps"
    assert client.patch(f"/api/forum/boards/{b['id']}", json={"name": "x"}, headers=carl).status_code == 403
    assert client.patch(f"/api/forum/boards/{b['id']}", json={"name": "Garden club"}, headers=bob).json()["name"] == "Garden club"

    t = client.post(f"/api/forum/boards/{b['id']}/topics", json={"title": "Seed swap", "body": "March?"}, headers=carl).json()
    first = client.get(f"/api/forum/topics/{t['id']}/posts").json()[0]
    # Carl can rename his topic but not pin it; Bob (the board's maker) can pin and lock.
    assert client.patch(f"/api/forum/topics/{t['id']}", json={"title": "Seed swap 2027"}, headers=carl).json()["title"] == "Seed swap 2027"
    assert client.patch(f"/api/forum/topics/{t['id']}", json={"pinned": True}, headers=carl).status_code == 403
    assert client.patch(f"/api/forum/topics/{t['id']}", json={"title": "x"}, headers=_login(client, "dora")).status_code == 403
    locked = client.patch(f"/api/forum/topics/{t['id']}", json={"pinned": True, "locked": True}, headers=bob).json()
    assert locked["pinned"] and locked["locked"]
    assert client.post(f"/api/forum/topics/{t['id']}/posts", json={"body": "hi"}, headers=carl).status_code == 409
    reply = client.post(f"/api/forum/topics/{t['id']}/posts", json={"body": "Moved to April"}, headers=bob).json()

    # Pinned first.
    client.post(f"/api/forum/boards/{b['id']}/topics", json={"title": "Newer", "body": "x"}, headers=carl)
    assert [x["title"] for x in client.get(f"/api/forum/boards/{b['id']}/topics").json()] == ["Seed swap 2027", "Newer"]

    # Own posts: edit; others' posts: only moderators delete.
    e = client.patch(f"/api/forum/topics/{t['id']}/posts/{first['id']}", json={"body": "March or April?"}, headers=carl).json()
    assert e["edited_at"] and e["body"] == "March or April?"
    assert client.patch(f"/api/forum/topics/{t['id']}/posts/{reply['id']}", json={"body": "x"}, headers=carl).status_code == 403
    assert client.delete(f"/api/forum/topics/{t['id']}/posts/{reply['id']}", headers=carl).status_code == 403
    changed = client.get(f"/api/forum/topics/{t['id']}/changes", params={"since": "2000-01-01T00:00:00Z"}).json()
    assert [x["body"] for x in changed] == ["March or April?"]
    # The quote of a deleted post shows it as deleted.
    q = client.post(f"/api/forum/topics/{t['id']}/posts", json={"body": "ok", "reply_to": reply["id"]}, headers=bob).json()
    client.delete(f"/api/forum/topics/{t['id']}/posts/{reply['id']}", headers=bob)
    posts = client.get(f"/api/forum/topics/{t['id']}/posts").json()
    assert posts[-1]["id"] == q["id"] and posts[-1]["reply_to"]["deleted"] and posts[-1]["reply_to"]["body"] == ""

    # Carl can't delete his topic once others answered; the board's maker can, and the board.
    assert client.delete(f"/api/forum/topics/{t['id']}", headers=carl).status_code == 409
    assert client.delete(f"/api/forum/topics/{t['id']}", headers=bob).status_code == 204
    assert client.get(f"/api/forum/topics/{t['id']}").status_code == 404
    assert client.delete(f"/api/forum/boards/{b['id']}", headers=carl).status_code == 403
    assert client.delete(f"/api/forum/boards/{b['id']}", headers=bob).status_code == 204
    assert [x["name"] for x in client.get("/api/forum/boards").json()] == ["General"]


def test_notifies_people_in_the_topic_and_deleted_account(client, monkeypatch):
    from app import push

    sent = []
    monkeypatch.setattr(push, "send_to", lambda session, uid, payload: sent.append((uid, payload())))
    bob = _login(client, "bob")
    _login(client, "carl")
    general = client.get("/api/forum/boards").json()[0]
    t = client.post(f"/api/forum/boards/{general['id']}/topics", json={"title": "Car pool", "body": "Anyone driving?"}, headers=bob).json()
    # A new topic reaches everyone who can see the board (not the person who wrote it).
    people = {p["username"]: p["id"] for p in client.get("/api/chat/people").json()}
    assert sorted(uid for uid, _ in sent) == sorted([people["admin"], people["carl"]])
    assert sent[0][1]["title"] == "New topic on General: “Car pool”" and sent[0][1]["body"] == "bob: Anyone driving?"
    sent.clear()
    # A reply reaches the people in the topic, not everyone.
    client.post(f"/api/forum/topics/{t['id']}/posts", json={"body": "Me, at 10"})
    assert len(sent) == 1 and sent[0][0] == people["bob"] and sent[0][1]["title"] == "admin in “Car pool”"
    assert sent[0][1]["url"] == f"#/boards/{general['id']}/{t['id']}"
    client.post(f"/api/forum/topics/{t['id']}/read", json={"muted": True}, headers=bob)
    client.post(f"/api/forum/topics/{t['id']}/posts", json={"body": "Or 11"})
    assert len(sent) == 1

    bob_id = next(p["id"] for p in client.get("/api/chat/people").json() if p["username"] == "bob")
    assert client.delete(f"/api/users/{bob_id}").status_code == 204
    posts = client.get(f"/api/forum/topics/{t['id']}/posts").json()
    assert posts[0]["author"] == "bob" and posts[0]["user_id"] is None
    assert client.get(f"/api/forum/topics/{t['id']}").json()["can_moderate"]


def test_private_board(client):
    bob = _login(client, "bob")
    carl = _login(client, "carl")
    people = {p["username"]: p["id"] for p in client.get("/api/chat/people").json()}
    b = client.post("/api/forum/boards", json={"name": "Gift secrets", "everyone": False, "member_ids": [people["carl"]]}, headers=bob).json()
    assert not b["everyone"] and {p["username"] for p in b["members"]} == {"bob", "carl"}
    # Admin isn't invited: can't see it, its topics or posts.
    assert [x["name"] for x in client.get("/api/forum/boards").json()] == ["General"]
    assert client.get(f"/api/forum/boards/{b['id']}/topics").status_code == 404
    t = client.post(f"/api/forum/boards/{b['id']}/topics", json={"title": "For mum", "body": "A scarf?"}, headers=carl).json()
    assert client.get(f"/api/forum/topics/{t['id']}/posts").status_code == 404
    assert client.post(f"/api/forum/topics/{t['id']}/posts", json={"body": "hi"}).status_code == 404
    assert "Gift secrets" in [x["name"] for x in client.get("/api/forum/boards", headers=carl).json()]

    # Invite admin, then take Carl out: his topic is gone from his news and his view.
    client.post(f"/api/forum/topics/{t['id']}/posts", json={"body": "Yes!"}, headers=bob)
    assert len(client.get("/api/forum/news", headers=carl).json()) == 1
    b = client.patch(f"/api/forum/boards/{b['id']}", json={"member_ids": [people["admin"]]}, headers=bob).json()
    assert {p["username"] for p in b["members"]} == {"admin", "bob"}
    assert client.get("/api/forum/news", headers=carl).json() == []
    assert client.get(f"/api/forum/topics/{t['id']}", headers=carl).status_code == 404
    assert client.get(f"/api/forum/topics/{t['id']}").status_code == 200
    # Can't move a topic to a board you can't see.
    assert client.patch(f"/api/forum/topics/{t['id']}", json={"board_id": 999}, headers=bob).status_code == 404

    # Open it to everyone; General can't be made private.
    assert client.patch(f"/api/forum/boards/{b['id']}", json={"everyone": True}, headers=bob).json()["members"] == []
    assert client.get(f"/api/forum/topics/{t['id']}", headers=carl).status_code == 200
    general = client.get("/api/forum/boards").json()[0]
    assert client.patch(f"/api/forum/boards/{general['id']}", json={"everyone": False}).status_code == 409
    # Made private without a list: just the maker.
    b = client.patch(f"/api/forum/boards/{b['id']}", json={"everyone": False}, headers=bob).json()
    assert [p["username"] for p in b["members"]] == ["bob"]


def test_notification_settings_follow_and_mentions(client, monkeypatch):
    from app import push

    sent = []
    monkeypatch.setattr(push, "send_to", lambda session, uid, payload: sent.append((uid, payload())))
    bob = _login(client, "bob")
    carl = _login(client, "carl")
    dina = _login(client, "dina")
    people = {p["username"]: p["id"] for p in client.get("/api/chat/people").json()}
    general = client.get("/api/forum/boards").json()[0]
    gid = general["id"]
    assert general["notify"] == "topics"

    # Carl only wants his own topics, Dina hears nothing, admin hears everything.
    assert client.put(f"/api/forum/boards/{gid}/notify", json={"level": "mine"}, headers=carl).json()["notify"] == "mine"
    client.put(f"/api/forum/boards/{gid}/notify", json={"level": "off"}, headers=dina)
    client.put(f"/api/forum/boards/{gid}/notify", json={"level": "all"})
    assert client.put(f"/api/forum/boards/{gid}/notify", json={"level": "loud"}).status_code == 422

    t = client.post(f"/api/forum/boards/{gid}/topics", json={"title": "Garden", "body": "Who waters?"}, headers=bob).json()
    assert [uid for uid, _ in sent] == [people["admin"]]
    # News: admin sees a new topic, Carl and Dina don't.
    assert [(x["id"], x["reason"]) for x in client.get("/api/forum/news").json()] == [(t["id"], "new_topic")]
    assert client.get("/api/forum/news", headers=carl).json() == []
    assert client.get("/api/forum/news", headers=dina).json() == []

    # Carl follows the topic without writing; a reply from Bob now reaches admin (all) and Carl (following).
    f = client.post(f"/api/forum/topics/{t['id']}/read", json={"following": True}, headers=carl).json()
    assert f["following"] and not f["muted"]
    sent.clear()
    client.post(f"/api/forum/topics/{t['id']}/posts", json={"body": "I can on Mondays"}, headers=bob)
    assert sorted(uid for uid, _ in sent) == sorted([people["admin"], people["carl"]])
    assert [x["reason"] for x in client.get("/api/forum/news", headers=carl).json()] == ["reply"]

    # An @mention reaches Dina although her board is off, and shows as a mention in her news.
    sent.clear()
    client.post(f"/api/forum/topics/{t['id']}/posts", json={"body": "@Dina could you do Fridays? (mail me@dina.dk)"}, headers=bob)
    dinas = [p for uid, p in sent if uid == people["dina"]]
    assert len(dinas) == 1 and dinas[0]["title"] == "bob mentioned you in “Garden”"
    assert [x["reason"] for x in client.get("/api/forum/news", headers=dina).json()] == ["mention"]
    # Read it and it's gone.
    last = client.get(f"/api/forum/topics/{t['id']}/posts", headers=dina).json()[-1]["id"]
    client.post(f"/api/forum/topics/{t['id']}/read", json={"last_read_id": last}, headers=dina)
    assert client.get("/api/forum/news", headers=dina).json() == []

    # Editing a post to add a mention tells only the newly mentioned person.
    mine = client.post(f"/api/forum/topics/{t['id']}/posts", json={"body": "Thanks all"}, headers=bob).json()
    sent.clear()
    client.patch(f"/api/forum/topics/{t['id']}/posts/{mine['id']}", json={"body": "Thanks all, esp. @carl"}, headers=bob)
    assert [uid for uid, _ in sent] == [people["carl"]]
    sent.clear()
    client.patch(f"/api/forum/topics/{t['id']}/posts/{mine['id']}", json={"body": "Thanks all, esp. @carl!"}, headers=bob)
    assert sent == []

    # Muting a topic stops following it; back to the default removes the setting.
    m = client.post(f"/api/forum/topics/{t['id']}/read", json={"muted": True}, headers=carl).json()
    assert m["muted"] and not m["following"]
    assert client.put(f"/api/forum/boards/{gid}/notify", json={"level": "topics"}, headers=carl).json()["notify"] == "topics"


def test_reactions(client):
    bob = _login(client, "bob")
    general = client.get("/api/forum/boards").json()[0]["id"]
    t = client.post(f"/api/forum/boards/{general}/topics", json={"title": "Dinner", "body": "Duck?"}).json()
    post = client.get(f"/api/forum/topics/{t['id']}/posts").json()[0]
    url = f"/api/forum/topics/{t['id']}/posts/{post['id']}/reactions"
    assert post["reactions"] == []

    r = client.put(url, json={"emoji": "👍"}, headers=bob).json()
    assert r["reactions"] == [{"emoji": "👍", "people": ["bob"], "mine": True}] and r["edited_at"] is None
    # Open topics hear about it, and also about one taken away.
    since = {"since": "2020-01-01T00:00:00Z"}
    assert client.get(f"/api/forum/topics/{t['id']}/changes", params=since).json()[0]["reactions"] == [{"emoji": "👍", "people": ["bob"], "mine": False}]
    client.put(url, json={"emoji": "👍", "on": False}, headers=bob)
    assert client.get(f"/api/forum/topics/{t['id']}/changes", params=since).json()[0]["reactions"] == []

    # A locked topic takes no replies, but still reactions.
    client.patch(f"/api/forum/topics/{t['id']}", json={"locked": True})
    assert client.put(url, json={"emoji": "my:goose"}, headers=bob).status_code == 200
    assert client.put(url, json={"emoji": "words"}, headers=bob).status_code == 422
    # A reaction is no reply: it's not news to anyone.
    assert client.get("/api/forum/news").json() == []

    for i in range(19):
        assert client.put(url, json={"emoji": chr(0x1F400 + i)}).status_code == 200
    assert client.put(url, json={"emoji": "🎉"}).status_code == 409
    assert client.put(url, json={"emoji": "my:goose"}).status_code == 200  # joining one is fine
    assert client.delete(f"/api/forum/topics/{t['id']}").status_code == 204


def test_reactions_private_board_and_deleted_post(client):
    bob = _login(client, "bob")
    b = client.post("/api/forum/boards", json={"name": "Secret", "everyone": False}, headers=bob).json()
    t = client.post(f"/api/forum/boards/{b['id']}/topics", json={"title": "Gift", "body": "A goose"}, headers=bob).json()
    p = client.post(f"/api/forum/topics/{t['id']}/posts", json={"body": "Or two"}, headers=bob).json()
    url = f"/api/forum/topics/{t['id']}/posts/{p['id']}/reactions"
    assert client.put(url, json={"emoji": "👍"}).status_code == 404
    assert client.put(url, json={"emoji": "👍"}, headers=bob).status_code == 200
    gone = client.delete(f"/api/forum/topics/{t['id']}/posts/{p['id']}", headers=bob).json()
    assert gone["deleted"] and gone["reactions"] == []
    assert client.put(url, json={"emoji": "👍"}, headers=bob).status_code == 404
    first = client.get(f"/api/forum/topics/{t['id']}/posts", headers=bob).json()[0]["id"]
    client.put(f"/api/forum/topics/{t['id']}/posts/{first}/reactions", json={"emoji": "👍"}, headers=bob)
    uid = next(u["id"] for u in client.get("/api/users").json() if u["username"] == "bob")
    assert client.delete(f"/api/users/{uid}").status_code in (200, 204)
