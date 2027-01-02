import json

import pytest

from app import organizer_ai, plants

from .test_accounts import _login

URL = "/api/organizer"


@pytest.fixture
def c(client):
    client.headers["X-Local-Date"] = "2027-01-01"
    return client


def ok(r, code=200):
    assert r.status_code == code, r.text
    return r.json()


def place(c, name, parent=None, **more):
    return ok(c.post(f"{URL}/places", json={"name": name, "parent_id": parent, **more}), 201)["places"][-1]["id"]


def things(c, *names, at=None):
    return [t["id"] for t in ok(c.post(f"{URL}/things", json={"names": list(names), "place_id": at}), 201)["things"][-len(names):]]


def where(answer):
    return {t["name"]: t["place_id"] for t in answer["things"]}


@pytest.fixture
def says(monkeypatch):
    """What the AI answers, and what it was asked."""
    asked = []

    def answer(value):
        async def chat(messages, model=None, translate=True):
            asked.append(messages[-1]["content"])
            return json.dumps(value)

        monkeypatch.setattr(plants, "chat", chat)
        return asked

    return answer


def test_moving_a_box_moves_what_is_in_it(c):
    hall, attic = place(c, "Hallway"), place(c, "Attic", traits=["hot", "far", "hot"])
    closet = place(c, "Closet", hall, width_cm=90)
    box = place(c, "Blue box", closet)
    things(c, "Drill", " Tape measure ", at=box)
    got = ok(c.patch(f"{URL}/places/{box}", json={"parent_id": attic}))
    assert where(got) == {"Drill": box, "Tape measure": box}
    assert got["places"][1]["traits"] == ["hot", "far"]
    # Never inside itself, or inside what it holds.
    assert c.patch(f"{URL}/places/{hall}", json={"parent_id": closet}).status_code == 422
    assert c.patch(f"{URL}/places/{hall}", json={"parent_id": hall}).status_code == 422
    # Null takes a size away, and makes it a room.
    p = ok(c.patch(f"{URL}/places/{closet}", json={"width_cm": None, "parent_id": None, "name": None}))["places"][2]
    assert (p["name"], p["width_cm"], p["parent_id"]) == ("Closet", None, None)


def test_deleting_a_place_keeps_what_is_in_it(c):
    hall = place(c, "Hallway")
    closet = place(c, "Closet", hall)
    shelf = place(c, "Shelf", closet)
    things(c, "Scarf", at=closet)
    got = ok(c.delete(f"{URL}/places/{closet}"))
    assert where(got) == {"Scarf": hall}
    assert [(p["id"], p["parent_id"]) for p in got["places"]] == [(hall, None), (shelf, hall)]
    got = ok(c.delete(f"{URL}/places/{hall}"))
    assert where(got) == {"Scarf": None} and got["places"][0]["parent_id"] is None


def test_lending_notes_the_day(c):
    [drill] = things(c, "Drill")
    t = ok(c.patch(f"{URL}/things/{drill}", json={"lent_to": " Anna "}))["things"][0]
    assert (t["lent_to"], t["lent_on"]) == ("Anna", "2027-01-01")
    t = ok(c.patch(f"{URL}/things/{drill}", json={"lent_to": "", "leaving": "sell"}))["things"][0]
    assert (t["lent_to"], t["lent_on"], t["leaving"]) == ("", None, "sell")
    assert c.patch(f"{URL}/things/{drill}", json={"leaving": "burn"}).status_code == 422
    assert c.patch(f"{URL}/things/{drill}", json={"name": "  "}).status_code == 422
    assert ok(c.delete(f"{URL}/things/{drill}"))["things"] == []


def test_packing(c):
    attic = place(c, "Attic")
    ids = things(c, "Star", "Lights", "Skis")
    got = ok(c.post(f"{URL}/pack", json={"thing_ids": ids[:2], "name": "Christmas", "icon": "🎄", "parent_id": attic}), 201)
    box = got["places"][-1]
    assert (box["name"], box["parent_id"], box["tidied_on"]) == ("Christmas", attic, "2027-01-01")
    got = ok(c.post(f"{URL}/pack", json={"thing_ids": ids[2:], "into": attic}), 201)
    assert where(got) == {"Star": box["id"], "Lights": box["id"], "Skis": attic}
    assert c.post(f"{URL}/pack", json={"thing_ids": ids}).status_code == 422
    assert c.post(f"{URL}/pack", json={"thing_ids": [999], "into": attic}).status_code == 404


def test_sorting_into_boxes(c, says):
    attic = place(c, "Attic", traits=["hot"])
    star, lights, skis, drill = things(c, "Star", "Lights", "Skis", "Drill")
    things(c, "Old radio")
    got = ok(c.get(URL))
    c.patch(f"{URL}/things/{got['things'][-1]['id']}", json={"leaving": "give"})
    asked = says({"summary": "By season.", "boxes": [
        {"name": "Christmas", "icon": "🎄", "things": [star, str(lights), 999], "place": attic, "new_box": True, "why": "Once a year."},
        # A thing in two boxes stays in the first; a place that was made up is left open.
        {"name": "Sports", "icon": "box", "things": [star, skis], "place": 999, "new_box": False},
        {"name": "Empty", "things": [999], "place": attic},
        "nonsense",
    ]})
    plan = ok(c.post(f"{URL}/sort", json={"wish": "no tools upstairs"}))
    assert [(b["name"], b["thing_ids"], b["place_id"], b["straight"]) for b in plan["boxes"]] == [
        ("Christmas", [star, lights], attic, False), ("Sports", [skis], None, False),
    ]
    assert plan["boxes"][1]["icon"] == "📦" and plan["left"] == [drill]
    assert "Attic (hot in summer)" in asked[0] and "no tools upstairs" in asked[0]
    # What's leaving the house needs no box.
    assert "Old radio" not in asked[0]
    # Nothing was moved.
    assert set(where(ok(c.get(URL))).values()) == {None}
    says({"boxes": []})
    assert c.post(f"{URL}/sort", json={}).status_code == 502


def test_nothing_to_sort_and_no_ai(c):
    assert c.post(f"{URL}/sort", json={}).status_code == 422
    things(c, "Drill")
    assert ok(c.get(URL))["ai"] is False
    assert c.post(f"{URL}/sort", json={}).status_code == 502


def test_storage_ideas_and_a_picture(c, says):
    hall = place(c, "Hallway")
    closet = place(c, "Closet", hall, width_cm=90, height_cm=200)
    things(c, "Shoes", at=closet)
    png = b"\x89PNG\r\n\x1a\nsmall"
    assert c.post(f"{URL}/places/{closet}/pictures", content=b"<svg/>", headers={"Content-Type": "image/svg+xml"}).status_code == 415
    pic = ok(c.post(f"{URL}/places/{closet}/pictures", content=png, headers={"Content-Type": "image/png"}), 201)["pictures"][0]["id"]
    assert c.get(f"{URL}/pictures/{pic}").content == png
    asked = says({"summary": "Use the height.", "ideas": [{"title": "Shoe rack", "text": "Low down.", "buy": "Rack, at most 88 cm wide"}, {"text": "no title"}]})
    got = ok(c.post(f"{URL}/suggest", json={"place_id": closet, "look": True, "budget": "free"}))
    assert [i["title"] for i in got["ideas"]] == ["Shoe rack"]
    assert "90 wide, 200 high" in asked[0][0]["text"] and "Shoes" in asked[0][0]["text"]
    assert asked[0][1]["image_url"]["url"].startswith("data:image/png;base64,")
    idea = ok(c.post(f"{URL}/ideas", json={"place_id": closet, **got["ideas"][0]}), 201)["ideas"][0]
    assert ok(c.patch(f"{URL}/ideas/{idea['id']}", json={"done": True}))["ideas"][0]["done"] is True
    # The place takes its picture and ideas along.
    got = ok(c.delete(f"{URL}/places/{closet}"))
    assert got["pictures"] == got["ideas"] == [] and c.get(f"{URL}/pictures/{pic}").status_code == 404


def test_starters_know_the_rooms_from_cleaning(c):
    c.post("/api/cleaning/rooms", json={"name": "Our kitchen", "icon": "🍳", "kind": "kitchen"})
    c.post("/api/cleaning/rooms", json={"name": "attic", "icon": "🕸️"})
    names = [r["name"] for r in ok(c.get(f"{URL}/starters"))["rooms"]]
    assert names[:2] == ["Our kitchen", "attic"]
    assert "Kitchen" not in names and "Attic" not in names and "Basement" in names


def test_private_and_gone_with_the_account(c):
    hall = place(c, "Hallway")
    [drill] = things(c, "Drill", at=hall)
    uid = ok(c.post("/api/users", json={"username": "anna", "password": "anna-password"}), 201)["id"]
    anna = _login(c, "anna", "anna-password")
    assert ok(c.get(URL, headers=anna))["places"] == []
    assert c.patch(f"{URL}/things/{drill}", json={"name": "Mine"}, headers=anna).status_code == 404
    assert c.post(f"{URL}/things", json={"names": ["x"], "place_id": hall}, headers=anna).status_code == 404
    assert c.post(f"{URL}/places", json={"name": "Attic"}, headers=anna).status_code == 201
    assert c.delete(f"/api/users/{uid}").status_code == 204
    assert len(ok(c.get(URL))["places"]) == 1


def test_the_overhaul(c):
    hall, attic = place(c, "Hallway"), place(c, "Attic")
    closet = place(c, "Closet", hall)
    got = ok(c.post(f"{URL}/plan", json={"place_ids": [closet, attic, closet], "start": "2027-01-02", "every_days": 14}), 201)
    by = {p["id"]: p for p in got["places"]}
    assert (by[closet]["planned_on"], by[attic]["planned_on"], by[hall]["planned_on"]) == ("2027-01-02", "2027-01-16", None)
    tasks = {t["title"]: t for t in c.get("/api/tasks").json()}
    assert set(tasks) == {"Go through: Hallway > Closet", "Go through: Attic"}
    # Planning again moves the same tasks.
    c.post(f"{URL}/plan", json={"place_ids": [attic], "start": "2027-02-01"})
    assert len(c.get("/api/tasks").json()) == 2
    # Ticking the task is going through the place, and the other way round.
    c.patch(f"/api/tasks/{by[closet]['task_id']}", json={"done": True})
    p = ok(c.get(URL))["places"][2]
    assert p["tidied_on"] and p["planned_on"] is None
    p = ok(c.put(f"{URL}/places/{attic}/tidied", json={"done": True}))["places"][1]
    assert p["tidied_on"] and p["task_id"] is None
    assert all(t["done"] for t in c.get("/api/tasks").json())
    for x in (closet, attic):
        got = ok(c.put(f"{URL}/places/{x}/tidied", json={"done": False}))
    assert [p["tidied_on"] for p in got["places"]] == [None] * 3


def test_out_of_the_house(c):
    attic = place(c, "Attic")
    radio, lamp = things(c, "Radio", "Lamp", at=attic)
    assert c.post(f"{URL}/gone", json={"thing_ids": [radio]}).status_code == 422
    c.patch(f"{URL}/things/{radio}", json={"leaving": "give"})
    got = ok(c.post(f"{URL}/gone", json={"thing_ids": [radio]}))
    assert got["gone"] == {"year": 2027, "sell": 0, "give": 1, "toss": 0}
    assert where(got) == {"Lamp": attic}
    assert call(c, "find_things", query="radio") == []
    got = ok(c.post(f"{URL}/gone", json={"thing_ids": [radio], "gone": False}))
    assert got["gone"]["give"] == 0 and "Radio" in where(got)
    # A bag straight onto the pile; and a new year counts afresh.
    bag = ok(c.post(f"{URL}/things", json={"names": ["Bag of clothes"], "leaving": "toss"}), 201)["things"][-1]
    ok(c.post(f"{URL}/gone", json={"thing_ids": [bag["id"]]}))
    c.headers["X-Local-Date"] = "2028-01-02"
    assert ok(c.get(URL))["gone"] == {"year": 2028, "sell": 0, "give": 0, "toss": 0}


def test_help_deciding(c, says):
    radio, letters = things(c, "Radio", "Letters")
    says({"verdicts": [
        {"thing": radio, "do": "Give", "why": "You have two."}, {"thing": radio, "do": "toss"}, {"thing": 999, "do": "toss"},
        {"thing": letters, "do": "keep", "why": "Only you can tell."},
    ]})
    got = ok(c.post(f"{URL}/decide", json={"thing_ids": [radio, letters]}))["verdicts"]
    assert [(v["thing_id"], v["leaving"]) for v in got] == [(radio, "give"), (letters, "")]
    says({"verdicts": [{"thing": radio, "do": "burn"}]})
    assert c.post(f"{URL}/decide", json={"thing_ids": [radio]}).status_code == 502


def call(c, tool, **args):
    r = c.post("/mcp", json={"jsonrpc": "2.0", "id": 1, "method": "tools/call", "params": {"name": tool, "arguments": args}}).json()["result"]
    return r["isError"] if r.get("isError") else json.loads(r["content"][0]["text"])


def test_an_assistant_can_ask_where_things_are(c):
    hall = place(c, "Hallway")
    box = place(c, "Blue box", place(c, "Closet", hall))
    [drill] = things(c, "Drill", at=box)
    found = call(c, "find_things", query="drill")
    assert found[0]["where"] == "Hallway > Closet > Blue box"
    assert call(c, "put_thing", id=drill, place="closet") == {"where": "Hallway > Closet"}
    assert call(c, "put_thing", name="Ladder", place="hallway")["where"] == "Hallway"
    assert call(c, "put_thing", name="Ladder", place="moon") is True
    assert [t["name"] for t in call(c, "find_things", query="closet")] == ["Drill"]


def test_paths_survive_a_loop():
    from app.organizer_models import StoragePlace

    a, b = StoragePlace(id=1, name="A", parent_id=2, user_id=1), StoragePlace(id=2, name="B", parent_id=1, user_id=1)
    assert organizer_ai.paths([a, b]) == {1: "B > A", 2: "A > B"}


def test_a_room_knows_its_floor(c):
    names = {"Attic": "attic", "Loftet": "ground", "Loft": "attic", "Kælder": "basement", "Garage": "outside", "屋根裏": "attic",
             "Stue": "ground", "Upstairs bathroom": "upstairs", "Værelse 1. sal": "upstairs", "Havestue": "ground", "Balcón": "outside"}
    for name in names:
        place(c, name)
    rooms = ok(c.get(URL))["places"]
    assert {p["name"]: p["floor"] for p in rooms} == names
    # The person knows better than the name, and a closet has no floor of its own.
    assert ok(c.patch(f"{URL}/places/{rooms[1]['id']}", json={"floor": "attic"}))["places"][1]["floor"] == "attic"
    closet = place(c, "Basement closet", rooms[0]["id"])
    assert ok(c.get(URL))["places"][-1]["floor"] == ""
    assert ok(c.patch(f"{URL}/places/{closet}", json={"parent_id": None}))["places"][-1]["floor"] == "basement"
    assert {r["name"]: r["floor"] for r in ok(c.get(f"{URL}/starters"))["rooms"]}["Shed"] == "outside"


def spots(answer):
    return {p["name"]: (p["floor"], p["at_col"], p["at_row"], p["wide"], p["high"]) for p in ok(answer)["places"] if p["parent_id"] is None}


def test_arrange_the_house(c):
    hall, kitchen, living = (place(c, n) for n in ("Hallway", "Kitchen", "Living room"))
    shelf = place(c, "Shelf", hall)
    # Two beside each other, and the last one gets a row of its own.
    assert spots(c.get(URL)) == {"Hallway": ("ground", 0, 0, 3, 1), "Kitchen": ("ground", 3, 0, 3, 1), "Living room": ("ground", 0, 1, 6, 1)}
    at = lambda i, col, row, wide, high=1, floor="ground": {"id": i, "floor": floor, "at_col": col, "at_row": row, "wide": wide, "high": high}
    rooms = [at(hall, 4, 0, 2), at(kitchen, 0, 0, 4, 2), at(living, 0, 5, 6, floor="upstairs")]
    assert ok(c.get(URL))["places"][3]["wide"] == 0
    now = spots(c.put(f"{URL}/house", json={"rooms": rooms}))
    # Nothing hangs in the air: an empty row above goes away.
    assert now == {"Hallway": ("ground", 4, 0, 2, 1), "Kitchen": ("ground", 0, 0, 4, 2), "Living room": ("upstairs", 0, 0, 6, 1)}
    # A new room fills a free spot, and doesn't move the others.
    place(c, "Office")
    assert spots(c.get(URL)) == now | {"Office": ("ground", 0, 2, 6, 1)}
    # Saving a room without changing its floor leaves it there; another floor gives it a free spot, never on top of one.
    assert spots(c.patch(f"{URL}/places/{hall}", json={"name": "Hall", "floor": "ground"}))["Hall"] == ("ground", 4, 0, 2, 1)
    assert spots(c.patch(f"{URL}/places/{hall}", json={"floor": "upstairs"}))["Hall"] == ("upstairs", 0, 1, 6, 1)
    # Two on the same spot, as from two devices at once: one goes below.
    both = spots(c.put(f"{URL}/house", json={"rooms": [at(hall, 0, 0, 3), at(kitchen, 1, 0, 3)]}))
    assert (both["Hall"], both["Kitchen"]) == (("ground", 0, 0, 3, 1), ("ground", 1, 1, 3, 1))
    for bad in (at(hall, 4, 0, 3), at(hall, 0, 0, 1), at(hall, 0, 0, 3, 4), at(shelf, 0, 0, 3), at(hall, 0, 0, 3, floor="")):
        assert c.put(f"{URL}/house", json={"rooms": [bad]}).status_code == 422
    assert c.put(f"{URL}/house", json={"rooms": [at(9999, 0, 0, 3)]}).status_code == 404
