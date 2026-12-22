def _party(client, **extra):
    r = client.post("/api/gatherings", json={"title": "Birthday", "start_date": "2027-02-06", **extra})
    assert r.status_code == 201, r.text
    return r.json()


def _bob(client):
    client.post("/api/users", json={"username": "bob", "password": "bobpass1"})
    token = client.post("/api/login", json={"username": "bob", "password": "bobpass1"}).json()["token"]
    return {"Authorization": f"Bearer {token}"}


def test_gathering_with_tasks(client):
    g = _party(client, tasks=["Send invitations", " ", "Bake a cake"])
    mine = [t for t in client.get("/api/tasks").json() if t["gathering_id"] == g["id"]]
    assert [t["title"] for t in mine] == ["Send invitations", "Bake a cake"]
    # They stay out of the inbox.
    assert client.get("/api/tasks", params={"inbox": True}).json() == []
    assert client.post("/api/tasks", json={"title": "x", "gathering_id": 999}).status_code == 404

    assert client.delete(f"/api/gatherings/{g['id']}", params={"keep_tasks": True}).status_code == 204
    assert client.get(f"/api/gatherings/{g['id']}").status_code == 404
    left = client.get("/api/tasks").json()
    assert len(left) == 2 and all(t["gathering_id"] is None for t in left)

    g = _party(client, tasks=["Gone"])
    client.delete(f"/api/gatherings/{g['id']}")
    assert "Gone" not in [t["title"] for t in client.get("/api/tasks").json()]


def test_guests_supplies_and_programme(client):
    url = f"/api/gatherings/{_party(client)['id']}"
    g = client.post(f"{url}/guests", json={"name": "Anna and Per", "people": 2}).json()
    guest = g["guests"][0]
    assert guest["reply"] == "" and guest["people"] == 2
    g = client.patch(f"{url}/guests/{guest['id']}", json={"reply": "yes", "note": "no nuts"}).json()
    assert g["guests"][0]["reply"] == "yes" and g["guests"][0]["people"] == 2
    assert client.patch(f"{url}/guests/{guest['id']}", json={"reply": "perhaps"}).status_code == 422

    g = client.post(f"{url}/supplies", json={"title": "Cake", "who": "Anna", "cost": 120.5}).json()
    g = client.patch(f"{url}/supplies/{g['supplies'][0]['id']}", json={"done": True}).json()
    assert g["supplies"][0] == {"id": g["supplies"][0]["id"], "title": "Cake", "who": "Anna", "cost": 120.5, "done": True}

    for body in ({"title": "Cake", "time": "20:00"}, {"title": "Sometime"}, {"title": "Doors open", "time": "18:00"}):
        g = client.post(f"{url}/moments", json=body).json()
    assert [m["title"] for m in g["moments"]] == ["Doors open", "Cake", "Sometime"]
    assert client.post(f"{url}/moments", json={"title": "x", "time": "25:00"}).status_code == 422
    g = client.delete(f"{url}/moments/{g['moments'][0]['id']}").json()
    assert len(g["moments"]) == 2
    # A guest's number doesn't open another gathering's guest.
    other = _party(client, title="Other")
    assert client.delete(f"/api/gatherings/{other['id']}/guests/{guest['id']}").status_code == 404


def test_moving_the_date_moves_the_programme(client):
    g = _party(client, kind="trip", end_date="2027-02-08")
    url = f"/api/gatherings/{g['id']}"
    client.post(f"{url}/moments", json={"title": "Museum", "day": "2027-02-07", "time": "10:00"})
    g = client.patch(url, json={"start_date": "2027-02-13"}).json()
    assert g["end_date"] == "2027-02-15" and g["moments"][0]["day"] == "2027-02-14"
    assert client.patch(url, json={"end_date": "2027-01-01"}).status_code == 422
    g = client.patch(url, json={"start_date": None}).json()
    assert g["start_date"] is None and g["end_date"] is None
    assert client.patch(url, json={"kind": "riot"}).status_code == 422


def test_soonest_first_and_undated_last(client):
    _party(client, title="Undated", start_date=None)
    _party(client, title="Later", start_date="2027-05-01")
    _party(client, title="Sooner")
    assert [g["title"] for g in client.get("/api/gatherings").json()] == ["Sooner", "Later", "Undated"]


def test_gatherings_are_private_and_go_with_the_account(client):
    mine = _party(client)
    bob = _bob(client)
    assert client.get("/api/gatherings", headers=bob).json() == []
    assert client.patch(f"/api/gatherings/{mine['id']}", json={"title": "x"}, headers=bob).status_code == 404
    assert client.post(f"/api/gatherings/{mine['id']}/guests", json={"name": "x"}, headers=bob).status_code == 404
    assert client.post("/api/tasks", json={"title": "x", "gathering_id": mine["id"]}, headers=bob).status_code == 404
    his = client.post("/api/gatherings", json={"title": "Bob's", "tasks": ["a"]}, headers=bob).json()
    client.post(f"/api/gatherings/{his['id']}/guests", json={"name": "y"}, headers=bob)
    bob_id = next(u["id"] for u in client.get("/api/users").json() if u["username"] == "bob")
    assert client.delete(f"/api/users/{bob_id}").status_code == 204
    assert len(client.get("/api/gatherings").json()) == 1
