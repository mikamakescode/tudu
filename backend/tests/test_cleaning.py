from collections import Counter
from concurrent.futures import ThreadPoolExecutor
from datetime import date, timedelta

import pytest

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
