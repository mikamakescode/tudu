import json
from datetime import date, timedelta

import pytest

from app import plants as ai
from app.config import settings

TODAY = date(2026, 12, 23)  # a Wednesday


@pytest.fixture
def c(client):
    on(client, TODAY)
    return client


def on(client, day):
    client.headers["X-Local-Date"] = day.isoformat()


def ago(n):
    return (TODAY - timedelta(days=n)).isoformat()


SQUAT = {"name": "Goblet squat", "measure": "weight", "sets": 3, "reps": 8, "weight": 16}


def routine(c, **more):
    body = {"name": "Strength A", "kind": "strength", "days": "024", "exercises": [SQUAT], **more}
    r = c.post("/api/workouts/routines", json=[body])
    assert r.status_code == 201, r.text
    return r.json()["routines"][-1]["id"]


def write(c, uid, day, status="done", code=200, **more):
    body = {"day": day, "status": status, "name": "Strength A", **more}
    r = c.put(f"/api/workouts/log/{uid}", json=body)
    assert r.status_code == code, r.text
    return r.json()


def planned(c, rid, day, status="done", at=None, **more):
    return write(c, f"{rid}-{day}", at or day, status, routine_id=rid, planned_day=day, **more)


def sets(*pairs, name="Goblet squat", measure="weight", done=True):
    return [{"name": name, "measure": measure, "sets": [{"weight": w, "reps": r, "done": done} for w, r in pairs]}]


def state(c):
    return c.get("/api/workouts").json()


def item(s, uid):
    return next((i for i in s["plan"] if i["uid"] == uid), None)


def missed(s):
    return [i["day"] for i in s["plan"] if i["missed"]]


def test_the_plan_follows_the_weekdays_from_the_day_it_was_made(c):
    rid = routine(c)
    days = [i["day"] for i in state(c)["plan"]]
    assert days[:3] == ["2026-12-23", "2026-12-25", "2026-12-28"]
    assert days[-1] == "2027-01-20"
    assert not missed(state(c))
    assert state(c)["plan"][0]["uid"] == f"{rid}-2026-12-23"


def test_no_fixed_day_stays_out_of_the_plan(c):
    routine(c, days="")
    assert state(c)["plan"] == []


def test_a_missed_workout_can_be_moved_or_skipped(c):
    on(c, TODAY - timedelta(days=9))  # the Monday before last
    rid = routine(c, days="0")
    on(c, TODAY)
    monday = ago(2)
    # Last week's Monday came round again, so only this week's is offered.
    assert missed(state(c)) == [monday]
    s = planned(c, rid, monday, "planned", at=ago(0))
    assert missed(s) == []
    assert item(s, f"{rid}-{monday}")["day"] == ago(0)
    assert [i["day"] for i in s["plan"]].count(monday) == 0
    # Not done that day either: missed again, from its new day.
    on(c, TODAY + timedelta(days=1))
    assert missed(state(c)) == [ago(0)]
    assert missed(planned(c, rid, monday, "skipped", at=ago(0))) == []


def test_missed_is_dropped_after_a_week_or_when_due_again(c):
    on(c, TODAY - timedelta(days=5))  # Friday
    routine(c, days="4")
    on(c, TODAY + timedelta(days=1))
    assert missed(state(c)) == [ago(5)]
    on(c, TODAY + timedelta(days=2))  # the next Friday
    assert missed(state(c)) == []


def test_doing_the_routine_again_clears_a_missed_one(c):
    on(c, TODAY - timedelta(days=2))
    rid = routine(c, days="0")
    on(c, TODAY)
    assert missed(state(c)) == [ago(2)]
    assert missed(write(c, "extra", ago(0), routine_id=rid)) == []


def test_changing_the_days_invents_no_missed_ones(c):
    on(c, TODAY - timedelta(days=7))
    rid = routine(c, days="2")
    on(c, TODAY)
    s = c.put(f"/api/workouts/routines/{rid}", json={"name": "A", "days": "1"}).json()
    assert missed(s) == []
    assert min(i["day"] for i in s["plan"]) == "2026-12-29"
    # Another name alone moves nothing.
    c.put(f"/api/workouts/routines/{rid}", json={"name": "B", "days": "1"})
    on(c, TODAY + timedelta(days=7))
    assert missed(state(c)) == ["2026-12-29"]


def test_last_time_and_progress(c):
    rid = routine(c)
    planned(c, rid, ago(7), exercises=sets((16, 8), (18, 6)))
    planned(c, rid, ago(2), exercises=sets((18, 8), name="goblet  Squat"), seconds=1800)
    # Unticked sets are plans, not something done.
    s = planned(c, rid, ago(0), "started", exercises=sets((20, 8), done=False))
    last = s["last_exercises"]["goblet squat"]
    assert [x["day"] for x in last] == [ago(2), ago(7)]
    assert last[0]["sets"][0]["weight"] == 18
    assert [x["seconds"] for x in s["last_routines"][str(rid)]] == [1800, 0]
    p = c.get("/api/workouts/progress").json()
    assert [(x["day"], x["weight"], x["reps"]) for x in p["exercises"][0]["points"]] == [(ago(7), 18, 6), (ago(2), 18, 8)]
    kind = p["kinds"][0]
    assert (kind["count"], kind["seconds"], len(kind["weeks"])) == (2, 1800, 12)
    assert [w["count"] for w in kind["weeks"][-2:]] == [1, 1]


def test_runs_count_distance(c):
    write(c, "run-1", ago(1), name="Run", kind="run", seconds=1500, metres=4000)
    s = write(c, "run-1", ago(1), name="Run", kind="run", seconds=1500, metres=4200)  # sent twice
    assert len(s["workouts"]) == 1
    assert c.get("/api/workouts/progress").json()["kinds"][0]["metres"] == 4200


def test_deleting_a_routine_keeps_what_was_done(c):
    rid = routine(c)
    planned(c, rid, ago(2))
    planned(c, rid, ago(0), "planned", at="2026-12-24")
    s = c.delete(f"/api/workouts/routines/{rid}").json()
    assert s["routines"] == []
    assert [(i["day"], i["status"], i["routine_id"]) for i in s["plan"]] == [(ago(2), "done", None)]
    # A phone that was offline still sends its workout.
    s = planned(c, rid, ago(0))
    assert item(s, f"{rid}-{ago(0)}")["routine_id"] is None


def test_forgetting_a_workout_puts_it_back_in_the_plan(c):
    rid = routine(c)
    uid = f"{rid}-{ago(0)}"
    assert item(planned(c, rid, ago(0)), uid)["status"] == "done"
    assert item(c.delete(f"/api/workouts/log/{uid}").json(), uid)["status"] == "planned"


def test_refuses_nonsense(c):
    write(c, "x", "2026-12-24", code=422)
    write(c, "x", "2026-12-24", "planned")
    write(c, "a_b", ago(0), code=422)
    assert c.post("/api/workouts/routines", json=[{"name": "A", "days": "7"}]).status_code == 422
    assert c.post("/api/workouts/routines", json=[{"name": "A", "link": "javascript:alert(1)"}]).status_code == 422
    assert c.post("/api/workouts/routines", json=[]).status_code == 422


def test_workouts_are_private(c):
    rid = routine(c)
    planned(c, rid, ago(0))
    kid = c.post("/api/users", json={"username": "kid", "password": "longenough"}).json()["id"]
    token = c.post("/api/login", json={"username": "kid", "password": "longenough"}).json()["token"]
    theirs = {"Authorization": f"Bearer {token}"}
    assert c.get("/api/workouts", headers=theirs).json()["plan"] == []
    assert c.delete(f"/api/workouts/routines/{rid}", headers=theirs).status_code == 404
    # The same uid is another workout for someone else.
    c.put(f"/api/workouts/log/{rid}-{ago(0)}", headers=theirs, json={"day": ago(0), "name": "Mine", "routine_id": rid})
    assert state(c)["workouts"][0]["name"] == "Strength A"
    assert c.delete(f"/api/users/{kid}").status_code == 204
    assert len(state(c)["workouts"]) == 1


def test_suggested_plan(c, monkeypatch):
    ask = {"kinds": ["strength", "video", "rebounder"], "days": "024", "minutes": 25, "wishes": "Sore knee"}
    assert c.post("/api/workouts/suggest", json=ask).status_code == 502
    assert state(c)["ai"] is False
    monkeypatch.setattr(settings, "ai_url", "http://ai.lan/v1")
    write(c, "done-1", ago(1), exercises=sets((16, 8)), feeling=3)
    seen = {}

    async def chat(messages, model=None):
        seen["text"] = messages[1]["content"]
        return "```json\n" + json.dumps({"summary": "Start easy.", "routines": [
            {"name": "Strength A", "kind": "strength", "days": [0, 5], "minutes": 60, "link": "https://made.up", "exercises": [
                {"name": "Squat", "measure": "weight", "sets": "3", "reps": 10, "weight": 80}, {"name": ""}, "?",
                {"name": "Plank", "measure": "hold", "seconds": 20}]},
            {"name": "Class", "kind": "video", "days": ["2"], "minutes": 20, "search": "low impact & fun"},
            {"name": "Swim", "kind": "swim", "days": [4]},
            {"kind": "strength"},
        ]}) + "\n```"

    monkeypatch.setattr(ai, "chat", chat)
    r = c.post("/api/workouts/suggest", json=ask)
    assert r.status_code == 200, r.text
    a, b = r.json()["routines"]
    assert (a["days"], a["minutes"], a["link"]) == ("0", 25, "")
    assert [(e["name"], e["measure"], e["sets"], e["weight"]) for e in a["exercises"]] == [("Squat", "weight", 3, 0), ("Plank", "time", 1, 0)]
    assert b["link"] == "https://www.youtube.com/results?search_query=low+impact+%26+fun"
    assert "Sore knee" in seen["text"] and "Goblet squat 8 x 16 kg" in seen["text"] and "felt hard" in seen["text"]
    # Nothing is saved until the person adds it, and then in one go.
    assert state(c)["routines"] == []
    assert len(c.post("/api/workouts/routines", json=[a, b]).json()["routines"]) == 2


def test_an_empty_suggestion_says_so(c, monkeypatch):
    monkeypatch.setattr(settings, "ai_url", "http://ai.lan/v1")

    async def chat(messages, model=None):
        return '{"routines": "none"}'

    monkeypatch.setattr(ai, "chat", chat)
    r = c.post("/api/workouts/suggest", json={})
    assert r.status_code == 502 and "didn't come up" in r.json()["detail"]
