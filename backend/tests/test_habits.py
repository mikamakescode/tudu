from datetime import date, timedelta

import pytest

TODAY = date(2026, 12, 23)  # a Wednesday


@pytest.fixture
def c(client):
    client.headers["X-Local-Date"] = TODAY.isoformat()
    return client


def on(client, day):
    client.headers["X-Local-Date"] = day.isoformat()


def ago(n):
    return (TODAY - timedelta(days=n)).isoformat()


def person(c, name="Kid"):
    return c.post("/api/family", json={"name": name, "icon": "🐱"}).json()["people"][-1]["id"]


def habit(c, person_id, **more):
    r = c.post("/api/habits", json={"title": "Read", "target": "15 minutes", "floor": "one page", "person_id": person_id, **more})
    assert r.status_code == 201, r.text
    return r.json()["habits"][-1]["id"]


def tick(c, habit_id, day, level="target"):
    r = c.put(f"/api/habits/{habit_id}/days/{day}", json={"level": level})
    assert r.status_code == 200, r.text
    return r.json()


def rate(family, i=0):
    return tuple(family["habits"][i]["rate"].values())


def test_starts_with_me(c):
    f = c.get("/api/habits").json()
    assert [(p["name"], p["is_me"], p["stars"]) for p in f["people"]] == [("Me", True, 0)]
    assert len(c.get("/api/habits").json()["people"]) == 1
    assert c.delete(f"/api/family/{f['people'][0]['id']}").status_code == 409


def test_target_and_floor_both_count_and_earn_a_star(c):
    p = person(c)
    h = habit(c, p)
    tick(c, h, ago(1), "floor")
    f = tick(c, h, ago(0))
    assert rate(f) == (2, 2)
    assert f["habits"][0]["recent"] == {ago(1): "floor", ago(0): "target"}
    assert f["people"][1]["stars"] == 2
    # The same again, or another level, is still one star.
    tick(c, h, ago(0))
    assert tick(c, h, ago(0), "floor")["people"][1]["stars"] == 2
    f = tick(c, h, ago(0), None)
    assert f["people"][1]["stars"] == 1 and rate(f) == (1, 2)
    assert tick(c, h, ago(0), None)["people"][1]["stars"] == 1


def test_a_missed_day_takes_little_away(c):
    h = habit(c, person(c))
    for n in range(1, 41):
        if n not in (3, 9, 10, 20, 21, 29):
            f = tick(c, h, ago(n))
    assert rate(f) == (23, 30)
    assert rate(tick(c, h, ago(0))) == (24, 30)


def test_only_planned_days_count(c):
    h = habit(c, person(c), days="024")  # Monday, Wednesday, Friday
    f = tick(c, h, ago(14))
    # Wednesday two weeks ago, then Fri, Mon, Wed, Fri, Mon, and today.
    assert rate(f) == (1, 7)
    # An extra day on a Tuesday is welcome.
    assert rate(tick(c, h, ago(1))) == (2, 7)


def test_times_a_week(c):
    h = habit(c, person(c), per_week=3)
    f = tick(c, h, ago(14))
    assert rate(f) == (1, 6)
    for n in range(1, 14):
        f = tick(c, h, ago(n))
    assert rate(f) == (14, 14)
    stats = c.get(f"/api/habits/{h}/stats").json()
    assert all(w["due"] == 0 and w["shown"] == 2 for w in stats["weekdays"])


def test_a_break_does_not_count(c):
    h = habit(c, person(c))
    tick(c, h, ago(0))
    on(c, TODAY + timedelta(days=1))
    c.patch(f"/api/habits/{h}", json={"paused": True})
    on(c, TODAY + timedelta(days=11))
    f = c.get("/api/habits").json()
    assert f["habits"][0]["paused"] and rate(f) == (1, 1)
    f = c.patch(f"/api/habits/{h}", json={"paused": False}).json()
    assert not f["habits"][0]["paused"] and rate(f) == (1, 2)
    on(c, TODAY + timedelta(days=13))
    assert rate(c.get("/api/habits").json()) == (1, 4)


def test_statistics(c):
    h = habit(c, person(c))
    for n in (0, 1, 2, 30, 31):
        tick(c, h, ago(n), "floor" if n == 1 else "target")
    s = c.get(f"/api/habits/{h}/stats").json()
    assert (s["total"], s["target"]) == (5, 4)
    assert s["months"] == [{"month": "2026-11", "shown": 2, "due": 9}, {"month": "2026-12", "shown": 3, "due": 23}]
    assert len(s["weekdays"]) == 7 and sum(w["shown"] for w in s["weekdays"]) == 5
    assert sum(w["due"] for w in s["weekdays"]) == 32


def test_reward_spends_stars_and_leaves_a_trophy(c):
    p = person(c)
    h = habit(c, p)
    r = c.post("/api/rewards", json={"person_id": p, "title": "Choose the Friday film", "price": 3, "trophy": "Cat Keeper", "icon": "🎬"})
    reward = r.json()["rewards"][0]["id"]
    for n in range(2):
        tick(c, h, ago(n))
    assert c.post(f"/api/rewards/{reward}/claim").json()["detail"] == "1 more star to go"
    tick(c, h, ago(2))
    tick(c, h, ago(3))
    f = c.post(f"/api/rewards/{reward}/claim").json()
    assert f["people"][1]["stars"] == 1
    (t,) = f["trophies"]
    assert (t["title"], t["reward"], t["day"], t["person_id"]) == ("Cat Keeper", "Choose the Friday film", ago(0), p)
    # The trophy stays without the reward, and the stars without the habit.
    c.delete(f"/api/rewards/{reward}")
    f = c.delete(f"/api/habits/{h}").json()
    assert f["people"][1]["stars"] == 1 and len(f["trophies"]) == 1
    stars = c.get(f"/api/family/{p}/stars").json()
    assert sum(s["amount"] for s in stars) == 1 and len([s for s in stars if s["trophy_id"]]) == 1
    f = c.post(f"/api/trophies/{t['id']}/undo").json()
    assert f["people"][1]["stars"] == 4 and f["trophies"] == []


def test_days_that_cannot_be_ticked(c):
    h = habit(c, person(c))
    assert c.put(f"/api/habits/{h}/days/{TODAY + timedelta(days=1)}", json={"level": "target"}).status_code == 422
    assert c.put(f"/api/habits/{h}/days/{ago(0)}", json={"level": "great"}).status_code == 422
    assert c.post("/api/habits", json={"title": "x", "person_id": 1, "days": "8"}).status_code == 422


def test_each_account_has_its_own_family(c):
    p = person(c)
    h = habit(c, p)
    tick(c, h, ago(0))
    sam = c.post("/api/users", json={"username": "sam", "password": "secret1"}).json()["id"]
    token = c.post("/api/login", json={"username": "sam", "password": "secret1"}).json()["token"]
    theirs = {"Authorization": f"Bearer {token}"}
    f = c.get("/api/habits", headers=theirs).json()
    assert len(f["people"]) == 1 and f["habits"] == []
    assert c.put(f"/api/habits/{h}/days/{ago(0)}", json={"level": None}, headers=theirs).status_code == 404
    assert c.post("/api/habits", json={"title": "x", "person_id": p}, headers=theirs).status_code == 404
    assert c.get(f"/api/family/{p}/stars", headers=theirs).status_code == 404
    assert c.delete(f"/api/users/{sam}").status_code == 204


def test_removing_someone_removes_what_is_theirs(c):
    p, other = person(c), person(c, "Other")
    h = habit(c, p)
    keep = habit(c, other)
    tick(c, h, ago(0))
    f = tick(c, keep, ago(0))
    f = c.delete(f"/api/family/{p}").json()
    assert [x["name"] for x in f["people"]] == ["Me", "Other"]
    assert [x["id"] for x in f["habits"]] == [keep] and f["people"][1]["stars"] == 1


# ---------- Timed habits, such as meditation ----------

def test_steps_add_up_and_can_be_cleared(c):
    p = person(c)
    steps = [{"name": "Breathing", "minutes": 2}, {"name": "Silence", "minutes": 8}]
    h = habit(c, p, minutes=1, floor_minutes=3, steps=steps, link="https://example.org/a")
    got = c.get("/api/habits").json()["habits"][0]
    assert (got["minutes"], got["floor_minutes"], got["steps"], got["link"]) == (10, 3, steps, "https://example.org/a")
    f = c.patch(f"/api/habits/{h}", json={"steps": steps[:1]}).json()
    assert f["habits"][0]["minutes"] == 2
    f = c.patch(f"/api/habits/{h}", json={"steps": [], "minutes": 0, "link": ""}).json()["habits"][0]
    assert (f["minutes"], f["steps"], f["link"]) == (0, [], "")
    for bad in ({"link": "javascript:alert(1)"}, {"remind_at": "7:5"}, {"remind_tz": "Mars/Base"}, {"steps": [{"name": "", "minutes": 1}]}):
        assert c.patch(f"/api/habits/{h}", json=bad).status_code == 422


def test_reminds_once_on_planned_days_until_done(c, monkeypatch):
    from datetime import datetime, timezone

    from app import habit_push, push

    sent = []
    monkeypatch.setattr(push, "send_to", lambda session, user_id, message: sent.append(message()))

    def at(day, hour, minute=0):
        monkeypatch.setattr(habit_push, "utcnow", lambda: datetime(2026, 12, day, hour, minute, tzinfo=timezone.utc))
        habit_push.check()
        n = len(sent)
        sent.clear()
        return n

    p = person(c)
    # Mondays, Wednesdays and Fridays at eight in Copenhagen, which is seven in UTC.
    h = habit(c, p, minutes=10, days="024", remind_at="08:00", remind_tz="Europe/Copenhagen")
    assert at(23, 6, 59) == 0
    assert at(23, 7, 1) == 1
    assert at(23, 7, 2) == 0
    assert at(24, 7) == 0  # Thursday
    assert at(25, 8) == 0  # too late
    assert at(25, 7) == 1
    on(c, date(2026, 12, 28))
    tick(c, h, "2026-12-28")
    assert at(28, 7) == 0  # done already
    c.patch(f"/api/habits/{h}", json={"paused": True})
    assert at(30, 7) == 0
    c.patch(f"/api/habits/{h}", json={"paused": False, "remind_at": ""})
    assert at(30, 7) == 0


def test_an_older_database_gains_the_new_columns(tmp_path):
    from sqlalchemy import text
    from sqlmodel import Session, create_engine, select

    from app import db
    from app.habit_models import Habit

    engine = create_engine(f"sqlite:///{tmp_path}/old.db")
    with engine.begin() as conn:
        conn.execute(text(
            "CREATE TABLE habit (id INTEGER PRIMARY KEY, user_id INTEGER, person_id INTEGER, title VARCHAR, icon VARCHAR, "
            "target VARCHAR, floor VARCHAR, days VARCHAR, per_week INTEGER, started_on DATE, paused_on DATE, sort_order INTEGER, created_at DATETIME)"
        ))
        conn.execute(text("INSERT INTO habit VALUES (1, 1, 1, 'Read', '', '', '', '0123456', 0, '2026-12-01', NULL, 0, '2026-12-01 00:00:00')"))
    db.upgrade(engine)
    with Session(engine) as session:
        h = session.exec(select(Habit)).one()
        assert (h.minutes, h.steps, h.link, h.remind_at, h.reminded_on) == (0, [], "", "", None)
