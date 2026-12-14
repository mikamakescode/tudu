from datetime import date, timedelta

H = {"X-Local-Date": "2026-12-14"}
TODAY = date(2026, 12, 14)


def _item(state, key):
    return next(i for s in state["sections"] for i in s["items"] if i["key"] == key)


def _section(state, key):
    return next(s for s in state["sections"] if s["key"] == key)


def test_checklist_from_the_pamphlet(client):
    s = client.get("/api/prepare", headers=H).json()
    keys = [x["key"] for x in s["sections"]]
    assert keys[:3] == ["water", "food", "foodlist"]
    water = _item(s, "water")
    assert water["target"] == 9 and water["unit"] == "L" and water["page"] == 6
    assert _item(s, "cash")["target"] == 250
    assert _section(s, "pets")["applies"] is False
    assert s["progress"]["done"] == 0 and s["progress"]["total"] > 30
    assert s["source"]["isbn"] == "978-87-85665-01-0"
    assert any(n["number"] == "112" for n in s["numbers"])
    # Asking again doesn't add the lines twice.
    again = client.get("/api/prepare", headers=H).json()
    assert sum(len(x["items"]) for x in again["sections"]) == sum(len(x["items"]) for x in s["sections"])


def test_household_scales_amounts_and_pets(client):
    s = client.patch("/api/prepare/household", json={"people": 3, "pets": 1, "p4": "P4 København 96,5",
                                                      "contacts": [{"name": "Mor", "number": "12 34 56 78"}, {"name": "", "number": ""}]},
                     headers=H).json()
    assert _item(s, "water")["target"] == 27
    assert _item(s, "tinned-veg")["target"] == 4500
    assert _section(s, "pets")["applies"] is True
    assert s["household"]["contacts"] == [{"name": "Mor", "number": "12 34 56 78"}]
    assert s["household"]["p4"] == "P4 København 96,5"


def test_amount_ticks_off_when_enough(client):
    s = client.get("/api/prepare", headers=H).json()
    w = _item(s, "water")
    s = client.patch(f"/api/prepare/items/{w['id']}", json={"amount": 6}, headers=H).json()
    assert _item(s, "water")["have"] is False
    s = client.patch(f"/api/prepare/items/{w['id']}", json={"amount": 10}, headers=H).json()
    assert _item(s, "water")["have"] is True
    assert s["progress"]["done"] == 1


def test_expiry_makes_a_swap_reminder(client):
    s = client.get("/api/prepare", headers=H).json()
    w = _item(s, "water")
    exp = TODAY + timedelta(days=100)
    s = client.patch(f"/api/prepare/items/{w['id']}", json={"expires": exp.isoformat()}, headers=H).json()
    tasks = [t for t in client.get("/api/tasks").json() if t["prep_item_id"] == w["id"]]
    assert len(tasks) == 1
    t = tasks[0]
    assert t["due_date"] == (exp - timedelta(days=30)).isoformat()
    assert "drinking water" in t["title"]
    project = next(p for p in client.get("/api/projects").json() if p["id"] == t["project_id"])
    assert project["kind"] == "prepare"
    # A new date moves the same reminder.
    soon = TODAY + timedelta(days=10)
    s = client.patch(f"/api/prepare/items/{w['id']}", json={"expires": soon.isoformat()}, headers=H).json()
    assert _item(s, "water")["status"] == "soon"
    tasks = [t for t in client.get("/api/tasks").json() if t["prep_item_id"] == w["id"] and not t["done"]]
    assert len(tasks) == 1 and tasks[0]["due_date"] == TODAY.isoformat()
    # Clearing the date removes it.
    client.patch(f"/api/prepare/items/{w['id']}", json={"expires": None}, headers=H)
    assert not [t for t in client.get("/api/tasks").json() if t["prep_item_id"] == w["id"]]


def test_expired_status(client):
    s = client.get("/api/prepare", headers=H).json()
    m = _item(s, "medicine")
    s = client.patch(f"/api/prepare/items/{m['id']}", json={"expires": "2026-12-01"}, headers=H).json()
    assert _item(s, "medicine")["status"] == "expired"


def test_check_reminder_repeats(client):
    s = client.get("/api/prepare", headers=H).json()
    pb = _item(s, "powerbank")
    client.patch(f"/api/prepare/items/{pb['id']}", json={"check_months": 3}, headers=H)
    t = next(t for t in client.get("/api/tasks").json() if t["prep_item_id"] == pb["id"])
    assert t["recurrence"] == "monthly" and t["recur_every"] == 3 and t["due_date"] == "2027-03-14"
    client.patch(f"/api/tasks/{t['id']}", json={"done": True}, headers=H)
    open_ = [x for x in client.get("/api/tasks").json() if x["prep_item_id"] == pb["id"] and not x["done"]]
    assert len(open_) == 1 and open_[0]["due_date"] == "2027-06-14"
    # Hiding the item stops its reminders.
    client.patch(f"/api/prepare/items/{pb['id']}", json={"hidden": True}, headers=H)
    assert not [x for x in client.get("/api/tasks").json() if x["prep_item_id"] == pb["id"] and not x["done"]]


def test_own_items(client):
    s = client.post("/api/prepare/items", json={"section": "power", "title": "Gas for the camping stove"}, headers=H).json()
    mine = next(i for i in _section(s, "power")["items"] if i["custom"])
    assert mine["title"] == "Gas for the camping stove"
    s = client.delete(f"/api/prepare/items/{mine['id']}", headers=H).json()
    assert not [i for i in _section(s, "power")["items"] if i["custom"]]
    w = _item(s, "water")
    assert client.delete(f"/api/prepare/items/{w['id']}").status_code == 422
    assert client.post("/api/prepare/items", json={"section": "nope", "title": "x"}).status_code == 422
