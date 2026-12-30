from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from datetime import date, timedelta

import pytest

from app import push

from .test_accounts import _login

TODAY = date(2026, 12, 23)


def day(n):
    return (TODAY + timedelta(days=n)).isoformat()


@pytest.fixture
def c(client):
    client.headers["X-Local-Date"] = TODAY.isoformat()
    return client


def later(c, n):
    c.headers["X-Local-Date"] = day(n)


def room(c, **more):
    r = c.post("/api/cleaning/rooms", json={"name": "Bathroom", "icon": "🛁", **more})
    assert r.status_code == 201, r.text
    return r.json()["rooms"][-1]


def chore(c, **more):
    r = c.post("/api/cleaning/chores", json={"room_id": room(c)["id"], "title": "Clean the toilet", "every_days": 7, **more})
    assert r.status_code == 201, r.text
    return r.json()["rooms"][-1]["chores"][-1]


def tick(c, chore_id, on, done=True):
    r = c.put(f"/api/cleaning/chores/{chore_id}/days/{on}", json={"done": done})
    assert r.status_code == 200, r.text
    return r.json()


def only(answer):
    return answer["rooms"][0]["chores"][0]


def test_counts_from_when_it_was_last_done(c):
    x = chore(c)
    assert (x["due"], x["done"]) == (day(0), [])
    # Three weeks late is still one chore, and the next one is a week after it was done.
    later(c, 21)
    assert only(c.get("/api/cleaning").json())["due"] == day(0)
    assert only(tick(c, x["id"], day(21)))["due"] == day(28)
    # Done early: the week starts over from there.
    later(c, 24)
    done = only(tick(c, x["id"], day(24)))
    assert (done["due"], done["done"]) == (day(31), [day(24), day(21)])
    # A tick for an earlier day doesn't move it back.
    assert only(tick(c, x["id"], day(22)))["due"] == day(31)
    assert only(tick(c, x["id"], day(24), False))["due"] == day(29)


def test_a_time_counts_once(c):
    x = chore(c)
    url = f"/api/cleaning/chores/{x['id']}"
    assert (x["time"], x["minutes"]) == (None, None)

    def now(answer):
        got = only(answer)
        return got["time"], got["minutes"], got["due"]

    # Each can be set by itself, and doesn't touch the rhythm.
    assert now(c.patch(url, json={"time": "14:30"}).json()) == ("14:30", None, day(0))
    assert now(c.patch(url, json={"minutes": 45}).json()) == ("14:30", 45, day(0))
    assert now(c.patch(url, json={"title": "Toilet"}).json()) == ("14:30", 45, day(0))
    # Moved to tomorrow, it's still the same time to come.
    assert now(c.patch(url, json={"due": day(1)}).json()) == ("14:30", 45, day(1))
    # Done: gone. Not done after all: back.
    assert now(tick(c, x["id"], day(0))) == (None, None, day(7))
    assert now(tick(c, x["id"], day(0), False)) == ("14:30", 45, day(1))
    tick(c, x["id"], day(0))
    # The next time gets its own, without the old one coming along.
    assert now(c.patch(url, json={"minutes": 10}).json()) == (None, 10, day(7))
    assert now(c.patch(url, json={"minutes": None}).json()) == (None, None, day(7))
    for bad in ({"time": "25:00"}, {"minutes": 0}, {"minutes": 1441}):
        assert c.patch(url, json=bad).status_code == 422


def test_a_new_chore_with_a_time(c):
    x = chore(c, time="09:00", minutes=20, due=day(2))
    assert (x["time"], x["minutes"], x["due"]) == ("09:00", 20, day(2))
    assert only(tick(c, x["id"], day(0)))["time"] is None


def test_a_new_rhythm_moves_the_next_time(c):
    x = chore(c)
    tick(c, x["id"], day(0))
    assert only(c.patch(f"/api/cleaning/chores/{x['id']}", json={"every_days": 3}).json())["due"] == day(3)
    assert c.patch(f"/api/cleaning/chores/{x['id']}", json={"every_days": 0}).status_code == 422


def test_moving_it_counts_once_and_comes_back_when_unticked(c):
    x = chore(c, due=day(2))
    assert x["due"] == day(2)
    # Never done: the first day comes back when the tick is taken away.
    tick(c, x["id"], day(0))
    assert only(tick(c, x["id"], day(0), False))["due"] == day(2)
    tick(c, x["id"], day(0))
    later(c, 7)
    assert only(c.patch(f"/api/cleaning/chores/{x['id']}", json={"due": day(9)}).json())["due"] == day(9)
    later(c, 8)
    assert only(tick(c, x["id"], day(8)))["due"] == day(15)
    assert only(tick(c, x["id"], day(8), False))["due"] == day(9)


def test_stars_go_into_my_own_jar(c):
    x = chore(c, stars=2)
    tick(c, x["id"], day(0))
    assert tick(c, x["id"], day(0))["stars"] == 2
    me = c.get("/api/habits").json()["people"][0]
    assert (me["is_me"], me["stars"]) == (True, 2)
    line = c.get(f"/api/family/{me['id']}/stars").json()[0]
    assert (line["text"], line["amount"], line["trophy_id"]) == ("Clean the toilet", 2, None)
    # Changing what it earns later still takes the right number back.
    c.patch(f"/api/cleaning/chores/{x['id']}", json={"stars": 0})
    assert tick(c, x["id"], day(0), False)["stars"] == 0
    assert tick(c, x["id"], day(0))["stars"] == 0


def test_first_look_at_everything_at_once(c):
    """Apps ask for habits and cleaning together, also the very first time."""
    with ThreadPoolExecutor(8) as pool:
        answers = list(pool.map(c.get, ["/api/habits", "/api/cleaning"] * 4))
    assert [a.status_code for a in answers] == [200] * 8
    assert len(c.get("/api/habits").json()["people"]) == 1


def test_deleting_keeps_the_stars(c):
    x = chore(c)
    tick(c, x["id"], day(0))
    answer = c.delete(f"/api/cleaning/chores/{x['id']}").json()
    assert (answer["rooms"][0]["chores"], answer["stars"]) == ([], 1)
    y = c.post("/api/cleaning/chores", json={"room_id": x["room_id"], "title": "Mop"}).json()["rooms"][0]["chores"][0]
    tick(c, y["id"], day(0))
    assert c.delete(f"/api/cleaning/rooms/{x['room_id']}").json() == {"rooms": [], "stars": 2}
    assert c.put(f"/api/cleaning/chores/{y['id']}/days/{day(0)}", json={"done": True}).status_code == 404


def test_starter_chores_are_spread_out(c):
    ideas = c.get("/api/cleaning/ideas").json()
    assert len({i["kind"] for i in ideas}) == len(ideas) == 10
    for idea in ideas:
        room(c, **idea)
    chores = [x for r in c.get("/api/cleaning").json()["rooms"] for x in r["chores"]]
    assert len(chores) == sum(len(i["chores"]) for i in ideas)
    per_day = Counter(x["due"] for x in chores)
    assert min(per_day) == day(0)
    assert max(per_day.values()) <= 5
    # Never later than its own rhythm.
    assert all(x["due"] < (TODAY + timedelta(days=x["every_days"])).isoformat() for x in chores)


def test_days_that_cant_be_ticked(c):
    x = chore(c)
    for n in (1, -400):
        assert c.put(f"/api/cleaning/chores/{x['id']}/days/{day(n)}", json={"done": True}).status_code == 422


def test_private_to_the_account_and_gone_with_it(c):
    x = chore(c)
    made = c.post("/api/users", json={"username": "anna", "password": "password1"})
    assert made.status_code == 201, made.text
    token = c.post("/api/login", json={"username": "anna", "password": "password1"}).json()["token"]
    anna = {"Authorization": f"Bearer {token}"}
    assert c.get("/api/cleaning", headers=anna).json() == {"rooms": [], "stars": 0}
    assert c.patch(f"/api/cleaning/chores/{x['id']}", json={"title": "Mine"}, headers=anna).status_code == 404
    assert c.post("/api/cleaning/chores", json={"room_id": x["room_id"], "title": "Mine"}, headers=anna).status_code == 404
    hers = c.post("/api/cleaning/rooms", json={"name": "Den", "chores": [{"title": "Dust"}]}, headers=anna).json()["rooms"][0]
    tick_url = f"/api/cleaning/chores/{hers['chores'][0]['id']}/days/{day(0)}"
    assert c.put(tick_url, json={"done": True}, headers=anna).json()["stars"] == 1
    # Not into someone else's room either.
    assert c.patch(f"/api/cleaning/chores/{x['id']}", json={"room_id": hers["id"]}).status_code == 404
    assert c.delete(f"/api/users/{made.json()['id']}").status_code == 204
    assert len(c.get("/api/cleaning").json()["rooms"]) == 1


# ---------- Sharing ----------

@pytest.fixture
def sent(monkeypatch):
    out = []
    monkeypatch.setattr(push, "send_to", lambda session, user_id, payload: out.append((user_id, payload()["title"])))
    return out


@pytest.fixture
def anna(c, sent):
    uid = c.post("/api/users", json={"username": "anna", "password": "password1"}).json()["id"]
    return uid, _login(c, "anna", "password1")


@pytest.fixture
def bob(c, sent):
    uid = c.post("/api/users", json={"username": "bob", "password": "password1"}).json()["id"]
    return uid, _login(c, "bob", "password1")


def share(c, kind, row_id, *who):
    r = c.put(f"/api/cleaning/{kind}/{row_id}/people", json={"user_ids": [w[0] for w in who]})
    assert r.status_code == 200, r.text
    return r.json()


def seen(c, who):
    return c.get("/api/cleaning", headers=who[1]).json()


def test_sharing_a_room(c, anna, bob, sent):
    x = chore(c)
    r = share(c, "rooms", x["room_id"], anna)["rooms"][0]
    assert ([p["username"] for p in r["people"]], r["owner"]) == (["anna"], "")
    assert sent == [(anna[0], "Bathroom")]
    theirs = seen(c, anna)["rooms"][0]
    assert (theirs["owner"], theirs["people"], [y["title"] for y in theirs["chores"]]) == ("admin", [], ["Clean the toilet"])
    assert seen(c, bob)["rooms"] == []
    # Chores added later are shared too, and sharing again doesn't notify again.
    c.post("/api/cleaning/chores", json={"room_id": x["room_id"], "title": "Mop"})
    share(c, "rooms", x["room_id"], anna, bob)
    assert len(seen(c, anna)["rooms"][0]["chores"]) == 2
    assert sent == [(anna[0], "Bathroom"), (bob[0], "Bathroom")]
    share(c, "rooms", x["room_id"])
    assert seen(c, anna)["rooms"] == seen(c, bob)["rooms"] == []
    assert c.put(f"/api/cleaning/rooms/{x['room_id']}/people", json={"user_ids": [999]}).status_code == 404


def test_sharing_one_chore_shows_only_that_one(c, anna):
    x = chore(c)
    c.post("/api/cleaning/chores", json={"room_id": x["room_id"], "title": "Secret"})
    r = share(c, "chores", x["id"], anna)["rooms"][0]
    assert [len(y["people"]) for y in r["chores"]] == [1, 0]
    assert [y["title"] for y in seen(c, anna)["rooms"][0]["chores"]] == ["Clean the toilet"]


def test_whoever_does_it_gets_the_stars(c, anna, bob):
    x = chore(c, stars=2)
    share(c, "rooms", x["room_id"], anna, bob)
    url = f"/api/cleaning/chores/{x['id']}/days/{day(0)}"
    hers = c.put(url, json={"done": True}, headers=anna[1]).json()
    assert (hers["stars"], only(hers)["due"], only(hers)["done_by"]) == (2, day(7), {})
    # Done for everyone, once.
    mine = tick(c, x["id"], day(0))
    assert (mine["stars"], only(mine)["due"], only(mine)["done_by"]) == (0, day(7), {day(0): "anna"})
    # Someone else can't take her stars, but the owner can put a mistake right.
    assert c.put(url, json={"done": False}, headers=bob[1]).status_code == 409
    assert seen(c, anna)["stars"] == 2
    assert only(tick(c, x["id"], day(0), False))["due"] == day(0)
    assert seen(c, anna)["stars"] == 0


def test_only_the_owner_changes_it(c, anna):
    x = chore(c)
    share(c, "rooms", x["room_id"], anna)
    url = f"/api/cleaning/chores/{x['id']}"
    assert c.patch(url, json={"stars": 5}, headers=anna[1]).status_code == 403
    assert c.patch(url, json={"due": day(1), "title": "Hers"}, headers=anna[1]).status_code == 403
    assert c.delete(url, headers=anna[1]).status_code == 404
    assert c.put(f"{url}/people", json={"user_ids": []}, headers=anna[1]).status_code == 404
    room_url = f"/api/cleaning/rooms/{x['room_id']}"
    assert c.patch(room_url, json={"name": "Hers"}, headers=anna[1]).status_code == 404
    assert c.delete(room_url, headers=anna[1]).status_code == 404
    assert c.post("/api/cleaning/chores", json={"room_id": x["room_id"], "title": "Hers"}, headers=anna[1]).status_code == 404
    # "Not today" moves it for both.
    assert c.patch(url, json={"due": day(1)}, headers=anna[1]).status_code == 200
    assert only(c.get("/api/cleaning").json())["due"] == day(1)


def test_leaving(c, anna):
    x = chore(c)
    share(c, "rooms", x["room_id"], anna)
    share(c, "chores", x["id"], anna)
    url = f"/api/cleaning/rooms/{x['room_id']}/people/me"
    assert c.delete(url, headers=anna[1]).json()["rooms"] == []
    r = c.get("/api/cleaning").json()["rooms"][0]
    assert r["people"] == r["chores"][0]["people"] == []


def test_deleting_shared_things(c, anna, bob):
    x = chore(c)
    share(c, "rooms", x["room_id"], anna)
    share(c, "chores", x["id"], bob)
    url = f"/api/cleaning/chores/{x['id']}/days/{day(0)}"
    c.put(url, json={"done": True}, headers=anna[1])
    # Her account is gone: the toilet is still clean.
    assert c.delete(f"/api/users/{anna[0]}").status_code == 204
    left = c.get("/api/cleaning").json()
    assert (only(left)["due"], left["rooms"][0]["people"]) == (day(7), [])
    tick(c, x["id"], day(0), False)
    c.put(url, json={"done": True}, headers=bob[1])
    assert c.delete(f"/api/cleaning/rooms/{x['room_id']}").status_code == 200
    assert seen(c, bob) == {"rooms": [], "stars": 1}


def test_an_owner_who_leaves_takes_the_rooms_along(c, anna):
    r = c.post("/api/cleaning/rooms", json={"name": "Den", "chores": [{"title": "Dust"}]}, headers=anna[1]).json()["rooms"][0]
    me = c.get("/api/me").json()["id"]
    assert c.put(f"/api/cleaning/rooms/{r['id']}/people", json={"user_ids": [me]}, headers=anna[1]).status_code == 200
    assert tick(c, r["chores"][0]["id"], day(0))["stars"] == 1
    assert c.delete(f"/api/users/{anna[0]}").status_code == 204
    assert c.get("/api/cleaning").json() == {"rooms": [], "stars": 1}
