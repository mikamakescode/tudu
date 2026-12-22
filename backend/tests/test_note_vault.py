import io
import zipfile

from .test_notes import _login


def test_folders(client):
    assert client.post("/api/note-folders", json={"path": " Life / Home/ "}).json() == ["Life", "Life/Home"]
    client.post("/api/notes", json={"title": "Rent", "notebook": "Life/Home"})
    client.post("/api/notes", json={"title": "Ideas", "notebook": "Work"})
    assert client.get("/api/note-folders").json() == ["Life", "Life/Home", "Work"]
    # Moving a folder takes its notes along.
    assert client.patch("/api/note-folders", json={"from": "Life", "to": "Personal"}).json() == ["Personal", "Personal/Home", "Work"]
    assert {n["title"]: n["notebook"] for n in client.get("/api/notes").json()} == {"Rent": "Personal/Home", "Ideas": "Work"}
    assert client.patch("/api/note-folders", json={"from": "Work", "to": "Work/Inner"}).status_code == 422
    # Removing one puts its notes in the trash.
    client.delete("/api/note-folders", params={"path": "Personal"})
    assert [n["title"] for n in client.get("/api/notes").json()] == ["Ideas"]
    assert [n["title"] for n in client.get("/api/notes", params={"trash": True}).json()] == ["Rent"]


def test_files_and_who_sees_them(client):
    png = b"\x89PNG\r\n\x1a\nfake"
    r = client.post("/api/note-files", params={"name": "../garden plan.png"}, content=png, headers={"Content-Type": "image/png"})
    assert r.status_code == 201, r.text
    f = r.json()
    assert f["name"] == "garden plan.png" and f["mime"] == "image/png" and f["size"] == len(png)
    # Same name again: numbered.
    assert client.post("/api/note-files", params={"name": "garden plan.png"}, content=png).json()["name"] == "garden plan 2.png"
    got = client.get(f"/api/note-files/{f['id']}")
    assert got.content == png and got.headers["content-type"] == "image/png"

    kim = _login(client, "kim")
    assert client.get(f"/api/note-files/{f['id']}", headers=kim).status_code == 404
    n = client.post("/api/notes", json={"title": "Plan", "body": "![[garden plan.png]]"}).json()
    people = {p["username"]: p["id"] for p in client.get("/api/chat/people").json()}
    client.put(f"/api/notes/{n['id']}/shares", json=[{"user_id": people["kim"], "can_edit": False}])
    assert client.get(f"/api/note-files/{f['id']}", headers=kim).content == png
    owner = client.get("/api/notes", headers=kim).json()[0]["owner_id"]
    assert len(client.get("/api/note-files", params={"owner": owner}, headers=kim).json()) == 2
    assert client.delete(f"/api/note-files/{f['id']}", headers=kim).status_code == 404
    assert client.delete(f"/api/note-files/{f['id']}").status_code == 204


def test_vault_round_trip(client):
    client.post("/api/notes", json={"title": "Rent", "notebook": "Home", "icon": "🏠", "pinned": True, "body": "Pay on the 1st"})
    client.post("/api/notes", json={"title": "Board", "kind": "canvas", "body": '{"nodes":[],"edges":[]}'})
    client.post("/api/note-files", params={"name": "a.txt"}, content=b"hello")
    r = client.get("/api/notes-vault/export")
    z = zipfile.ZipFile(io.BytesIO(r.content))
    names = set(z.namelist())
    assert {"Home/", "Home/Rent.md", "Board.canvas", "attachments/a.txt"} <= names
    assert z.read("Home/Rent.md").decode().startswith('---\nicon: "🏠"\npinned: true\n---\nPay')

    # An Obsidian vault, zipped as a folder.
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w") as v:
        v.writestr("My vault/.obsidian/app.json", "{}")
        v.writestr("My vault/Home/Rent.md", "---\naliases: [rent]\nicon: \"🔑\"\n---\nNew text")
        v.writestr("My vault/Daily notes/2026-12-21.md", "- [ ] Walk\n![[cat.jpg]]")
        v.writestr("My vault/Ideas.canvas", '{"nodes":[{"id":"1","type":"text","text":"Hi","x":0,"y":0,"width":200,"height":80}],"edges":[]}')
        v.writestr("My vault/cat.jpg", b"jpg")
    r = client.post("/api/notes-vault/import", content=buf.getvalue(), headers={"Content-Type": "application/zip"})
    assert r.json() == {"notes": 2, "canvases": 1, "files": 1, "skipped": 1}
    notes = {(n["notebook"], n["title"]): n for n in client.get("/api/notes").json()}
    rent = notes[("Home", "Rent (2)")]
    assert rent["icon"] == "🔑" and rent["body"] == "---\naliases: [rent]\n---\nNew text"
    assert notes[("", "Ideas")]["kind"] == "canvas"
    assert ("Daily notes", "2026-12-21") in notes
    assert "Daily notes" in client.get("/api/note-folders").json()
    assert client.post("/api/notes-vault/import", content=b"nope").status_code == 422


def test_hidden_notes_stay_hidden_through_a_vault(client):
    client.post("/api/notes", json={"title": "Gifts", "hidden": True, "body": "A scarf"})
    r = client.get("/api/notes-vault/export")
    z = zipfile.ZipFile(io.BytesIO(r.content))
    assert z.read("Gifts.md").decode() == "---\nhidden: true\n---\nA scarf"
    client.post("/api/notes-vault/import", content=r.content)
    back = next(n for n in client.get("/api/notes").json() if n["title"] == "Gifts (2)")
    assert back["hidden"] and back["body"] == "A scarf"
