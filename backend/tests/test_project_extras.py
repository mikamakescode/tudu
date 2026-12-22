from app.config import settings

from .test_accounts import _login
from .test_api_keys import _call, _key

PNG = b"\x89PNG\r\n\x1a\nnot really a picture"


def _project(client, name="Shed", **kw):
    return client.post("/api/projects", json={"name": name, **kw}).json()


def _picture(client, pid, **kw):
    return client.post(f"/api/projects/{pid}/images", content=PNG, headers={"Content-Type": "image/png"}, **kw)


def test_date_and_time(client):
    p = _project(client, deadline="2027-01-10", deadline_time="14:30")
    assert (p["deadline"], p["deadline_time"]) == ("2027-01-10", "14:30")
    url = f"/api/projects/{p['id']}"
    assert client.patch(url, json={"deadline_time": "25:00"}).status_code == 422
    assert client.patch(url, json={"deadline_time": "09:00"}).json()["deadline_time"] == "09:00"
    # A time without a date means nothing.
    p = client.patch(url, json={"deadline": None}).json()
    assert p["deadline"] is None and p["deadline_time"] is None


def test_ideas_and_materials(client):
    a, b = _project(client), _project(client, "Trip")
    idea = client.post(f"/api/projects/{a['id']}/items", json={"kind": "idea", "text": "Green roof"}).json()
    wood = client.post(f"/api/projects/{a['id']}/items", json={"kind": "material", "text": "Planks", "amount": "12"}).json()
    client.post(f"/api/projects/{b['id']}/items", json={"kind": "idea", "text": "Take the ferry"})
    assert client.post(f"/api/projects/{a['id']}/items", json={"kind": "x", "text": "No"}).status_code == 422
    assert client.post(f"/api/projects/{a['id']}/items", json={"kind": "idea", "text": ""}).status_code == 422

    r = client.patch(f"/api/project-items/{wood['id']}", json={"done": True, "amount": "14"}).json()
    assert r["done"] and r["amount"] == "14" and r["text"] == "Planks"
    mine = client.get("/api/project-extras", params={"project_id": a["id"]}).json()
    assert [i["text"] for i in mine["items"]] == ["Green roof", "Planks"]
    assert len(client.get("/api/project-extras").json()["items"]) == 3

    assert client.delete(f"/api/project-items/{idea['id']}").status_code == 204
    assert client.delete(f"/api/project-items/{idea['id']}").status_code == 404


def test_pictures(client):
    p = _project(client)
    r = _picture(client, p["id"], params={"caption": "Before"})
    assert r.status_code == 201 and r.json()["caption"] == "Before"
    url = f"/api/project-images/{r.json()['id']}"
    got = client.get(url)
    assert got.content == PNG and got.headers["content-type"] == "image/png"
    assert client.patch(url, json={"caption": "After"}).json()["caption"] == "After"
    # An SVG could run scripts, so it isn't accepted as a picture.
    svg = client.post(f"/api/projects/{p['id']}/images", content=b"<svg/>", headers={"Content-Type": "image/svg+xml"})
    assert svg.status_code == 415
    assert client.delete(url).status_code == 204
    assert client.get(url).status_code == 404
    assert list((settings.data_dir / "project-images").iterdir()) == []
    # The next picture gets a new number, so no app shows the old one from its cache.
    assert _picture(client, p["id"]).json()["id"] != r.json()["id"]


def test_deleting_the_project_removes_everything(client):
    p = _project(client)
    client.post(f"/api/projects/{p['id']}/items", json={"kind": "idea", "text": "Paint it"})
    _picture(client, p["id"])
    assert client.delete(f"/api/projects/{p['id']}").status_code == 204
    assert client.get("/api/project-extras").json() == {"items": [], "images": []}
    assert list((settings.data_dir / "project-images").iterdir()) == []


def test_private_to_each_account(client):
    p = _project(client)
    item = client.post(f"/api/projects/{p['id']}/items", json={"kind": "idea", "text": "Secret"}).json()
    image = _picture(client, p["id"]).json()
    sam_id = client.post("/api/users", json={"username": "sam", "password": "sams-pass"}).json()["id"]
    sam = _login(client, "sam", "sams-pass")
    assert client.get("/api/project-extras", headers=sam).json() == {"items": [], "images": []}
    assert client.get("/api/project-extras", params={"project_id": p["id"]}, headers=sam).status_code == 404
    assert client.patch(f"/api/project-items/{item['id']}", json={"text": "x"}, headers=sam).status_code == 404
    assert client.get(f"/api/project-images/{image['id']}", headers=sam).status_code == 404
    assert client.post(f"/api/projects/{p['id']}/items", json={"kind": "idea", "text": "x"}, headers=sam).status_code == 404

    theirs = client.post("/api/projects", json={"name": "Boat"}, headers=sam).json()
    client.post(f"/api/projects/{theirs['id']}/items", json={"kind": "idea", "text": "Sail"}, headers=sam)
    client.post(f"/api/projects/{theirs['id']}/images", content=PNG, headers={**sam, "Content-Type": "image/png"})
    assert client.delete(f"/api/users/{sam_id}").status_code == 204
    assert len(list((settings.data_dir / "project-images").iterdir())) == 1


def test_assistant_reads_and_adds(client):
    key = _key(client)["key"]
    p = _project(client, deadline="2027-01-10")
    client.post("/api/tasks", json={"title": "Dig", "project_id": p["id"]})
    client.post("/api/notes", json={"title": "Plan", "project_id": p["id"]})
    _call(client, key, "add_project_item", project="Shed", kind="material", text="Gravel", amount="3 bags")
    got = _call(client, key, "get_project", project="shed")["structuredContent"]
    assert [t["title"] for t in got["open_tasks"]] == ["Dig"]
    assert [(m["text"], m["amount"]) for m in got["materials"]] == [("Gravel", "3 bags")]
    assert [n["title"] for n in got["notes"]] == ["Plan"]
