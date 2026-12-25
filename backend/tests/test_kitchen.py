"""The Kitchen tab, against a small stand-in for PantryNanny."""

import json
from datetime import date, timedelta
from uuid import uuid4

import httpx
import pytest

from app import pantry

TODAY = date.today()


class FakePantry:
    """Enough of PantryNanny's API: docs/api-contract.md in its repository."""

    def __init__(self):
        self.tokens = set()
        self.items = []
        self.meals = []
        self.down = False
        self.asked = []
        self.missing_asked = None

    def add(self, name, **extra):
        item = {"id": str(uuid4()), "version": 1, "name": name, "quantity": 1.0, "unit": None, "note": None, "store": None, "checked": False, **extra}
        self.items.append(item)
        return item

    def __call__(self, req: httpx.Request) -> httpx.Response:
        if self.down:
            raise httpx.ConnectError("no")
        path, body = req.url.path, json.loads(req.content) if req.content else {}
        self.asked.append((req.method, path))
        if path == "/api/auth/token":
            if body["password"] != "right":
                return httpx.Response(401, json={"detail": "Wrong username or password"})
            token = f"t{len(self.tokens) + 1}"
            self.tokens.add(token)
            return httpx.Response(200, json={"token": token, "me": {"household": {"id": "h", "name": "Home"}}})
        token = req.headers.get("Authorization", "").removeprefix("Bearer ")
        if token not in self.tokens:
            return httpx.Response(401, json={"detail": "Not authenticated"})
        if path == "/api/auth/logout":
            self.tokens.discard(token)
            return httpx.Response(200, json={"ok": True})
        if path == "/api/meal-plan":
            start = date.fromisoformat(req.url.params["start"])
            end = start + timedelta(days=int(req.url.params["days"]))
            return httpx.Response(200, json=[m for m in self.meals if start <= date.fromisoformat(m["day"]) < end])
        if path == "/api/meal-plan/shopping" or path.startswith("/api/recipes/") and path.endswith("/shopping"):
            self.missing_asked = body
            self.add("cream", note="Lasagne")
            return httpx.Response(200, json={"added": ["cream"], "skipped": ["salt"]})
        if path.startswith("/api/recipes/"):
            return httpx.Response(200, json={"id": path.rsplit("/", 1)[1], "minutes": 60, "servings": 4})
        if path == "/api/shopping" and req.method == "GET":
            return httpx.Response(200, json=self.items)
        if path == "/api/shopping":
            return httpx.Response(201, json=self.add(**body))
        if path == "/api/shopping/clear-checked":
            self.items = [i for i in self.items if not i["checked"]]
            return httpx.Response(200, json={"removed": 1})
        item = next((i for i in self.items if path == f"/api/shopping/{i['id']}"), None)
        if item is None:
            return httpx.Response(404, json={"detail": "Shopping item not found"})
        if req.method == "DELETE":
            self.items.remove(item)
            return httpx.Response(204)
        if set(body) != {"checked"} and req.headers.get("If-Match") != str(item["version"]):
            return httpx.Response(428, json={"detail": "If-Match header is required"})
        item.update(body, version=item["version"] + 1)
        return httpx.Response(200, json=item)


@pytest.fixture
def fake(monkeypatch):
    fake = FakePantry()
    monkeypatch.setattr(pantry, "transport", httpx.MockTransport(fake))
    pantry._minutes.clear()
    return fake


LOGIN = {"url": "https://pantry.example.org/plan", "username": "anna", "password": "right"}


@pytest.fixture
def c(client, fake):
    r = client.post("/api/kitchen/connection", json=LOGIN)
    assert r.status_code == 200, r.text
    return client


def member(client, name="ben"):
    user = client.post("/api/users", json={"username": name, "password": "password1"}).json()
    token = client.post("/api/login", json={"username": name, "password": "password1"}).json()["token"]
    return user["id"], {"Authorization": f"Bearer {token}"}


def test_not_connected(client, fake):
    assert client.get("/api/kitchen").json()["connected"] is False
    assert client.post("/api/kitchen/items", json={"items": [{"text": "milk"}]}).status_code == 409
    assert fake.asked == []


def test_connecting(client, fake):
    wrong = client.post("/api/kitchen/connection", json={**LOGIN, "password": "wrong"})
    # Never 401: the apps would take that as being logged out of Tudu.
    assert wrong.status_code == 422 and "user name and password" in wrong.json()["detail"]
    assert client.post("/api/kitchen/connection", json={**LOGIN, "url": "ftp://x"}).status_code == 422
    got = client.post("/api/kitchen/connection", json=LOGIN).json()
    assert (got["url"], got["username"], got["household"]) == ("https://pantry.example.org", "anna", "Home")
    assert "right" not in json.dumps(got) and "token" not in json.dumps(got)
    # Connecting again hands the old token back.
    client.post("/api/kitchen/connection", json=LOGIN)
    assert len(fake.tokens) == 1
    assert client.delete("/api/kitchen/connection").json()["url"] == ""
    assert fake.tokens == set()
    assert client.get("/api/kitchen").json()["connected"] is False


def test_not_a_pantrynanny(client, monkeypatch):
    for answer in (httpx.Response(200, text="<html>"), httpx.Response(404, json={}), httpx.Response(301, headers={"Location": "https://new.example.org"})):
        monkeypatch.setattr(pantry, "transport", httpx.MockTransport(lambda r, a=answer: a))
        r = client.post("/api/kitchen/connection", json=LOGIN)
        assert r.status_code == 502, r.text
    assert "new.example.org" in r.json()["detail"]


def test_dinners(c, fake):
    recipe = str(uuid4())
    base = {"servings": 4, "note": None, "cooked_at": None, "recipe_title": None, "title": None, "recipe_id": None}
    fake.meals = [
        {**base, "id": "a", "day": TODAY.isoformat(), "slot": "dinner", "recipe_id": recipe, "recipe_title": "Lasagne", "missing": 1, "missing_items": ["cream"]},
        {**base, "id": "b", "day": TODAY.isoformat(), "slot": "breakfast", "title": "Porridge", "missing": None, "missing_items": None},
        {**base, "id": "c", "day": (TODAY + timedelta(days=30)).isoformat(), "slot": "dinner", "title": "Far away", "missing": None},
    ]
    meals = c.get("/api/kitchen").json()["meals"]
    assert [m["title"] for m in meals] == ["Porridge", "Lasagne"]
    assert meals[1]["url"] == f"https://pantry.example.org/recipes/{recipe}"
    assert (meals[1]["minutes"], meals[1]["missing"]) == (60, ["cream"])
    c.get("/api/kitchen")
    assert fake.asked.count(("GET", f"/api/recipes/{recipe}")) == 1
    got = c.post("/api/kitchen/missing", json={"start": TODAY.isoformat(), "days": 7}).json()
    assert (got["added"], got["skipped"], got["items"][0]["name"]) == (["cream"], ["salt"], "cream")
    assert fake.missing_asked == {"start": TODAY.isoformat(), "days": 7}
    # Its things are on the list now, so asking for the week again doesn't buy for it twice.
    assert c.post("/api/kitchen/missing", json={"start": TODAY.isoformat(), "days": 7}).json()["added"] == []
    soup = str(uuid4())
    for n in (1, 2):
        fake.meals.append({**base, "id": str(uuid4()), "day": (TODAY + timedelta(days=n)).isoformat(), "slot": "dinner", "recipe_id": soup, "recipe_title": "Soup", "servings": 2 * n})
    c.post("/api/kitchen/missing", json={"start": TODAY.isoformat(), "days": 7})
    assert fake.asked.count(("POST", f"/api/recipes/{soup}/shopping")) == 1 and fake.missing_asked == {"servings": 6}
    # Or for one meal only.
    fake.meals[0]["id"] = one = str(uuid4())
    assert c.post("/api/kitchen/missing", json={"start": TODAY.isoformat(), "meal_id": one}).json()["added"] == ["cream"]
    assert fake.asked.count(("POST", f"/api/recipes/{recipe}/shopping")) == 1 and fake.missing_asked == {"servings": 4}
    assert c.post("/api/kitchen/missing", json={"start": TODAY.isoformat(), "meal_id": str(uuid4())}).status_code == 404


def test_the_list(c, fake):
    fake.add("Milk", quantity=2.0, unit="l", store="Netto")
    got = c.post("/api/kitchen/items", json={
        "source": "Garden shed :my_hammer:",
        "items": [{"text": "MILK"}, {"text": "500 g flour"}, {"text": "screws", "amount": "3 bags"}, {"text": "wood", "amount": "2 pk"}, {"text": "Flour"}],
    }).json()
    assert (got["added"], got["skipped"]) == (["flour", "screws", "wood"], ["MILK", "Flour"])
    assert [(i["name"], i["amount"], i["note"]) for i in got["items"]] == [
        ("Milk", "2 l", ""), ("flour", "500 g", "Garden shed"), ("screws", "", "3 bags, Garden shed"), ("wood", "2 pkg", "Garden shed"),
    ]
    milk = got["items"][0]["id"]
    assert c.patch(f"/api/kitchen/items/{milk}", json={"checked": True}).json()["items"][0]["checked"] is True
    # Bought, so it can go on the list again.
    assert c.post("/api/kitchen/items", json={"items": [{"text": "milk"}]}).json()["added"] == ["milk"]
    flour = got["items"][1]["id"]
    changed = c.patch(f"/api/kitchen/items/{flour}", json={"text": "1,5 kg rye flour"}).json()["items"][1]
    assert (changed["name"], changed["amount"], changed["note"]) == ("rye flour", "1.5 kg", "Garden shed")
    assert milk not in [i["id"] for i in c.post("/api/kitchen/items/clear-checked").json()["items"]]
    assert flour not in [i["id"] for i in c.delete(f"/api/kitchen/items/{flour}").json()["items"]]
    assert c.patch(f"/api/kitchen/items/{flour}", json={"checked": True}).status_code == 404
    assert c.post("/api/kitchen/items", json={"items": [{"text": "  "}]}).status_code == 422


@pytest.mark.parametrize("text, amount, want", [
    ("milk", "", ("milk", 1, None)),
    ("3 Gulerødder", "", ("Gulerødder", 3, None)),
    ("1,5 l mælk", "", ("mælk", 1.5, "l")),
    ("2x yeast", "", ("yeast", 2, "pcs")),
    ("4 stk. løg", "", ("løg", 4, "pcs")),
    ("0 sugar cola", "", ("0 sugar cola", 1, None)),
    ("water", "9 l", ("water", 9, "l")),
])
def test_reading_a_line(text, amount, want):
    got = pantry.read_line(text, amount)
    assert (got["name"], got["quantity"], got["unit"]) == want


def test_when_it_is_away(c, fake):
    fake.down = True
    got = c.get("/api/kitchen")
    assert got.status_code == 200 and got.json()["connected"] and "reach" in got.json()["problem"]
    assert c.post("/api/kitchen/items", json={"items": [{"text": "milk"}]}).status_code == 502
    fake.down = False
    # The token was taken back in PantryNanny.
    fake.tokens.clear()
    assert "log in again" in c.get("/api/kitchen").json()["problem"]
    assert c.post("/api/kitchen/items", json={"items": [{"text": "milk"}]}).status_code == 502


def test_sharing(c, fake):
    ben, his = member(c)
    fake.add("Milk")
    assert c.get("/api/kitchen", headers=his).json()["connected"] is False
    people = c.put("/api/kitchen/connection/people", json={"user_ids": [ben, 999]}).json()["people"]
    assert people == [{"id": ben, "username": "ben", "shared": True, "own": False}]
    item = c.get("/api/kitchen", headers=his).json()["items"][0]
    assert c.patch(f"/api/kitchen/items/{item['id']}", json={"checked": True}, headers=his).json()["items"][0]["checked"]
    # He uses it, but can't see the address and login, or change who shares it.
    seen = c.get("/api/kitchen/connection", headers=his).json()
    assert (seen["shared_by"], seen["url"], seen["username"], seen["people"]) == ("admin", "", "", [])
    assert c.put("/api/kitchen/connection/people", json={"user_ids": []}, headers=his).status_code == 404
    assert c.delete("/api/kitchen/connection", headers=his).status_code == 404
    c.put("/api/kitchen/connection/people", json={"user_ids": []})
    assert c.get("/api/kitchen", headers=his).json()["connected"] is False
    # With one of his own, it leaves with his account.
    c.post("/api/kitchen/connection", json=LOGIN, headers=his)
    c.put("/api/kitchen/connection/people", json={"user_ids": [ben]})
    assert c.delete(f"/api/users/{ben}").status_code == 204
    assert c.get("/api/kitchen/connection").json()["people"] == []
