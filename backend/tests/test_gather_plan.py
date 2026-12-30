"""Gather's plans, money, menu, packing, planning together, and the invitation."""

import pytest

from app import push

TODAY = {"X-Local-Date": "2027-01-01"}


@pytest.fixture(autouse=True)
def sent(monkeypatch):
    out = []
    monkeypatch.setattr(push, "send_to", lambda session, user_id, payload: out.append((user_id, payload())))
    return out


def _make(client, **extra):
    r = client.post("/api/gatherings", json={"title": "Birthday", "start_date": "2027-02-06", **extra}, headers=TODAY)
    assert r.status_code == 201, r.text
    return r.json()


def _tasks(client, g, headers=None):
    return {t["title"]: t for t in client.get("/api/tasks", headers=headers).json() if t["gathering_id"] == g["id"]}


def _bob(client):
    bob_id = client.post("/api/users", json={"username": "bob", "password": "bobpass1"}).json()["id"]
    token = client.post("/api/login", json={"username": "bob", "password": "bobpass1"}).json()["token"]
    return bob_id, {"Authorization": f"Bearer {token}"}


def _ok(r, code=200):
    assert r.status_code == code, r.text
    return r.json() if r.content else None


# ---------- Switches ----------

def test_parts(client):
    old = _make(client)
    assert old["parts"] == ["todo", "lists", "guests", "supplies", "budget", "programme", "notes"]
    url = f"/api/gatherings/{old['id']}"
    client.post(f"{url}/guests", json={"name": "Anna"})
    g = _ok(client.patch(url, json={"parts": ["packing", "todo"]}))
    # Switched off is hidden, not deleted.
    assert g["parts"] == ["todo", "packing"] and len(g["guests"]) == 1
    assert client.patch(url, json={"parts": ["nonsense"]}).status_code == 422
    assert _ok(client.patch(url, json={"parts": []}))["parts"] == []
    assert "menu" in _make(client, template="dinner")["parts"]


# ---------- The plan ----------

def test_plan_dates_itself_and_moves(client):
    g = _make(client, plan=[{"title": "Book", "days": -90}, {"title": "Invite", "days": -14}, {"title": "Thank", "days": 2}, {"title": "Whenever"}])
    url = f"/api/gatherings/{g['id']}"
    t = _tasks(client, g)
    # What should have been done three months before is for today.
    assert [t[x]["due_date"] for x in ("Book", "Invite", "Thank", "Whenever")] == ["2027-01-01", "2027-01-23", "2027-02-08", None]
    client.patch(f"/api/tasks/{t['Book']['id']}", json={"done": True})
    # Picking another day by hand counts from there.
    client.patch(f"/api/tasks/{t['Invite']['id']}", json={"due_date": "2027-01-27"})
    mine = _ok(client.post("/api/tasks", json={"title": "Own", "gathering_id": g["id"], "due_date": "2027-01-10"}), 201)
    _ok(client.patch(url, json={"start_date": "2027-02-13"}, headers=TODAY))
    t = _tasks(client, g)
    assert t["Invite"]["due_date"] == "2027-02-03" and t["Thank"]["due_date"] == "2027-02-15"
    assert t["Book"]["due_date"] == "2027-01-01"  # done, so left alone
    assert t["Own"]["due_date"] == "2027-01-10" and mine["gathering_days"] is None
    # No day, no due dates; a day again, and they're back.
    _ok(client.patch(url, json={"start_date": None}, headers=TODAY))
    assert _tasks(client, g)["Thank"]["due_date"] is None
    _ok(client.patch(url, json={"start_date": "2027-03-01"}, headers=TODAY))
    assert _tasks(client, g)["Thank"]["due_date"] == "2027-03-03"


def test_templates(client):
    found = _ok(client.get("/api/gatherings/templates"))
    assert {"wedding", "trip", "birthday"} <= {t["key"] for t in found if t["what"] == "plan"}
    assert any(t["what"] == "packing" and "Passport or ID" in t["packing"] for t in found)

    g = _make(client, template="birthday", start_time="14:00", plan=[{"title": "Cake", "days": -3}])
    assert [m["time"] for m in g["moments"]] == ["14:00", "15:00", "16:00"]
    url = f"/api/gatherings/{g['id']}"
    client.post(f"{url}/dishes", json={"title": "Soup", "contains": ["milk"], "cook_min": 30})
    client.post(f"{url}/supplies", json={"title": "Balloons", "cost": 40})
    client.post(f"{url}/costs", json={"title": "Hall", "category": "Place", "estimate": 1000, "due_date": "2027-02-01"})
    client.post(f"{url}/guests", json={"name": "Anna"})
    client.post(f"{url}/template", json={"name": "Our birthdays"})
    client.post(f"{url}/template", json={"name": "Our birthdays"})
    mine = [t for t in _ok(client.get("/api/gatherings/templates")) if t["mine"]]
    assert len(mine) == 1 and mine[0]["plan"] == [{"title": "Cake", "days": -3, "time": None, "minutes": None}]  # not the payment
    g = _make(client, title="Next year", template=mine[0]["key"], plan=mine[0]["plan"], start_date="2028-02-06")
    assert g["dishes"][0]["contains"] == ["milk"] and g["supplies"][0]["cost"] is None and g["guests"] == []
    assert g["costs"][0]["estimate"] == 1000 and g["costs"][0]["due_date"] is None

    _, bob = _bob(client)
    assert not [t for t in _ok(client.get("/api/gatherings/templates", headers=bob)) if t["mine"]]
    assert client.post("/api/gatherings", json={"title": "x", "template": mine[0]["key"]}, headers=bob).status_code == 404
    assert client.delete(f"/api/gatherings/templates/{mine[0]['key']}", headers=bob).status_code == 404
    assert client.delete(f"/api/gatherings/templates/{mine[0]['key']}").status_code == 204


def test_all_templates_work(client):
    for t in _ok(client.get("/api/gatherings/templates")):
        if t["what"] == "plan":
            g = _make(client, template=t["key"], kind=t["kind"], plan=t["plan"], start_time="15:00", start_date="2028-06-10")
            assert g["parts"] == t["parts"]
        else:
            g = _make(client)
            assert len(_ok(client.post(f"/api/gatherings/{g['id']}/packing/use", json={"key": t["key"]}))["packing"]) == len(t["packing"])


# ---------- Money ----------

def test_budget_and_payment_task(client):
    g = _make(client)
    url = f"/api/gatherings/{g['id']}"
    g = _ok(client.post(f"{url}/costs", json={
        "title": "Caterer", "category": "Food", "estimate": 5000, "deposit": 1000, "due_date": "2027-01-20", "remind_at": "2027-01-20T08:00:00Z"}), 201)
    cost = g["costs"][0]
    task = _tasks(client, g)["Pay: Caterer"]
    assert task["due_date"] == "2027-01-20" and task["remind_at"] == "2027-01-20T08:00:00Z"
    client.post(f"{url}/supplies", json={"title": "Balloons", "cost": 50})
    g = _ok(client.patch(f"{url}/costs/{cost['id']}", json={"deposit_paid": True, "actual": 5500, "due_date": "2027-01-22"}))
    assert g["totals"]["expected"] == 5550 and g["totals"]["paid"] == 1000
    assert {c["category"]: c["expected"] for c in g["totals"]["categories"]} == {"Food": 5500, "Things to get": 50}
    assert _tasks(client, g)["Pay: Caterer"]["due_date"] == "2027-01-22"
    # Ticking the task pays it, and the other way round.
    client.patch(f"/api/tasks/{task['id']}", json={"done": True})
    g = _ok(client.get(url))
    assert g["costs"][0]["paid"] and g["totals"]["paid"] == 5500
    _ok(client.patch(f"{url}/costs/{cost['id']}", json={"paid": False}))
    assert not _tasks(client, g)["Pay: Caterer"]["done"]
    _ok(client.patch(f"{url}/costs/{cost['id']}", json={"due_date": None}))
    assert "Pay: Caterer" not in _tasks(client, g)
    _ok(client.patch(f"{url}/costs/{cost['id']}", json={"due_date": "2027-01-25"}))
    _ok(client.delete(f"{url}/costs/{cost['id']}"))
    assert _tasks(client, g) == {}


def test_settling_up(client):
    g = _make(client)
    url = f"/api/gatherings/{g['id']}"
    client.patch(url, json={"sharers": ["Anna", "Bo", "Cy", "Anna"]})
    client.post(f"{url}/costs", json={"title": "Cabin", "actual": 900, "paid": True, "paid_by": "Anna"})
    client.post(f"{url}/costs", json={"title": "Not paid yet", "actual": 700, "paid_by": "Anna"})
    g = _ok(client.post(f"{url}/supplies", json={"title": "Food", "cost": 300, "paid_by": "Bo"}), 201)
    assert g["sharers"] == ["Anna", "Bo", "Cy"]
    assert [(s["from_name"], s["to_name"], s["amount"]) for s in g["settle"]] == [("Cy", "Anna", 400), ("Bo", "Anna", 100)]
    assert _ok(client.patch(url, json={"sharers": ["Anna"]}))["settle"] == []


# ---------- Menu ----------

def test_menu(client):
    g = _make(client, start_time="18:00")
    url = f"/api/gatherings/{g['id']}"
    client.post(f"{url}/guests", json={"name": "Vera", "diet": ["vegetarian"], "reply": "yes"})
    client.post(f"{url}/guests", json={"name": "Nils", "diet": ["nuts", "milk"]})
    client.post(f"{url}/guests", json={"name": "Away", "diet": ["vegan"], "reply": "no"})
    roast = {"title": "Roast", "contains": ["meat", "milk"], "prep_min": 30, "cook_min": 120, "rest_min": 20, "ingredients": "Beef\n- Butter\n\nbeef"}
    client.post(f"{url}/dishes", json=roast)
    g = _ok(client.post(f"{url}/dishes", json={"title": "Mousse", "prep_min": 20, "rest_min": 1440, "ingredients": "Butter\nChocolate"}), 201)
    assert g["dishes"][0]["clashes"] == [{"name": "Vera", "avoids": ["meat"]}, {"name": "Nils", "avoids": ["milk"]}]
    steps = [(s["time"], s["days_before"], s["text"]) for s in g["cooking"]]
    assert steps == [
        ("17:40", 1, "Start on Mousse"), ("18:00", 1, "Mousse is ready to rest or cool"),
        ("15:10", 0, "Start on Roast"), ("15:40", 0, "Cook Roast"), ("17:40", 0, "Roast is ready to rest or cool"),
    ]
    assert _ok(client.patch(url, json={"serve_time": "19:00"}))["cooking"][-1]["time"] == "18:40"
    g = _ok(client.post(f"{url}/shopping"))
    assert [s["title"] for s in g["supplies"]] == ["Beef", "Butter", "Chocolate"]
    assert len(_ok(client.post(f"{url}/shopping", params={"dish_id": g["dishes"][0]["id"]}))["supplies"]) == 3
    assert client.post(f"{url}/dishes", json={"title": "x", "contains": ["dust"]}).status_code == 422
    # Leaving a time empty is fine, and null doesn't break what must have a value.
    g = _ok(client.patch(f"{url}/dishes/{g['dishes'][0]['id']}", json={"cook_min": None, "title": None}))
    assert g["dishes"][0]["cook_min"] is None and g["dishes"][0]["title"] == "Roast"


# ---------- Trips ----------

def test_trip(client):
    g = _make(client, kind="trip", end_date="2027-02-08")
    url = f"/api/gatherings/{g['id']}"
    client.post(f"{url}/moments", json={"title": "Hotel", "kind": "stay", "day": "2027-02-06", "end_day": "2027-02-08", "ref": "ABC"})
    client.post(f"{url}/moments", json={"title": "Museum", "kind": "place", "idea": True})
    assert client.post(f"{url}/moments", json={"title": "x", "day": "2027-02-08", "end_day": "2027-02-07"}).status_code == 422
    g = _ok(client.patch(url, json={"start_date": "2027-02-13"}))
    assert (g["moments"][0]["day"], g["moments"][0]["end_day"]) == ("2027-02-13", "2027-02-15")
    assert g["moments"][1]["idea"] and g["moments"][1]["day"] is None

    _ok(client.post(f"{url}/packing", json={"title": "Passport or ID"}), 201)
    g = _ok(client.post(f"{url}/packing/use", json={"key": "city"}))
    assert [p["title"] for p in g["packing"]].count("Passport or ID") == 1
    assert client.post(f"{url}/packing/save", json={"name": "Ours"}).status_code == 204
    other = _make(client, title="Again", kind="trip")
    key = next(t["key"] for t in _ok(client.get("/api/gatherings/templates")) if t["mine"])
    assert len(_ok(client.post(f"/api/gatherings/{other['id']}/packing/use", json={"key": key}))["packing"]) == len(g["packing"])
    assert client.post(f"{url}/packing/use", json={"key": "wedding"}).status_code == 404


# ---------- Planning together ----------

def test_planning_together(client, sent):
    g = _make(client, plan=[{"title": "Cake", "days": -3}, {"title": "Music", "days": -2}])
    url = f"/api/gatherings/{g['id']}"
    bob_id, bob = _bob(client)
    assert client.get(url, headers=bob).status_code == 404
    g = _ok(client.put(f"{url}/members", json={"user_ids": [bob_id]}))
    assert [m["username"] for m in g["members"]] == ["admin", "bob"] and sent[-1][0] == bob_id
    his = _ok(client.get("/api/gatherings", headers=bob))[0]
    assert not his["mine"] and {t["title"] for t in his["others_tasks"]} == {"Cake", "Music"}
    # He can change the plan, but not delete it or choose who is in it.
    _ok(client.post(f"{url}/guests", json={"name": "Dora"}, headers=bob), 201)
    assert client.delete(url, headers=bob).status_code == 403
    assert client.put(f"{url}/members", json={"user_ids": []}, headers=bob).status_code == 403

    cake = _tasks(client, g)["Cake"]
    label = _ok(client.post("/api/labels", json={"name": "food"}), 201)
    client.patch(f"/api/tasks/{cake['id']}", json={"label_ids": [label["id"]]})
    g = _ok(client.patch(f"{url}/tasks/{cake['id']}", json={"user_id": bob_id}))
    assert [t["username"] for t in g["others_tasks"]] == ["bob"] and sent[-1][1]["task"] == cake["id"]
    assert "Cake" not in _tasks(client, g) and _tasks(client, g, bob)["Cake"]["label_ids"] == []
    assert _ok(client.patch(f"{url}/tasks/{cake['id']}", json={"done": True}))["others_tasks"][0]["done"]
    assert client.patch(f"{url}/tasks/{cake['id']}", json={"user_id": 999}).status_code == 422

    assert client.post(f"{url}/leave").status_code == 409
    assert client.post(f"{url}/leave", headers=bob).status_code == 204
    assert client.get(url, headers=bob).status_code == 404
    assert "Cake" in _tasks(client, g)


def test_deleting_people_and_shared_plans(client):
    g = _make(client, plan=[{"title": "Cake"}])
    url = f"/api/gatherings/{g['id']}"
    bob_id, bob = _bob(client)
    client.put(f"{url}/members", json={"user_ids": [bob_id]})
    client.patch(f"{url}/tasks/{_tasks(client, g)['Cake']['id']}", json={"user_id": bob_id})
    # Bob keeps his task when the plan goes.
    assert client.delete(url).status_code == 204
    left = _ok(client.get("/api/tasks", headers=bob))
    assert [(t["title"], t["gathering_id"]) for t in left] == [("Cake", None)]
    # And everything of Bob's goes with his account.
    his = _ok(client.post("/api/gatherings", json={"title": "Bob's", "template": "wedding", "tasks": ["a"]}, headers=bob), 201)
    client.post(f"/api/gatherings/{his['id']}/link", headers=bob)
    client.post(f"/api/gatherings/{his['id']}/template", json={"name": "t"}, headers=bob)
    assert client.delete(f"/api/users/{bob_id}").status_code == 204


# ---------- The invitation ----------

@pytest.fixture
def guest(client):
    """Someone without an account."""
    from fastapi.testclient import TestClient

    from app.open_routes import open_app

    return TestClient(open_app())


def _invite(client, **extra):
    g = _make(client, parts=["guests", "invite", "supplies", "programme"], place="Home", **extra)
    g = _ok(client.post(f"/api/gatherings/{g['id']}/link"))
    return g, f"/api/gatherings/{g['id']}", f"/api/open/{g['link']['token']}"


def test_invitation(client, guest, sent):
    g, url, page = _invite(client, notes="Secret", invite_text="Come!", budget=5000)
    client.post(f"{url}/guests", json={"name": "Anna", "note": "difficult"})
    client.post(f"{url}/moments", json={"title": "Dinner", "ref": "SECRET-REF", "time": "18:00"})
    seen = _ok(guest.get(page))
    assert seen["kind"] == "invitation" and seen["data"]["text"] == "Come!" and seen["data"]["me"] is None
    # Nothing private is shown.
    text = guest.get(page).text
    assert "Secret" not in text and "difficult" not in text and "Anna" not in text and "Dinner" not in text and "5000" not in text
    assert seen["data"]["host"] == ""  # not "admin"
    client.patch(url, json={"show_programme": True, "show_guests": True, "invite_host": "Freja"})
    assert _ok(guest.get(page))["data"]["host"] == "Freja"
    text = guest.get(page).text
    assert "Dinner" in text and "SECRET-REF" not in text

    r = _ok(guest.post(f"{page}/answer", json={"name": " anna ", "reply": "yes", "people": 2, "diet": ["nuts"], "message": "Yay"}))
    key = {"X-Open-Key": r["key"]}
    assert r["page"]["data"]["me"]["people"] == 2 and r["page"]["data"]["coming"] == [{"name": "anna", "people": 2}]
    guests = _ok(client.get(url))["guests"]
    # The Anna who was on the list already, not a second one.
    assert len(guests) == 1 and guests[0]["reply"] == "yes" and guests[0]["diet"] == ["nuts"] and guests[0]["message"] == "Yay"
    assert sent[-1][1]["body"] == "anna (2) is coming."
    # The same name again is somebody else; only the key changes an answer.
    _ok(guest.post(f"{page}/answer", json={"name": "Anna", "reply": "no"}))
    _ok(guest.post(f"{page}/answer", json={"name": "Anna P", "reply": "maybe"}, headers=key))
    assert [(x["name"], x["reply"]) for x in _ok(client.get(url))["guests"]] == [("Anna P", "maybe"), ("Anna", "no")]
    assert guest.post(f"{page}/answer", json={"name": "x", "people": 21}).status_code == 422
    assert guest.post(f"{page}/answer", json={"name": "  ", "reply": "yes"}).status_code == 422

    client.patch(url, json={"status": "cancelled"})
    assert guest.post(f"{page}/answer", json={"name": "Late", "reply": "yes"}).status_code == 409
    # Switched off, or the link stopped: gone, but the answers stay.
    client.patch(url, json={"status": "planning", "parts": ["guests"]})
    assert guest.get(page).status_code == 404
    assert guest.post(f"{page}/answer", json={"name": "x", "reply": "yes"}).status_code == 404
    client.patch(url, json={"parts": ["guests", "invite"]})
    g = _ok(client.delete(f"{url}/link"))
    assert g["link"] is None and len(g["guests"]) == 2 and guest.get(page).status_code == 404


def test_personal_link(client, guest):
    g, url, page = _invite(client)
    g = _ok(client.post(f"{url}/guests", json={"name": "Anna and Per", "people": 2}), 201)
    key = {"X-Open-Key": g["guests"][0]["key"]}
    me = _ok(guest.get(page, headers=key))["data"]["me"]
    assert me["name"] == "Anna and Per" and not me["answered"]
    _ok(guest.post(f"{page}/answer", json={"name": "Anna and Per", "reply": "yes", "people": 2}, headers=key))
    assert [x["reply"] for x in _ok(client.get(url))["guests"]] == ["yes"]


def test_bringing_things(client, guest):
    g, url, page = _invite(client)
    for body in ({"title": "Salad", "wanted": True}, {"title": "Surprise"}, {"title": "Bread", "wanted": True, "who": "Me"}):
        g = _ok(client.post(f"{url}/supplies", json=body), 201)
    bring = _ok(guest.get(page))["data"]["bring"]
    assert [(b["title"], b["taken"]) for b in bring] == [("Salad", False), ("Bread", True)]
    salad = {"supply_id": bring[0]["id"], "bring": True}
    assert guest.post(f"{page}/bring", json=salad).status_code == 403
    a, b = ({"X-Open-Key": _ok(guest.post(f"{page}/answer", json={"name": n, "reply": "yes"}))["key"]} for n in ("A", "B"))
    assert _ok(guest.post(f"{page}/bring", json=salad, headers=a))["data"]["bring"][0]["mine"]
    assert guest.post(f"{page}/bring", json=salad, headers=b).status_code == 409
    _ok(guest.post(f"{page}/bring", json={**salad, "bring": False}, headers=b))
    assert _ok(client.get(url))["supplies"][0]["who"] == "A"
    # Not coming after all: it's free again. What isn't offered can't be picked.
    _ok(guest.post(f"{page}/answer", json={"name": "A", "reply": "no"}, headers=a))
    assert _ok(client.get(url))["supplies"][0]["who"] == ""
    assert guest.post(f"{page}/bring", json={"supply_id": g["supplies"][1]["id"], "bring": True}, headers=b).status_code == 404


def test_voting_for_a_day(client, guest):
    g, url, page = _invite(client, start_date=None, plan=[{"title": "Shop", "days": -1}])
    for day in ("2027-03-06", "2027-03-05"):
        g = _ok(client.post(f"{url}/dates", json={"day": day, "time": "18:00"}), 201)
    fri, sat = g["dates"]
    assert fri["day"] == "2027-03-05"
    _ok(guest.post(f"{page}/answer", json={"name": "A", "votes": {fri["id"]: "yes", sat["id"]: "no", 999: "yes"}}))
    r = _ok(guest.post(f"{page}/answer", json={"name": "B", "votes": {fri["id"]: "maybe"}}))
    seen = r["page"]["data"]["dates"][0]
    assert (seen["yes"], seen["maybe"], seen["mine"]) == (1, 1, "maybe")
    assert "A" not in [d.get("name") for d in r["page"]["data"]["dates"]]
    g = _ok(client.get(url))
    assert g["dates"][0]["yes"] == ["A"] and g["dates"][1]["no"] == ["A"] and g["guests"][0]["reply"] == "invited"
    g = _ok(client.post(f"{url}/dates/{fri['id']}/pick", headers=TODAY))
    assert (g["start_date"], g["start_time"]) == ("2027-03-05", "18:00")
    assert [x["reply"] for x in g["guests"]] == ["yes", "maybe"]
    assert _tasks(client, g)["Shop"]["due_date"] == "2027-03-04"
    assert _ok(guest.get(page))["data"]["dates"] == []
    # Taking a guest or a day away takes its votes along.
    g = _ok(client.delete(f"{url}/guests/{g['guests'][0]['id']}"))
    assert g["dates"][0]["yes"] == []
    assert len(_ok(client.delete(f"{url}/dates/{sat['id']}"))["dates"]) == 1
