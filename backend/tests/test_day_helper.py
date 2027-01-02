"""The helper in Today: the quick moves, and what is made of the AI's answers."""

import json

import pytest

from app import plants as ai
from app.config import settings

DAY, NEXT = "2027-01-05", "2027-01-06"  # a Tuesday
HEAD = {"X-Local-Date": DAY}
DENTIST = {"title": "Dentist", "day": DAY, "start": "15:00", "end": "16:00"}


def _ok(r, code=200):
    assert r.status_code == code, r.text
    return r.json() if r.content else None


def _task(client, title, day=DAY, time=None, minutes=None, **more):
    return _ok(client.post("/api/tasks", json={"title": title, "due_date": day, "due_time": time, "duration_min": minutes, **more}), 201)["id"]


def _ask(client, code=200, now="14:02", **body):
    return _ok(client.post("/api/day-helper", json={"now": now, **body}, headers=HEAD), code)


def _to(answer):
    return {p["title"]: (p["to"]["day"], p["to"]["time"]) for p in answer["proposals"]}


@pytest.fixture
def says(monkeypatch):
    """Sets what the AI answers next, and keeps what it was asked."""
    asked, answers = [], []
    monkeypatch.setattr(settings, "ai_url", "http://ai.lan/v1")

    async def chat(messages, model=None):
        asked.append(messages)
        a = answers.pop(0)
        return a if isinstance(a, str) else json.dumps(a)

    monkeypatch.setattr(ai, "chat", chat)

    def say(client, answer, *words, **more):
        answers.append(answer)
        return _ask(client, messages=[{"me": i % 2 == 0, "text": w} for i, w in enumerate(words or ["Help"])], **more)

    say.asked = asked
    return say


# ---------- Without an AI ----------

def test_later_goes_around_appointments(client):
    _task(client, "Missed long ago", time="09:00", minutes=15)
    _task(client, "Emails", time="14:15", minutes=30)
    _task(client, "Report", time="14:45", minutes=15)
    _task(client, "Supper", time="18:00", minutes=60)
    _task(client, "No time")
    _task(client, "Tomorrow", day=NEXT, time="10:00")
    a = _ask(client, quick="later", minutes=30, busy=[DENTIST])
    assert _to(a) == {
        "Missed long ago": (DAY, "14:05"),
        "Emails": (DAY, "16:00"),
        "Report": (DAY, "16:30"),
        "Supper": (DAY, "18:30"),
    }
    # Nothing is changed until the person says so.
    assert {t["due_time"] for t in client.get("/api/tasks").json() if t["title"] == "Supper"} == {"18:00"}


def test_later_past_midnight_is_tomorrow(client):
    _task(client, "Film", time="22:30", minutes=60)
    assert _to(_ask(client, quick="later", minutes=60)) == {"Film": (NEXT, "22:30")}


def test_later_takes_the_reminder_along(client):
    _task(client, "Pills", time="20:00", remind_at="2027-01-05T18:50:00Z")
    p = _ask(client, quick="later", minutes=45)["proposals"][0]
    assert p["remind_at"] == "2027-01-05T19:35:00Z"
    assert _ask(client, quick="tomorrow")["proposals"][0]["remind_at"] == "2027-01-06T18:50:00Z"


def test_fit(client):
    _task(client, "Late one", day="2027-01-03", minutes=30, priority=1)
    _task(client, "Big", minutes=240, priority=2)
    _task(client, "Urgent", minutes=45, priority=3)
    _task(client, "Missed", time="11:00", minutes=20)
    _task(client, "Yoga", time="19:00", minutes=60)
    _task(client, "Someday", day=None)
    a = _ask(client, quick="fit", busy=[DENTIST])
    assert _to(a) == {
        "Missed": (DAY, "14:05"),
        "Urgent": (DAY, "16:00"),
        "Late one": (DAY, "14:25"),
        "Big": (NEXT, None),
    }
    assert "One thing" in a["say"]
    # Late at night there is no room for anything.
    assert set(_to(_ask(client, quick="fit", now="22:30")).values()) >= {(NEXT, None), (NEXT, "11:00")}


def test_running_task_stays(client):
    t = _task(client, "Now", time="14:00", minutes=60)
    _task(client, "Then")
    _ok(client.post(f"/api/tasks/{t}/timer/start"))
    assert "Now" not in _to(_ask(client, quick="tomorrow"))
    assert _to(_ask(client, quick="fit")) == {"Then": (DAY, "15:05")}


def test_chores(client):
    c = _ok(client.post("/api/cleaning/rooms", json={"name": "Kitchen", "chores": [{"title": "Hob"}]}, headers=HEAD), 201)
    chore = c["rooms"][0]["chores"][0]["id"]
    _ok(client.patch(f"/api/cleaning/chores/{chore}", json={"due": "2027-01-02", "time": "15:00", "minutes": 20}, headers=HEAD))
    p = _ask(client, quick="later", minutes=15)["proposals"][0]
    assert (p["kind"], p["id"], p["to"]) == ("chore", chore, {"day": DAY, "time": "15:15", "minutes": 20})
    assert _ask(client, quick="later", chores=False)["proposals"] == []


def test_nothing_left(client):
    for quick in ("later", "fit", "tomorrow"):
        a = _ask(client, quick=quick)
        assert a["proposals"] == [] and a["say"]


def test_other_peoples_tasks_stay_out(client):
    _task(client, "Mine")
    _ok(client.post("/api/users", json={"username": "anna", "password": "longenough"}), 201)
    token = _ok(client.post("/api/login", json={"username": "anna", "password": "longenough"}))["token"]
    r = client.post("/api/day-helper", json={"now": "10:00", "quick": "tomorrow"}, headers={**HEAD, "Authorization": f"Bearer {token}"})
    assert _ok(r)["proposals"] == []


# ---------- In your own words ----------

def test_state(client, monkeypatch):
    monkeypatch.setattr(settings, "ai_url", "")
    assert _ok(client.get("/api/day-helper")) == {"ready": False}
    _ask(client, 502, messages=[{"text": "Help"}])
    _ask(client, 422)
    monkeypatch.setattr(settings, "ai_url", "http://ai.lan/v1")
    assert _ok(client.get("/api/day-helper")) == {"ready": True}


def test_adding(client, says):
    project = _ok(client.post("/api/projects", json={"name": "House"}), 201)["id"]
    a = says(client, {"say": "Here you go.", "add": [
        {"title": "Buy milk"},
        {"title": "Call the bank", "day": NEXT, "time": "10:00", "minutes": 15, "remind": 10, "priority": "high", "project": f"P{project}"},
        {"title": "Paint the fence", "day": "someday"},
        {"title": "Vitamins", "day": DAY, "repeat": "daily"},
        {"title": "Tea", "day": DAY, "time": "15:30"},
        {"title": "Too late", "day": "2020-01-01"},
        {"title": ""}, "nonsense",
    ]}, busy=[DENTIST])
    by = {p["title"]: p for p in a["proposals"]}
    assert list(by) == ["Buy milk", "Call the bank", "Paint the fence", "Vitamins", "Tea", "Too late"]
    bank = by["Call the bank"]
    assert bank["to"] == {"day": NEXT, "time": "10:00", "minutes": 15}
    assert (bank["priority"], bank["project_id"], bank["remind_before"]) == (3, project, 10)
    assert by["Paint the fence"]["to"]["day"] is None
    assert by["Vitamins"]["repeat"] == "daily"
    assert by["Tea"]["note"] == "At the same time as Dentist"
    assert by["Too late"]["to"]["day"] == DAY


def test_changing(client, says):
    a, b, c = _task(client, "One", time="16:00"), _task(client, "Two"), _task(client, "Pills", recurrence="daily")
    d, e = _task(client, "Three"), _task(client, "Four", time="17:00")
    got = says(client, {"say": "Done.", "change": [
        {"code": f"T{a}", "time": "none"}, {"code": f"t{b}", "day": NEXT, "time": "9:00", "minutes": "20"},
        {"code": f"T{c}", "day": "someday"}, {"code": "T999", "day": NEXT}, {"code": f"T{d}", "day": "someday"},
    ], "done": [f"T{e}", "T998"]})
    assert [(p["op"], p["title"], p["to"]) for p in got["proposals"]] == [
        ("done", "Four", {"day": None, "time": None, "minutes": None}),
        ("change", "One", {"day": DAY, "time": None, "minutes": None}),
        ("change", "Two", {"day": NEXT, "time": "09:00", "minutes": 20}),
        ("change", "Three", {"day": None, "time": None, "minutes": None}),
    ]


def test_the_sums_are_ours(client, says):
    """The AI says what to do; the times come from the server."""
    a, b = _task(client, "One", time="16:00", minutes=60), _task(client, "Two", minutes=60)
    later = says(client, {"say": "Ok", "later": {"minutes": 60}}, busy=[{**DENTIST, "start": "17:30", "end": "18:00"}])
    assert _to(later) == {"One": (DAY, "18:00")}
    since = says(client, {"say": "Ok", "later": {"minutes": 60, "from": "17:00"}})
    assert since["proposals"] == []
    fit = says(client, {"say": "Ok", "fit": {"codes": [f"T{b}", f"T{a}"], "until": "16:30"}, "add": [{"title": "Walk", "time": "14:30", "minutes": 30}]})
    assert _to(fit) == {"Two": (DAY, "15:00"), "One": (NEXT, "16:00"), "Walk": (DAY, "14:30")}


def test_words_of_warning(client, says):
    _task(client, "Report", time="14:30", minutes=60)
    _task(client, "Parcel", time="16:00", minutes=30)
    dentist = {**DENTIST, "start": "17:00", "end": "17:45"}
    a = says(client, {"say": "Ok", "later": {"minutes": 45, "from": "15:00"}, "add": [{"title": "Walk", "time": "14:30", "minutes": 20}]}, busy=[dentist])
    assert {p["title"]: (p["to"]["time"], p["note"]) for p in a["proposals"]} == {
        "Parcel": ("17:45", "Moved further, to after Dentist"),
        "Walk": ("14:30", "At the same time as Report"),
    }
    # Both move, so they are no longer in each other's way.
    a = says(client, {"say": "Ok", "later": {"minutes": 60}, "add": [{"title": "Walk", "time": "14:30", "minutes": 20}]})
    assert all(not p["note"] for p in a["proposals"])
    quick = _ask(client, quick="later", minutes=45, busy=[dentist])["proposals"]
    assert [p["note"] for p in quick] == ["", "Moved further, to after Dentist"]


def test_cleaning_the_way_it_was_asked(client, says):
    """Not before 9, except the laundry at 8:50, then the dishes at 9, then the rest in this order."""
    made = _ok(client.post("/api/cleaning/rooms", json={"name": "Home", "chores": [{"title": t} for t in ("Tidy", "Vacuum", "Blankets", "Laundry", "Dishes", "Windows")]}, headers=HEAD), 201)
    code = {}
    for c in made["rooms"][0]["chores"]:
        code[c["title"]] = f"C{c['id']}"
        _ok(client.patch(f"/api/cleaning/chores/{c['id']}", json={"due": DAY, **({"time": "09:00", "minutes": 40} if c["title"] == "Dishes" else {})}, headers=HEAD))
    change = [{"code": code["Laundry"], "time": "08:50"}, {"code": code["Dishes"], "time": "09:00"}]
    rest = [code[t] for t in ("Windows", "Tidy", "Vacuum", "Blankets")]
    want = {"Laundry": (DAY, "08:50"), "Windows": (DAY, "09:40"), "Tidy": (DAY, "10:10"), "Vacuum": (DAY, "10:40"), "Blankets": (NEXT, None)}
    fit = {"codes": rest, "from": "09:00", "until": "11:30", "in_order": True}
    a = says(client, {"say": "Ok", "change": change, "fit": fit}, now="07:12")
    assert _to(a) == want
    assert all(not p["note"] for p in a["proposals"])
    # It is the same when the AI lists them under fit as well.
    assert _to(says(client, {"say": "Ok", "change": change, "fit": {**fit, "codes": [code["Laundry"], code["Dishes"], *rest]}}, now="07:12")) == want


def test_keeping_the_order(client, says):
    a, b = _task(client, "Long", minutes=90), _task(client, "Short", minutes=15)
    codes = [f"T{a}", f"T{b}"]
    assert _to(says(client, {"say": "Ok", "fit": {"codes": codes}}, busy=[DENTIST])) == {"Long": (DAY, "16:00"), "Short": (DAY, "14:05")}
    assert _to(says(client, {"say": "Ok", "fit": {"codes": codes, "in_order": True}}, busy=[DENTIST])) == {"Long": (DAY, "16:00"), "Short": (DAY, "17:30")}


def test_someday_that_does_not_fit_stays(client, says):
    a = _task(client, "Shed", day=None, minutes=600)
    assert says(client, {"say": "Too big.", "fit": [f"T{a}"]})["proposals"] == []


def test_what_the_ai_sees(client, says):
    _task(client, "Ironing", time="09:00", minutes=30, priority=1)
    _task(client, "Late one", day="2027-01-02")
    hidden = _ok(client.post("/api/projects", json={"name": "Secret", "show_tasks": "project"}), 201)["id"]
    _task(client, "Hidden", project_id=hidden)
    says(client, {"say": "Hello"}, "One", "Two", "Three", busy=[DENTIST, {"title": "Holiday", "day": NEXT}],
         proposals=[{"op": "add", "title": "Buy milk", "to": {"day": DAY, "time": "17:00"}}])
    system, *talk = says.asked[-1]
    text = system["content"]
    assert [m["role"] for m in talk] == ["user", "assistant", "user"]
    assert "Ironing; 09:00, 30 min; low priority; its time has passed" in text
    assert "It is now 14:02." in text and "15:00-16:00 Dentist" in text and "all day Holiday" in text
    assert "Sat 2027-01-02 Late one" in text
    assert "- add Buy milk: 2027-01-05, 17:00" in text
    assert "Hidden" not in text


def test_answers_that_make_no_sense(client, says):
    for bad in ("I can't do JSON", {"say": ""}, [1, 2]):
        says.asked.clear()
        r = client.post("/api/day-helper", json={"now": "10:00", "messages": []}, headers=HEAD)
        assert r.status_code == 422
        with pytest.raises(AssertionError, match="502"):
            says(client, bad)
    odd = says(client, {"say": "Hm", "later": "soon", "change": {"code": 1}, "fit": 3, "done": "T1", "add": [{"title": "Ok", "time": "25:00", "minutes": "x"}]})
    assert _to(odd) == {"Ok": (DAY, None)}
