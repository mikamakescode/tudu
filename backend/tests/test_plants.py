import json
from datetime import date, timedelta

import pytest

from app import plants
from app.config import settings

AI_ANSWER = {
    "species": "Monstera deliciosa",
    "common_name": "Swiss cheese plant",
    "about": "A climbing aroid.",
    "toxicity": "Toxic to cats and dogs.",
    "problems": ["Yellow leaves: too much water"],
    "plans": {
        "best": {
            "summary": "Bright, indirect light and even moisture.",
            "advice": {"water": "When the top 3 cm are dry.", "light": "Bright, no direct sun."},
            "tasks": [
                {"kind": "water", "every_days": 7, "winter_every_days": 14, "how": "Until it drains."},
                {"kind": "feed", "every_days": 14, "months": [3, 4, 5, 6, 7, 8, 9], "how": "Half strength."},
                {"kind": "clean", "every_days": 30, "start_in_days": 10},
                {"kind": "dance", "every_days": 3},
            ],
        },
        "good": {
            "summary": "Low effort.",
            "tasks": [{"kind": "water", "every_days": 10, "winter_every_days": 18}],
        },
    },
}


@pytest.fixture
def ai(monkeypatch):
    calls = []

    async def fake_chat(messages, model=None):
        calls.append(messages)
        if isinstance(messages[-1]["content"], list):
            return '{"species": "Ficus lyrata", "common_name": "Fiddle-leaf fig", "confidence": "high", "light": "bright"}'
        return "Sure!\n```json\n" + json.dumps(AI_ANSWER) + "\n```"

    monkeypatch.setattr(settings, "ai_url", "http://ai.local/v1")
    monkeypatch.setattr(settings, "ai_model", "test-model")
    monkeypatch.setattr(plants, "chat", fake_chat)
    return calls


SUMMER = {"X-Local-Date": "2026-06-10"}
WINTER = {"X-Local-Date": "2026-12-12"}


def _plant(client, **kw):
    r = client.post("/api/plants", json={"name": "Monty", "room": "Living room", "light": "bright", "pot_cm": 20, **kw})
    assert r.status_code == 201, r.text
    return r.json()


def test_basic_plan_without_ai(client):
    assert client.get("/api/plants/ai").json()["configured"] is False
    p = _plant(client)
    p = client.post(f"/api/plants/{p['id']}/care").json()
    assert p["care"]["source"] == "basic"
    kinds = [t["kind"] for t in p["care"]["plans"]["best"]["tasks"]]
    assert kinds[0] == "water"
    assert len(p["care"]["plans"]["good"]["tasks"]) < len(kinds)
    # Repotting every two years still fits a repeating task.
    client.post(f"/api/plants/{p['id']}/plan", json={"plan": "good"})
    r = client.get("/api/tasks")
    assert r.status_code == 200
    assert max(t["recur_every"] for t in r.json()) == 730


def test_ai_care_schedule_and_seasons(client, ai):
    p = _plant(client)
    p = client.post(f"/api/plants/{p['id']}/care", headers=SUMMER).json()
    assert p["species"] == "Monstera deliciosa"
    best = p["care"]["plans"]["best"]
    # Unknown kinds are dropped.
    assert [t["kind"] for t in best["tasks"]] == ["water", "feed", "clean"]

    p = client.post(f"/api/plants/{p['id']}/plan", json={"plan": "best"}, headers=SUMMER).json()
    assert p["plan"] == "best"
    project = client.get(f"/api/projects/{p['project_id']}").json()
    assert project["name"] == "Plants"
    tasks = client.get("/api/tasks", params={"project_id": p["project_id"]}).json()
    by_kind = {t["plant_care"]: t for t in tasks}
    assert by_kind["water"]["title"] == "Water Monty"
    assert by_kind["water"]["due_date"] == "2026-06-10"
    assert by_kind["water"]["recurrence"] == "daily" and by_kind["water"]["recur_every"] == 7
    assert by_kind["clean"]["due_date"] == "2026-06-20"
    assert {n["kind"] for n in p["next"]} == {"water", "feed", "clean"}

    # Ticked off a few days late, in winter: the next one counts from today, 14 days on.
    client.patch(f"/api/tasks/{by_kind['water']['id']}", json={"done": True}, headers=WINTER)
    water = [t for t in client.get("/api/tasks", params={"project_id": p["project_id"], "done": False}).json()
             if t["plant_care"] == "water"]
    assert len(water) == 1
    assert water[0]["due_date"] == "2026-12-26"
    assert water[0]["recur_every"] == 14 and water[0]["plant_id"] == p["id"]
    log = client.get(f"/api/plants/{p['id']}/log").json()
    assert log[0]["kind"] == "water" and log[0]["day"] == "2026-12-12"
    assert client.get(f"/api/plants/{p['id']}").json()["last_watered"] == "2026-12-12"

    # Feeding only happens in the growing season.
    client.patch(f"/api/tasks/{by_kind['feed']['id']}", json={"done": True}, headers=WINTER)
    feed = [t for t in client.get("/api/tasks", params={"project_id": p["project_id"], "done": False}).json()
            if t["plant_care"] == "feed"]
    assert feed[0]["due_date"] == "2027-03-01"


def test_switch_plan_keeps_history(client, ai):
    p = _plant(client)
    client.post(f"/api/plants/{p['id']}/care", headers=SUMMER)
    p = client.post(f"/api/plants/{p['id']}/plan", json={"plan": "best"}, headers=SUMMER).json()
    water = next(n for n in p["next"] if n["kind"] == "water")
    client.patch(f"/api/tasks/{water['task_id']}", json={"done": True}, headers=SUMMER)
    p = client.post(f"/api/plants/{p['id']}/plan", json={"plan": "good"}, headers=SUMMER).json()
    assert p["plan"] == "good"
    assert [n["kind"] for n in p["next"]] == ["water"]
    all_tasks = client.get("/api/tasks", params={"project_id": p["project_id"]}).json()
    assert sum(1 for t in all_tasks if t["done"]) == 1
    assert len([t for t in all_tasks if not t["done"]]) == 1

    p = client.delete(f"/api/plants/{p['id']}/plan").json()
    assert p["plan"] == "" and p["next"] == []


def test_watered_button_and_snooze(client, ai):
    p = _plant(client)
    client.post(f"/api/plants/{p['id']}/care", headers=SUMMER)
    p = client.post(f"/api/plants/{p['id']}/plan", json={"plan": "best"}, headers=SUMMER).json()
    water_id = next(n["task_id"] for n in p["next"] if n["kind"] == "water")

    t = client.post(f"/api/tasks/{water_id}/snooze", json={"days": 2, "reason": "wet"}, headers=SUMMER).json()
    assert t["due_date"] == "2026-06-12"
    log = client.get(f"/api/plants/{p['id']}/log").json()
    assert log[0]["kind"] == "snooze" and "wet" in log[0]["note"].lower()

    p = client.post(f"/api/plants/{p['id']}/log", json={"kind": "water", "note": "lots"}, headers={"X-Local-Date": "2026-06-11"}).json()
    assert p["last_watered"] == "2026-06-11"
    water = next(n for n in p["next"] if n["kind"] == "water")
    assert water["due_date"] == "2026-06-18"
    assert client.get(f"/api/tasks/{water_id}").json()["done"] is True

    # A note of care that isn't on the calendar just goes in the log.
    p = client.post(f"/api/plants/{p['id']}/log", json={"kind": "repot", "day": "2026-05-01"}).json()
    kinds = [e["kind"] for e in client.get(f"/api/plants/{p['id']}/log").json()]
    assert "repot" in kinds


def test_belated_care_counts_from_that_day(client, ai):
    p = _plant(client)
    client.post(f"/api/plants/{p['id']}/care", headers=SUMMER)
    p = client.post(f"/api/plants/{p['id']}/plan", json={"plan": "best"}, headers=SUMMER).json()
    water_id = next(n["task_id"] for n in p["next"] if n["kind"] == "water")

    # Watered on the 12th, but only noted on the 15th: next watering is 7 days after the 12th.
    late = {"X-Local-Date": "2026-06-15"}
    p = client.post(f"/api/plants/{p['id']}/log", json={"kind": "water", "day": "2026-06-12"}, headers=late).json()
    assert p["last_watered"] == "2026-06-12"
    assert client.get(f"/api/tasks/{water_id}").json()["done"] is True
    assert next(n for n in p["next"] if n["kind"] == "water")["due_date"] == "2026-06-19"

    # An even older watering only goes in the log; the schedule stays.
    p = client.post(f"/api/plants/{p['id']}/log", json={"kind": "water", "day": "2026-06-01"}, headers=late).json()
    assert next(n for n in p["next"] if n["kind"] == "water")["due_date"] == "2026-06-19"
    days = [e["day"] for e in client.get(f"/api/plants/{p['id']}/log").json() if e["kind"] == "water"]
    assert days == ["2026-06-12", "2026-06-01"]


def test_edit_care_reschedules(client, ai):
    p = _plant(client)
    p = client.post(f"/api/plants/{p['id']}/care", headers=SUMMER).json()
    client.post(f"/api/plants/{p['id']}/plan", json={"plan": "good"}, headers=SUMMER)
    data = p["care"]
    data["plans"]["good"]["tasks"][0]["every_days"] = 4
    p = client.put(f"/api/plants/{p['id']}/care", json=data, headers=SUMMER).json()
    task = client.get(f"/api/tasks/{p['next'][0]['task_id']}").json()
    assert task["recur_every"] == 4
    data["plans"]["best"]["tasks"] = []
    assert client.put(f"/api/plants/{p['id']}/care", json=data).status_code == 422


def test_rename_archive_delete(client, ai):
    p = _plant(client)
    client.post(f"/api/plants/{p['id']}/care", headers=SUMMER)
    p = client.post(f"/api/plants/{p['id']}/plan", json={"plan": "best"}, headers=SUMMER).json()
    p = client.patch(f"/api/plants/{p['id']}", json={"name": "Monstera"}).json()
    task = client.get(f"/api/tasks/{p['next'][0]['task_id']}").json()
    assert task["title"] == "Water Monstera"
    p = client.patch(f"/api/plants/{p['id']}", json={"archived": True}).json()
    assert p["next"] == [] and p["archived"]
    assert client.get("/api/plants").json() == []
    assert len(client.get("/api/plants", params={"include_archived": True}).json()) == 1
    assert client.delete(f"/api/plants/{p['id']}").status_code == 204
    assert client.get(f"/api/plants/{p['id']}").status_code == 404


def test_photo_and_identify(client, ai):
    p = _plant(client)
    jpeg = b"\xff\xd8\xff\xe0fakejpeg"
    r = client.put(f"/api/plants/{p['id']}/photo", content=jpeg, headers={"Content-Type": "image/jpeg"})
    assert r.json()["has_photo"] and r.json()["photo_version"] == 1
    r = client.get(f"/api/plants/{p['id']}/photo")
    assert r.content == jpeg and r.headers["content-type"] == "image/jpeg"
    assert client.put(f"/api/plants/{p['id']}/photo", content=b"x", headers={"Content-Type": "text/plain"}).status_code == 415
    r = client.post("/api/plants/identify", content=jpeg, headers={"Content-Type": "image/jpeg"}).json()
    assert r["species"] == "Ficus lyrata" and r["light"] == "bright"
    image_part = ai[-1][-1]["content"][1]
    assert image_part["image_url"]["url"].startswith("data:image/jpeg;base64,")


def test_ai_errors(client, monkeypatch):
    monkeypatch.setattr(settings, "ai_url", "http://ai.local/v1")
    monkeypatch.setattr(settings, "ai_model", "m")

    async def bad(messages, model=None):
        return "I don't know"

    monkeypatch.setattr(plants, "chat", bad)
    p = _plant(client)
    r = client.post(f"/api/plants/{p['id']}/care")
    assert r.status_code == 502 and "JSON" in r.json()["detail"]
    # The simple plan still works.
    assert client.post(f"/api/plants/{p['id']}/care", params={"basic": True}).json()["care"]["source"] == "basic"


def test_plants_are_private(client):
    p = _plant(client)
    client.post("/api/users", json={"username": "bob", "password": "bobpass1"})
    token = client.post("/api/login", json={"username": "bob", "password": "bobpass1"}).json()["token"]
    other = {"Authorization": f"Bearer {token}"}
    assert client.get("/api/plants", headers=other).json() == []
    assert client.get(f"/api/plants/{p['id']}", headers=other).status_code == 404
    assert client.delete(f"/api/plants/{p['id']}", headers=other).status_code == 404


def test_season_helpers(monkeypatch):
    monkeypatch.setattr(settings, "plant_winter_months", [11, 12, 1, 2])
    t = {"kind": "water", "every_days": 7, "winter_every_days": 14, "months": []}
    assert plants.next_due(t, date(2026, 7, 1)) == date(2026, 7, 8)
    assert plants.next_due(t, date(2026, 1, 1)) == date(2026, 1, 15)
    assert plants.into_season(date(2026, 10, 5), [3, 4]) == date(2027, 3, 1)
    assert plants.first_due({"every_days": 5, "start_in_days": 3}, date(2026, 1, 1)) == date(2026, 1, 1) + timedelta(days=3)


def test_mcp_plant_tools(client, ai):
    p = _plant(client)
    client.post(f"/api/plants/{p['id']}/care", headers=SUMMER)
    client.post(f"/api/plants/{p['id']}/plan", json={"plan": "good"}, headers=SUMMER)
    key = client.post("/api/me/api-keys", json={"name": "a"}).json()["key"]

    def call(name, args):
        r = client.post("/mcp", headers={"Authorization": f"Bearer {key}"},
                        json={"jsonrpc": "2.0", "id": 1, "method": "tools/call", "params": {"name": name, "arguments": args}})
        return json.loads(r.json()["result"]["content"][0]["text"])

    plants_out = call("list_plants", {})
    assert plants_out[0]["name"] == "Monty" and plants_out[0]["plan_on_calendar"] == "Good enough"
    out = call("log_plant_care", {"plant_id": p["id"], "kind": "water", "today": "2026-06-10"})
    assert out["last_watered"] == "2026-06-10"
    assert call("get_plant_care", {"plant_id": p["id"]})["log"][0]["kind"] == "water"


def test_chat_talks_openai_style(monkeypatch):
    import asyncio

    import httpx

    seen = []

    def handler(request: httpx.Request):
        body = json.loads(request.content)
        seen.append((str(request.url), request.headers.get("authorization"), body))
        if "response_format" in body:
            return httpx.Response(400, text="unknown field response_format")
        return httpx.Response(200, json={"choices": [{"message": {"content": "{\"ok\": 1}"}}]})

    real = httpx.AsyncClient
    monkeypatch.setattr(httpx, "AsyncClient", lambda **kw: real(transport=httpx.MockTransport(handler), **kw))
    monkeypatch.setattr(settings, "ai_url", "http://ollama:11434/v1/")
    monkeypatch.setattr(settings, "ai_model", "llama")
    monkeypatch.setattr(settings, "ai_key", "k")
    out = asyncio.run(plants.chat([{"role": "user", "content": "hi"}]))
    assert out == '{"ok": 1}'
    assert seen[0][0] == "http://ollama:11434/v1/chat/completions" and seen[0][1] == "Bearer k"
    assert "response_format" not in seen[1][2] and seen[1][2]["model"] == "llama"


def test_model_found_from_server(monkeypatch):
    import asyncio

    import httpx

    def handler(request: httpx.Request):
        assert str(request.url) == "http://10.0.0.5:8080/v1/models"
        return httpx.Response(200, json={"data": [{"id": "qwen-35b"}]})

    real = httpx.AsyncClient
    monkeypatch.setattr(httpx, "AsyncClient", lambda **kw: real(transport=httpx.MockTransport(handler), **kw))
    monkeypatch.setattr(settings, "ai_url", "http://10.0.0.5:8080/v1")
    monkeypatch.setattr(settings, "ai_model", "")
    monkeypatch.setattr(plants, "_found_model", "")
    assert asyncio.run(plants.model_name()) == "qwen-35b"


def _scheduled(client, name, room, plan="good"):
    p = client.post("/api/plants", json={"name": name, "room": room}).json()
    client.post(f"/api/plants/{p['id']}/care", headers=SUMMER)
    return client.post(f"/api/plants/{p['id']}/plan", json={"plan": plan}, headers=SUMMER).json()


def _open(client):
    return [t for t in client.get("/api/tasks").json() if not t["done"]]


def test_rounds_group_a_rooms_watering(client, ai):
    a = _scheduled(client, "Monty", "Living room", "best")
    b = _scheduled(client, "Fiona", "Living room", "best")
    c = _scheduled(client, "Basil", "Kitchen", "best")
    tasks = _open(client)
    rounds = [t for t in tasks if (t["plant_care"] or "").startswith("round-")]
    water = [r for r in rounds if r["plant_care"] == "round-water"]
    assert [r["title"] for r in water] == ["Water the living room plants"]
    rid = water[0]["id"]
    kids = [t for t in tasks if t["parent_id"] == rid]
    assert {t["plant_id"] for t in kids} == {a["id"], b["id"]}
    # Kitchen's basil waters on its own.
    basil = [t for t in tasks if t["plant_id"] == c["id"] and t["plant_care"] == "water"]
    assert basil[0]["parent_id"] is None
    # Feeding is batched for the whole home.
    feed = [r for r in rounds if r["plant_care"] == "round-feed"]
    assert len(feed) == 1 and feed[0]["title"] == "Feed the plants"
    assert len([t for t in tasks if t["parent_id"] == feed[0]["id"]]) == 3

    # Ticking the round waters both, logs both, and plans a new round.
    client.patch(f"/api/tasks/{rid}", json={"done": True}, headers=SUMMER)
    for p in (a, b):
        assert client.get(f"/api/plants/{p['id']}").json()["last_watered"] == "2026-06-10"
    tasks = _open(client)
    water = [t for t in tasks if t["plant_care"] == "round-water"]
    assert len(water) == 1 and water[0]["id"] != rid
    assert water[0]["due_date"] == "2026-06-17"
    assert len([t for t in tasks if t["parent_id"] == water[0]["id"]]) == 2


def test_round_snooze_one_plant_splits_it(client, ai):
    a = _scheduled(client, "Monty", "Living room")
    _scheduled(client, "Fiona", "Living room")
    rid = next(t["id"] for t in _open(client) if t["plant_care"] == "round-water")
    child = next(t for t in _open(client) if t["parent_id"] == rid and t["plant_id"] == a["id"])
    client.post(f"/api/tasks/{child['id']}/snooze", json={"days": 3, "reason": "wet"}, headers=SUMMER)
    tasks = _open(client)
    # Only one plant left due today, so there's no round any more.
    assert not any(t["plant_care"] == "round-water" for t in tasks)
    assert all(t["parent_id"] is None for t in tasks if t["plant_care"] == "water")


def test_rounds_can_be_turned_off_and_deleting_keeps_plants(client, ai):
    _scheduled(client, "Monty", "Living room")
    _scheduled(client, "Fiona", "Living room")
    home = client.get("/api/plants/home").json()
    assert home["rounds"] is True
    rid = next(t["id"] for t in _open(client) if t["plant_care"] == "round-water")
    client.delete(f"/api/tasks/{rid}")
    assert len([t for t in _open(client) if t["plant_care"] == "water"]) == 2
    client.put("/api/plants/home", json={**home, "rounds": False})
    assert not any((t["plant_care"] or "").startswith("round-") for t in _open(client))
    assert all(t["parent_id"] is None for t in _open(client))


def test_moving_a_round_moves_its_plants(client, ai):
    _scheduled(client, "Monty", "Living room")
    _scheduled(client, "Fiona", "Living room")
    rid = next(t["id"] for t in _open(client) if t["plant_care"] == "round-water")
    client.patch(f"/api/tasks/{rid}", json={"due_date": "2026-06-12"})
    kids = [t for t in _open(client) if t["parent_id"] == rid]
    assert len(kids) == 2 and all(t["due_date"] == "2026-06-12" for t in kids)


ASPCA_PAGE = """<html><body><nav><a href="/pet-care/animal-poison-control/toxic-and-non-toxic-plants/a">A</a></nav>
<h2>Plants Toxic to Cats</h2>
<div class="views-row"><span><a href="https://www.aspca.org/pet-care/aspca-poison-control/toxic-and-non-toxic-plants/lily">Easter Lily</a> (Lily)
 <span><i>Scientific Names:</i> Lilium longiflorum</span> | <i>Family:</i> Liliaceae</span></div>
<div class="views-row"><a href="https://www.aspca.org/pet-care/aspca-poison-control/toxic-and-non-toxic-plants/golden-pothos">Golden Pothos</a>
 (Pothos, Devil's Ivy) Scientific Names: Epipremnum aureum | Family: Araceae</div>
<div class="views-row"><a href="/pet-care/aspca-poison-control/toxic-and-non-toxic-plants/cutleaf-philodendron">Cutleaf Philodendron</a>
 (Swiss Cheese Plant) Scientific Names: Monstera deliciosa | Family: Araceae</div>
<h2>Plants Non-Toxic to Cats</h2>
<div class="views-row"><a href="https://www.aspca.org/pet-care/aspca-poison-control/toxic-and-non-toxic-plants/spider-plant">Spider Plant</a>
 (Ribbon Plant) Scientific Names: Chlorophytum comosum | Family: Liliaceae</div>
<div class="views-row"><a href="https://www.aspca.org/pet-care/aspca-poison-control/toxic-and-non-toxic-plants/calathea">Calathea</a>
 () Scientific Names: Calathea spp. | Family: Marantaceae</div>
<div class="views-row"><a href="https://www.aspca.org/pet-care/aspca-poison-control/toxic-and-non-toxic-plants/parlor-palm">Parlor Palm</a>
 () Scientific Names: Chamaedorea elegans | Family: Arecaceae</div>
<p>Top searches: <a href="https://www.aspca.org/pet-care/animal-poison-control/toxic-and-non-toxic-plants/sago-palm">Sago Palm</a></p>
</body></html>"""

TAXA = {
    "chlorophytum comosum": (1, "Chlorophytum comosum", "Spider Plant"),
    "spider plant": (1, "Chlorophytum comosum", "Spider Plant"),
    "goeppertia": (2, "Calathea", "Calatheas"),
    "calathea": (2, "Calathea", "Calatheas"),
    "chamaedorea elegans": (3, "Chamaedorea elegans", "Parlour Palm"),
    "epipremnum aureum": (4, "Epipremnum aureum", "Golden Pothos"),
    "monstera deliciosa": (5, "Monstera deliciosa", "Swiss Cheese Plant"),
    "lilium": (6, "Lilium", "Lilies"),
}


def fake_web(request):
    import httpx

    url = str(request.url)
    if "cats-plant-list" in url:
        return httpx.Response(200, text=ASPCA_PAGE, headers={"content-type": "text/html"})
    if "api.inaturalist.org" in url:
        q = request.url.params.get("q", "").lower()
        if q not in TAXA:
            return httpx.Response(200, json={"results": []})
        tid, name, common = TAXA[q]
        return httpx.Response(200, json={"results": [{
            "id": tid, "name": name, "rank": "species", "preferred_common_name": common, "iconic_taxon_name": "Plantae",
            "wikipedia_url": f"http://en.wikipedia.org/wiki/{name.replace(' ', '_')}",
            "default_photo": {"id": 100 + tid, "medium_url": f"https://photos.example/{tid}/medium.jpg",
                              "attribution": "(c) Jane Doe, some rights reserved (CC BY)", "license_code": "cc-by"},
        }]})
    if "photos.example" in url:
        return httpx.Response(200, content=b"\xff\xd8real-photo", headers={"content-type": "image/jpeg"})
    if "wikipedia.org/api/rest_v1/page/summary/" in url:
        title = url.rsplit("/", 1)[-1].replace("_", " ")
        return httpx.Response(200, json={"type": "standard", "title": title, "extract": f"{title} is a plant.",
                                         "content_urls": {"desktop": {"page": f"https://en.wikipedia.org/wiki/{title}"}}})
    if "search.local" in url:
        return httpx.Response(200, json={"results": [
            {"title": "How to care for it", "url": "https://care.example/guide", "content": "Water when the top is dry."},
        ]})
    if "care.example" in url:
        return httpx.Response(200, text="<html><main><p>Water when the top 3 cm is dry. Bright, indirect light.</p></main></html>",
                              headers={"content-type": "text/html"})
    return httpx.Response(404)


@pytest.fixture
def web(monkeypatch):
    import httpx

    from app import plant_sources

    monkeypatch.setattr(plant_sources, "transport", httpx.MockTransport(fake_web))
    monkeypatch.setattr(plant_sources, "MIN_ASPCA", 1)
    monkeypatch.setattr(settings, "search_url", "http://search.local:8080")


def test_aspca_list_is_parsed_and_matched():
    from app import plant_sources as src

    entries = src.parse_aspca(ASPCA_PAGE)
    assert [e["name"] for e in entries] == ["Easter Lily", "Golden Pothos", "Cutleaf Philodendron", "Spider Plant", "Calathea", "Parlor Palm"]
    assert entries[2]["url"].startswith("https://www.aspca.org/") and entries[1]["other_names"] == ["Pothos", "Devil's Ivy"]
    assert src.aspca_match(entries, "Monstera deliciosa")["toxic"] is True
    assert src.aspca_match(entries, "Calathea orbifolia")["name"] == "Calathea"  # genus "spp."
    assert src.aspca_match(entries, "", "Devil's ivy")["name"] == "Golden Pothos"
    assert src.aspca_match(entries, "Chlorophytum comosum")["toxic"] is False
    assert src.aspca_match(entries, "Ficus lyrata") is None


def test_home_and_suggestions(client, monkeypatch, web):
    seen = []

    async def fake_chat(messages, model=None):
        seen.append(messages[-1]["content"])
        return json.dumps({"suggestions": [
            {"name": "Lily", "species": "Lilium", "room": "living room", "pet_safe": False, "light": "bright"},
            {"name": "Calathea", "species": "Goeppertia", "room": "Bedroom", "spot": "On the dresser", "pet_safe": True,
             "difficulty": "medium", "setup": "Pebble tray.", "light": "medium"},
            {"name": "Golden pothos", "species": "Epipremnum aureum", "room": "Bedroom", "pet_safe": True},
            {"name": "Spider plant", "species": "Chlorophytum comosum", "room": "Bedroom", "pet_safe": True},
            {"name": "Moonflower fern", "species": "Fernus imaginarius", "room": "Bedroom", "pet_safe": True},
            {"nope": 1},
        ]})

    monkeypatch.setattr(settings, "ai_url", "http://ai.local/v1")
    monkeypatch.setattr(plants, "chat", fake_chat)
    home = {"pets": "One cat", "notes": "Flat, 2nd floor", "rounds": True, "rooms": [
        {"name": "Living room", "windows": ["s", "W"], "light": "bright", "notes": "Big windows"},
        {"name": "Bedroom", "windows": ["N"], "light": "low"},
    ]}
    r = client.put("/api/plants/home", json=home)
    assert r.status_code == 200 and r.json()["rooms"][0]["windows"] == ["S", "W"]
    assert client.put("/api/plants/home", json={**home, "rooms": [{"name": "X", "windows": ["Up"]}]}).status_code == 422
    out = client.post("/api/plants/suggest", json={"wish": "easy"}).json()
    names = [s["name"] for s in out["suggestions"]]
    # With a cat, only plants the ASPCA lists as non-toxic to cats; made-up plants (not on iNaturalist) are dropped.
    assert names == ["Calathea", "Spider plant"]
    sg = out["suggestions"][0]
    assert sg["species"] == "Calathea" and sg["cats"]["verdict"] == "safe" and sg["photo"]["url"].endswith("/2/medium.jpg")
    assert sg["photo"]["credit"].startswith("(c) Jane Doe") and any("aspca.org" in x["url"] for x in sg["sources"])
    assert "One cat" in seen[0] and "windows facing S/W" in seen[0] and "no plants yet" in seen[0] and "easy" in seen[0]
    assert "How to care for it" in seen[0]
    assert client.get("/api/plants/home").json()["suggestions"][0]["name"] == "Calathea"


def test_suggestions_need_the_aspca_list_when_there_is_a_cat(client, monkeypatch):
    async def fake_chat(messages, model=None):
        return json.dumps({"suggestions": [{"name": "Spider plant", "species": "Chlorophytum comosum"}]})

    monkeypatch.setattr(settings, "ai_url", "http://ai.local/v1")
    monkeypatch.setattr(plants, "chat", fake_chat)
    client.put("/api/plants/home", json={"pets": "a cat", "rooms": []})
    r = client.post("/api/plants/suggest", json={})
    assert r.status_code == 502 and "ASPCA" in r.json()["detail"]


def test_care_is_based_on_sources_with_a_real_photo(client, monkeypatch, web):
    seen = []

    async def fake_chat(messages, model=None):
        seen.append(messages[-1]["content"])
        return json.dumps({**AI_ANSWER, "pet_safe": True, "toxicity": "Safe."})

    monkeypatch.setattr(settings, "ai_url", "http://ai.local/v1")
    monkeypatch.setattr(settings, "ai_model", "m")
    monkeypatch.setattr(plants, "chat", fake_chat)
    p = _plant(client, name="Monty", species="Monstera deliciosa")
    assert p["has_photo"] is False
    p = client.post(f"/api/plants/{p['id']}/care").json()
    prompt = seen[0]
    assert "[1] iNaturalist: Monstera deliciosa" in prompt and "Wikipedia" in prompt and "Water when the top 3 cm is dry" in prompt
    assert "TOXIC to cats" in prompt
    urls = [x["url"] for x in p["care"]["sources"]]
    assert "https://www.inaturalist.org/taxa/5" in urls and "https://care.example/guide" in urls
    assert any("aspca.org" in u for u in urls)
    # The ASPCA overrules the AI's "safe".
    assert p["care"]["cats"]["verdict"] == "toxic" and p["pet_warning"]["url"].startswith("https://www.aspca.org/")
    assert p["cat_status"]["verdict"] == "toxic"
    # No photo of their own: a real one from iNaturalist, with credit.
    assert p["has_photo"] and p["photo_credit"].startswith("(c) Jane Doe") and p["photo_credit_url"].endswith("/photos/105")
    assert client.get(f"/api/plants/{p['id']}/photo").content == b"\xff\xd8real-photo"
    # Their own photo replaces it, and the credit goes.
    p = client.put(f"/api/plants/{p['id']}/photo", content=b"\xff\xd8mine", headers={"Content-Type": "image/jpeg"}).json()
    assert p["photo_credit"] == ""


def test_basic_plan_still_looks_things_up(client, web):
    p = _plant(client, name="Spidey", species="Chlorophytum comosum")
    p = client.post(f"/api/plants/{p['id']}/care").json()
    assert p["care"]["source"] == "basic" and p["cat_status"]["verdict"] == "safe" and p["pet_warning"] is None
    assert p["has_photo"]


def test_pet_check_uses_the_aspca(client, web):
    r = client.post("/api/plants/pet-check", json={"name": "Devil's ivy"}).json()
    assert r["pet_warning"]["url"].endswith("golden-pothos")
    assert client.post("/api/plants/pet-check", json={"name": "Spider plant", "species": "Chlorophytum comosum"}).json()["pet_warning"] is None


def test_plants_project_is_marked(client):
    p = _plant(client)
    client.post(f"/api/plants/{p['id']}/care")
    assert client.post(f"/api/plants/{p['id']}/plan", json={"plan": "best"}).status_code == 200
    projects = client.get("/api/projects").json()
    assert [x["kind"] for x in projects if x["name"] == "Plants"] == ["plants"]


def test_care_prompt_knows_the_room_and_fit_is_kept(client, monkeypatch):
    seen = []

    async def fake_chat(messages, model=None):
        seen.append(messages[-1]["content"])
        answer = dict(AI_ANSWER)
        answer["fit"] = {"verdict": "ok", "notes": ["Toxic to cats: keep it high."], "setup": "Hang it.", "better_spot": ""}
        return json.dumps(answer)

    monkeypatch.setattr(settings, "ai_url", "http://ai.local/v1")
    monkeypatch.setattr(settings, "ai_model", "m")
    monkeypatch.setattr(plants, "chat", fake_chat)
    client.put("/api/plants/home", json={"pets": "cat", "rooms": [{"name": "Living room", "windows": ["E"], "light": "medium"}]})
    _plant(client, name="Fern")
    p = _plant(client)
    p = client.post(f"/api/plants/{p['id']}/care").json()
    assert "Other plants in the same room: Fern" in seen[0] and "Pets in the home: cat" in seen[0]
    assert p["care"]["fit"]["verdict"] == "ok" and p["care"]["fit"]["setup"] == "Hang it."


def test_poisonous_to_cats_is_flagged(client):
    from app.pet_safety import check

    assert check("Easter lily")["level"] == "deadly"
    assert check("", "Lilium longiflorum")["level"] == "deadly"
    assert check("Peace lily")["level"] == "toxic"
    assert check("Snake plant")["level"] == "toxic" and check("Monty", "Monstera deliciosa")
    for safe in ("Spider plant", "Chinese money plant", "Calathea", "Boston fern", "Hoya carnosa", "Swedish ivy", "Parlour palm"):
        assert check(safe) is None, safe
    p = _plant(client, name="Monty", species="Monstera deliciosa")
    assert p["pet_warning"]["level"] == "toxic"
    assert _plant(client, name="Spidey", species="Chlorophytum comosum")["pet_warning"] is None
    r = client.post("/api/plants/pet-check", json={"name": "Stargazer"}).json()
    assert r["pet_warning"]["level"] == "deadly"
    assert client.post("/api/plants/pet-check", json={"name": "Calathea"}).json()["pet_warning"] is None


def test_ai_says_toxic_is_flagged(client, monkeypatch):
    async def fake_chat(messages, model=None):
        return json.dumps({**AI_ANSWER, "species": "Unknownus", "common_name": "Mystery", "pet_safe": False, "toxicity": "Mildly toxic to cats."})

    monkeypatch.setattr(settings, "ai_url", "http://ai.local/v1")
    monkeypatch.setattr(settings, "ai_model", "m")
    monkeypatch.setattr(plants, "chat", fake_chat)
    p = _plant(client, name="Mystery", species="Unknownus")
    assert p["pet_warning"] is None
    p = client.post(f"/api/plants/{p['id']}/care").json()
    assert p["pet_warning"] == {"level": "toxic", "why": "Mildly toxic to cats."}
