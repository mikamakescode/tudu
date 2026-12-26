"""Gather's checklists and lengths, and the helper: what it asks, suggests, and what is done with it."""

import json
import sqlite3

import pytest

from app import gather_ai
from app import plants as ai
from app.config import settings

TODAY = {"X-Local-Date": "2027-01-01"}


def _ok(r, code=200):
    assert r.status_code == code, r.text
    return r.json() if r.content else None


def _make(client, **extra):
    return _ok(client.post("/api/gatherings", json={"title": "Birthday", "start_date": "2027-02-06", "start_time": "15:00", **extra}, headers=TODAY), 201)


def _tasks(client, g):
    return {t["title"]: t for t in client.get("/api/tasks").json() if t["gathering_id"] == g["id"]}


@pytest.fixture
def says(monkeypatch):
    """Sets what the AI answers next, and keeps what it was asked."""
    asked = []
    answers = []
    monkeypatch.setattr(settings, "ai_url", "http://ai.lan/v1")

    async def chat(messages, model=None):
        asked.append(messages)
        a = answers.pop(0)
        return a if isinstance(a, str) else json.dumps(a)

    monkeypatch.setattr(ai, "chat", chat)
    return type("Says", (), {"asked": asked, "answers": answers})


def _ask(client, *words, code=200, **more):
    messages = [{"me": i % 2 == 0, "text": w} for i, w in enumerate(words)]
    return _ok(client.post("/api/gather-helper", json={"messages": messages, **more}, headers=TODAY), code)


# ---------- Lengths and checklists ----------

def test_lengths(client):
    g = _make(client)
    url = f"/api/gatherings/{g['id']}/moments"
    m = _ok(client.post(url, json={"title": "Dinner", "time": "18:00", "minutes": 90, "who": "Anna"}), 201)["moments"][0]
    assert (m["end_time"], m["minutes"], m["who"], m["done"]) == ("19:30", 90, "Anna", False)

    def change(**f):
        x = _ok(client.patch(f"{url}/{m['id']}", json=f))["moments"][0]
        return x["time"], x["end_time"], x["minutes"]

    assert change(time="19:00") == ("19:00", "20:30", 90)
    assert change(end_time="20:00") == ("19:00", "20:00", 60)
    assert change(time="23:30") == ("23:30", "00:30", 60)
    # An older app sends everything it knows, but no length.
    assert change(title="Dinner", time="18:00", end_time="18:45") == ("18:00", "18:45", 45)
    assert change(time="18:00", end_time=None, minutes=30) == ("18:00", "18:30", 30)
    assert change(time=None) == (None, None, 30)
    assert change(time="12:00") == ("12:00", "12:30", 30)
    assert change(minutes=None) == ("12:00", None, None)
    assert _ok(client.patch(f"{url}/{m['id']}", json={"done": True}))["moments"][0]["done"] is True


def test_flight_keeps_its_days(client):
    g = _make(client, end_date="2027-02-08")
    url = f"/api/gatherings/{g['id']}/moments"
    m = _ok(client.post(url, json={"title": "Night train", "time": "22:00", "day": "2027-02-06", "end_day": "2027-02-07", "end_time": "07:00"}), 201)["moments"][0]
    assert m["minutes"] is None
    m = _ok(client.patch(f"{url}/{m['id']}", json={"time": "23:00"}))["moments"][0]
    assert (m["end_time"], m["minutes"]) == ("07:00", None)


def test_running_late(client):
    g = _make(client)
    url = f"/api/gatherings/{g['id']}/moments"
    for title, time in (("Arrive", "15:00"), ("Coffee", "15:30"), ("Cake", "16:30"), ("Bye", "23:50"), ("Sometime", None)):
        g = _ok(client.post(url, json={"title": title, "time": time, "minutes": 20}), 201)
    ids = {m["title"]: m["id"] for m in g["moments"]}
    g = _ok(client.patch(f"{url}/{ids['Bye']}", json={"time": "18:00"}))
    g = _ok(client.post(f"{url}/{ids['Coffee']}/shift", json={"minutes": 15}))
    assert {m["title"]: m["time"] for m in g["moments"]} == {"Arrive": "15:00", "Coffee": "15:45", "Cake": "16:45", "Bye": "18:15", "Sometime": None}
    assert next(m for m in g["moments"] if m["title"] == "Cake")["end_time"] == "17:05"
    assert client.post(f"{url}/{ids['Bye']}/shift", json={"minutes": 600}).status_code == 422
    assert client.post(f"{url}/{ids['Sometime']}/shift", json={"minutes": 5}).status_code == 422


def test_checklists(client):
    g = _make(client)
    url = f"/api/gatherings/{g['id']}"
    other = _make(client)
    g = _ok(client.post(f"{url}/lists", json={"title": "The morning of"}), 201)
    on = g["lists"][0]["id"]
    for t in ("Chairs", "Balloons", "Music"):
        g = _ok(client.post(f"{url}/checks", json={"list_id": on, "title": t, "time": "10:00", "minutes": 20}), 201)
    checks = g["lists"][0]["checks"]
    assert [c["title"] for c in checks] == ["Chairs", "Balloons", "Music"]
    g = _ok(client.patch(f"{url}/checks/{checks[2]['id']}", json={"position": 0.5, "done": True, "who": "Per"}))
    assert [(c["title"], c["done"]) for c in g["lists"][0]["checks"]] == [("Music", True), ("Chairs", False), ("Balloons", False)]
    # Not on somebody else's list.
    assert client.post(f"/api/gatherings/{other['id']}/checks", json={"list_id": on, "title": "x"}).status_code == 404

    _ok(client.post(f"{url}/template", json={"name": "Party"}), 204)
    key = next(t["key"] for t in client.get("/api/gatherings/templates").json() if t["mine"])
    copy = _make(client, template=key)
    assert [(c["title"], c["minutes"], c["done"], c["who"]) for c in copy["lists"][0]["checks"]][0] == ("Music", 20, False, "")

    assert _ok(client.delete(f"{url}/lists/{on}"))["lists"] == []
    _ok(client.delete(url), 204)


def test_older_events_get_checklists(tmp_path):
    from app.db import init_engine

    db = f"sqlite:///{tmp_path / 'old.db'}"
    init_engine(db).dispose()
    with sqlite3.connect(tmp_path / "old.db") as c:
        c.execute("INSERT INTO gathering (id, title, icon, kind, place, notes, currency, invite_host, invite_text, invite_question, ask_people, ask_diet,"
                  " show_guests, show_programme, status, parts, sharers, created_at, updated_at)"
                  " VALUES (1, 'Old', '', 'party', '', '', '', '', '', '', 1, 1, 0, 0, 'planning', 'todo,notes', '[]', '2026-01-01', '2026-01-01')")
        c.execute("PRAGMA user_version = 2")
    init_engine(db).dispose()
    init_engine(db).dispose()
    with sqlite3.connect(tmp_path / "old.db") as c:
        assert c.execute("SELECT parts FROM gathering").fetchone()[0] == "todo,notes,lists"


# ---------- The helper: a new event ----------

def test_no_ai(client, monkeypatch):
    monkeypatch.setattr(settings, "ai_url", "")
    assert _ok(client.get("/api/gather-helper")) == {"ready": False}
    assert "TUDU_AI_URL" in _ask(client, "A party", code=502)["detail"]


def test_questions(client, says):
    assert _ok(client.get("/api/gather-helper")) == {"ready": True}
    says.answers += [
        {"say": "When is it?", "choices": ["Saturday 6 February", "I don't know yet", 5], "event": {"title": "Ida turns 8", "icon": "cake", "kind": "party"}},
        {"say": "How many are coming?", "event": {"start_date": "2027-02-06", "start_time": "14.00", "end_date": "2027-02-06"}, "enough": False},
        {"say": "Lovely, I'll draft it.", "enough": True, "choices": ["x"], "event": {"start_date": "2020-01-01"}},
        {"event": {}},
    ]
    a = _ask(client, "My daughter turns 8")
    assert (a["say"], a["choices"], a["enough"]) == ("When is it?", ["Saturday 6 February", "I don't know yet"], False)
    assert (a["event"]["title"], a["event"]["icon"]) == ("Ida turns 8", "")
    a = _ask(client, "My daughter turns 8", "When is it?", "The 6th of February at 2", event=a["event"])
    assert (a["event"]["title"], a["event"]["start_date"], a["event"]["start_time"], a["event"]["end_date"]) == ("Ida turns 8", "2027-02-06", "14:00", "")
    a = _ask(client, "x", event=a["event"])
    # A day in the past is a mistake.
    assert a["enough"] and a["choices"] == [] and a["event"]["start_date"] == "2027-02-06"
    assert _ask(client, "x")["enough"], "without a question it goes on"
    assert "Friday 2027-01-01" in says.asked[0][0]["content"]
    # After a few questions it gets on with it, without asking the AI.
    n = len(says.asked)
    assert _ask(client, *["x"] * 9)["enough"] and len(says.asked) == n


PLAN = {
    "say": "Start with the hall.",
    "event": {"title": "Ida turns 8", "icon": "🎂", "kind": "party", "start_date": "2027-02-06", "start_time": "14:00"},
    "add": {
        "tasks": [{"title": "Order the cake", "days": -14, "minutes": 15}, {"title": "order the cake"}, {"title": "Fetch the cake", "days": 0, "time": "10:00", "minutes": "20"}, {"days": 3}, 7],
        "checklists": [{"name": "Set up", "items": [{"title": "Chairs", "time": "12:00", "minutes": 20}, "Balloons"]}, {"name": "Empty"}],
        "programme": [{"title": "Games", "time": "14:30", "minutes": 45, "who": "Per"}, {"title": "Cake", "time": "nonsense"}],
        "dishes": [{"title": "Pizza", "course": "main", "contains": ["gluten", "milk", "love"], "ingredients": ["2 kg flour", "Cheese"], "cook_min": 15}],
        "supplies": [{"title": "Juice", "amount": "4 litres"}],
        "costs": [{"title": "Hall", "estimate": None}],
        "nonsense": [1],
    },
}


def test_draft_becomes_an_event(client, says):
    says.answers += [PLAN]
    a = _ask(client, "Ida turns 8", draft=True)
    assert a["say"] == "Start with the hall."
    assert [(p["part"], p["list"], p["text"], p["detail"]) for p in a["proposals"]] == [
        ("tasks", "", "Order the cake", "2 weeks before · 15 min"),
        ("tasks", "", "Fetch the cake", "on the day · 10:00 · 20 min"),
        ("moments", "", "Games", "14:30 · 45 min · Per"),
        ("moments", "", "Cake", ""),
        ("checks", "Set up", "Chairs", "12:00 · 20 min"),
        ("checks", "Set up", "Balloons", ""),
        ("dishes", "", "Pizza", "main · 2 kg flour, Cheese · has gluten, milk"),
        ("supplies", "", "Juice", "4 litres"),
        ("costs", "", "Hall", ""),
    ]
    assert a["parts"] == ["todo", "lists", "guests", "supplies", "budget", "menu", "programme", "notes"]
    e = a["event"]
    # The person leaves something out.
    keep = [p for p in a["proposals"] if p["text"] != "Balloons"]
    g = _ok(client.post("/api/gatherings", headers=TODAY, json={
        "title": e["title"], "icon": e["icon"], "kind": e["kind"], "start_date": e["start_date"], "start_time": e["start_time"], "parts": a["parts"], "proposals": keep,
    }), 201)
    assert g["icon"] == "🎂" and [c["title"] for c in g["lists"][0]["checks"]] == ["Chairs"]
    assert [(m["title"], m["end_time"]) for m in g["moments"]] == [("Games", "15:15"), ("Cake", None)]
    assert g["dishes"][0]["contains"] == ["gluten", "milk"] and g["supplies"][0]["amount"] == "4 litres"
    t = _tasks(client, g)
    assert (t["Order the cake"]["due_date"], t["Order the cake"]["duration_min"]) == ("2027-01-23", 15)
    assert (t["Fetch the cake"]["due_date"], t["Fetch the cake"]["due_time"]) == ("2027-02-06", "10:00")


def test_draft_again_and_days(client, says):
    trip = {"event": {"title": "Skagen", "kind": "trip"}, "add": {"programme": [{"title": "Drive", "day": 0}, {"title": "Beach", "day": 1}]}}
    says.answers += [trip, {"add": {}}]
    a = _ask(client, "Skagen", "Here", "More beach", draft=True, plan=[{"part": "moments", "text": "Drive", "fields": {}}])
    assert "- moments: Drive" in says.asked[0][0]["content"]
    assert a["proposals"][1]["detail"] == "day 2"
    make = {"title": "Skagen", "parts": a["parts"], "proposals": a["proposals"]}
    g = _ok(client.post("/api/gatherings", json=make), 201)
    assert [m["title"] for m in g["moments"]] == ["Drive", "Day 2: Beach"]
    g = _ok(client.post("/api/gatherings", json={**make, "start_date": "2027-07-01", "end_date": "2027-07-03"}), 201)
    assert [m["day"] for m in g["moments"]] == [None, "2027-07-02"]
    assert "didn't come up with a plan" in _ask(client, "x", draft=True, code=502)["detail"]


# ---------- The helper: an event that is being planned ----------

def _party(client):
    g = _make(client, plan=[{"title": "Order the cake", "days": -14}, {"title": "Book", "days": -30}])
    url = f"/api/gatherings/{g['id']}"
    client.post(f"{url}/guests", json={"name": "Anna", "reply": "yes", "diet": ["nuts"], "note": "Sits by the door"})
    client.post(f"{url}/moments", json={"title": "Dinner", "time": "18:00", "minutes": 60})
    client.post(f"{url}/moments", json={"title": "Taxi", "time": "23:00", "ref": "SECRET1"})
    client.post(f"{url}/costs", json={"title": "Hall", "phone": "12345678"})
    on = client.post(f"{url}/lists", json={"title": "Set up"}).json()["lists"][0]["id"]
    client.post(f"{url}/checks", json={"list_id": on, "title": "Chairs"})
    client.post(f"{url}/supplies", json={"title": "Wine", "amount": "3 bottles"})
    client.post(f"{url}/dishes", json={"title": "Pie", "contains": ["nuts"]})
    return _ok(client.get(url)), url


def test_suggest_apply_undo(client, says):
    g, url = _party(client)
    before = _tasks(client, g)
    dinner, taxi = (next(m["id"] for m in g["moments"] if m["title"] == t) for t in ("Dinner", "Taxi"))
    chairs, wine, pie = g["lists"][0]["checks"][0]["id"], g["supplies"][0]["id"], g["dishes"][0]["id"]
    cake = before["Order the cake"]["id"]
    says.answers.append({
        "say": "Anna can't have the pie.", "choices": ["What else?"],
        "add": {"checklists": [{"name": "Set up", "items": ["chairs", "Lamps"]}, {"name": "Ask the venue", "items": ["Parking"]}], "supplies": ["wine", "Candles"], "tasks": ["Order the cake"],
                "packing": ["Bag"]},
        "change": [
            {"code": "EVENT", "start_time": "16:00", "start_date": "2027-02-13", "place": ""},
            {"code": f"P{dinner}", "time": "19:00", "minutes": 60}, {"code": f"P{taxi}", "time": "20:00"}, {"code": f"S{wine}", "amount": "3 bottles"},
            {"code": f"T{cake}", "days": -7, "minutes": 10}, {"code": "P9999", "time": "10:00"}, "junk",
        ],
        "remove": [f"D{pie}", f"T{cake}", "S999", {"code": f"C{chairs}"}],
    })
    a = _ask(client, "Is it all right?", gathering_id=g["id"])
    system = says.asked[0][0]["content"]
    assert "SECRET1" not in system and "12345678" not in system
    assert "Guest: Anna, coming, no nuts" in system and f"P{dinner} Dinner · 18:00 · 1 h" in system and f"T{cake} Order the cake · 2 weeks before" in system
    assert [(p["op"], p["part"], p["text"], p["detail"], p["before"]) for p in a["proposals"]] == [
        ("change", "event", "Day", "2027-02-13", "2027-02-06"),
        ("change", "event", "Time", "16:00", "15:00"),
        ("change", "moments", "Dinner", "19:00 · 1 h", "18:00 · 1 h"),
        ("change", "tasks", "Order the cake", "1 week before · 10 min", "2 weeks before"),
        ("remove", "dishes", "Pie", "has nuts", ""),
        ("remove", "checks", "Chairs", "", ""),
        ("add", "checks", "Lamps", "", ""),
        ("add", "checks", "Parking", "", ""),
        ("add", "supplies", "Candles", "", ""),
        ("add", "packing", "Bag", "", ""),
    ]
    # Asking changes nothing.
    assert _ok(client.get(url))["moments"] == g["moments"]

    done = _ok(client.post(f"{url}/apply", json={"proposals": a["proposals"]}, headers=TODAY))
    n = done["gathering"]
    assert (n["start_date"], n["start_time"]) == ("2027-02-13", "16:00")
    assert next(m for m in n["moments"] if m["title"] == "Dinner")["end_time"] == "20:00"
    assert [(x["title"], [c["title"] for c in x["checks"]]) for x in n["lists"]] == [("Set up", ["Lamps"]), ("Ask the venue", ["Parking"])]
    assert n["dishes"] == [] and "packing" in n["parts"]
    t = _tasks(client, g)["Order the cake"]
    assert (t["due_date"], t["duration_min"], t["gathering_days"]) == ("2027-02-06", 10, -7)

    back = _ok(client.post(f"{url}/apply", json={"proposals": done["undo"]}, headers=TODAY))["gathering"]

    def bare(x):
        """Without the numbers: what is put back is a new line."""
        if isinstance(x, dict):
            return {k: bare(v) for k, v in x.items() if k not in ("id", "list_id", "updated_at", "position")}
        return [bare(v) for v in x] if isinstance(x, list) else x

    assert bare(back) == bare(g)
    t = _tasks(client, g)
    assert {k: (v["due_date"], v["duration_min"], v["gathering_days"]) for k, v in t.items()} == {
        k: (v["due_date"], v["duration_min"], v["gathering_days"]) for k, v in before.items()}


def test_apply_checks_what_it_gets(client, says):
    g, url = _party(client)
    other, _ = _party(client)
    mine = g["supplies"][0]["id"]

    def go(code=200, **p):
        return _ok(client.post(f"{url}/apply", json={"proposals": [p]}, headers=TODAY), code)

    go(422, part="members", fields={"title": "x"})
    go(422, part="supplies", fields={"title": ""})
    go(422, part="moments", fields={"title": "x", "time": "99:00"})
    go(422, op="change", part="tasks", id=next(iter(_tasks(client, g).values()))["id"], fields={"time": "25:00"})
    # Lines of another event, and what is gone, are left alone.
    assert go(op="remove", part="supplies", id=other["supplies"][0]["id"])["undo"] == []
    assert len(_ok(client.get(f"/api/gatherings/{other['id']}"))["supplies"]) == 1
    # Only what the helper may change of the event.
    assert go(op="change", part="event", fields={"status": "cancelled", "user_id": 5})["gathering"]["status"] == "planning"
    # A failure halfway changes nothing.
    r = client.post(f"{url}/apply", json={"proposals": [{"op": "remove", "part": "supplies", "id": mine}, {"part": "dishes", "fields": {}}]})
    assert r.status_code == 422 and len(_ok(client.get(url))["supplies"]) == 1


def test_only_your_own(client, says):
    g, url = _party(client)
    client.post("/api/users", json={"username": "bob", "password": "bobpass1"})
    token = client.post("/api/login", json={"username": "bob", "password": "bobpass1"}).json()["token"]
    bob = {"Authorization": f"Bearer {token}"}
    assert client.post("/api/gather-helper", json={"messages": [{"text": "hi"}], "gathering_id": g["id"]}, headers=bob).status_code == 404
    assert client.post(f"{url}/apply", json={"proposals": [{"part": "supplies", "fields": {"title": "x"}}]}, headers=bob).status_code == 404


def test_just_an_answer(client, says):
    g, _ = _party(client)
    says.answers += [{"say": "Yes, that works."}, {}]
    a = _ask(client, "Is an hour enough?", gathering_id=g["id"])
    assert (a["say"], a["proposals"]) == ("Yes, that works.", [])
    assert "no answer this time" in _ask(client, "And?", gathering_id=g["id"], code=502)["detail"]


def test_overlaps_are_worked_out():
    def view(*rows):
        return gather_ai.PlanView(lines={f"P{i}": ("moments", "", day, {"title": t, "time": at, "minutes": m}) for i, (day, t, at, m) in enumerate(rows, 1)})

    late = view((0, "Dinner", "18:45", 90), (0, "Drinks", "18:00", 60), (0, "Games", "20:15", 120), (1, "Breakfast", "09:00", None), (0, "Sometime", None, 30))
    assert late.clock() == ["\nBy the clock:", "P1 Dinner starts 15 min before P2 Drinks ends"]
    assert late.text().endswith("P1 Dinner starts 15 min before P2 Drinks ends")
    assert view((0, "Drinks", "18:00", 60), (0, "Dinner", "19:00", 90)).clock()[1:] == ["Nothing in the programme overlaps."]
    assert view((0, "Drinks", None, 60)).clock() == []


@pytest.mark.parametrize("ingredients, contains", [
    ("romaine\ncroutons\nparmesan\nanchovies", ["gluten", "milk", "fish"]),
    ("500 g hvedemel\n3 æg\n2 dl fløde\n100 g hasselnødder", ["gluten", "milk", "egg", "nuts"]),
    ("400 ml coconut milk\nrice noodles\nbutternut squash\n1 eggplant\nnutmeg\nsalt and pepper", []),
    ("gluten-free flour\nvegan butter\nnøddefri chokolade", []),
    ("dairy-free bread\nvegan sausage rolls\nalmond milk", ["gluten", "nuts"]),
    ("200 g bacon\n1 dl red wine", ["meat", "pork", "alcohol"]),
])
def test_ingredients_give_away_what_is_in_it(ingredients, contains):
    assert gather_ai.fields_of("dishes", {"title": "Dish", "contains": [], "ingredients": ingredients.split("\n")}).get("contains", []) == contains


def test_what_the_ai_says_is_in_it_stays():
    assert gather_ai.fields_of("dishes", {"title": "Dish", "contains": ["soy"], "ingredients": ["1 egg"]})["contains"] == ["egg", "soy"]
    # A change that doesn't touch the ingredients leaves the rest alone.
    assert gather_ai.fields_of("dishes", {"title": "Cheese cake"}) == {"title": "Cheese cake"}
