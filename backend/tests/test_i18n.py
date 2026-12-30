"""The server speaks the language the app asks for, and that of whoever a message goes to."""

import json

import pytest
from sqlmodel import Session

from app import db, i18n, push
from app.models import PushSubscription


@pytest.fixture(autouse=True)
def words(tmp_path, monkeypatch):
    """A tiny catalogue, so these tests don't depend on the real translations."""
    (tmp_path / "da.json").write_text(json.dumps({"Task not found": "Opgaven findes ikke", "Kitchen": "Køkken", "Hi {name}": "Hej {name}", "Back##body": "Ryg", "Everyone": "Alle", "General": "Generelt"}))
    monkeypatch.setenv("TUDU_I18N_DIR", str(tmp_path))
    i18n._words.cache_clear()
    yield
    i18n._words.cache_clear()


def test_fills_in_and_falls_back():
    assert i18n.tr("Hi {name}", name="Eva") == "Hi Eva"
    assert i18n.tr("Back##body") == "Back"
    with i18n.use("da"):
        assert i18n.tr("Hi {name}", name="Eva") == "Hej Eva"
        assert i18n.tr("Back##body") == "Ryg"
        assert i18n.tr("Not translated") == "Not translated"
        assert i18n.everything({"a": ["Kitchen", 3]}) == {"a": ["Køkken", 3]}
    with i18n.use("xx"):
        assert i18n.language() == "en"


def test_answers_in_the_language_of_the_app(client):
    assert client.get("/api/tasks/999").json()["detail"] == "Task not found"
    assert client.get("/api/tasks/999", headers={"X-Tudu-Language": "da"}).json()["detail"] == "Opgaven findes ikke"
    names = [r["name"] for r in client.get("/api/cleaning/ideas", headers={"X-Tudu-Language": "da"}).json()]
    assert "Køkken" in names and "Bathroom" in names
    assert "Kitchen" in [r["name"] for r in client.get("/api/cleaning/ideas").json()]


def test_notifications_follow_the_receiver(client, monkeypatch):
    me = client.get("/api/me").json()
    assert me["language"] == "en"
    assert client.put("/api/me/language", json={"language": "xx"}).status_code == 422
    assert client.put("/api/me/language", json={"language": "da"}).status_code == 204
    assert client.get("/api/me").json()["language"] == "da"
    sent = []
    monkeypatch.setattr(push, "send", lambda session, sub, payload: sent.append(payload["title"]))
    with Session(db.engine) as session:
        session.add(PushSubscription(user_id=me["id"], endpoint="https://push.example/1", p256dh="k", auth="a"))
        session.commit()
        push.send_to(session, me["id"], lambda: {"title": i18n.tr("Kitchen"), "body": ""})
    assert sent == ["Køkken"]
    assert i18n.language() == "en"


def test_ready_made_names_are_translated_until_renamed(client):
    da = {"X-Tudu-Language": "da"}
    room = client.get("/api/chat/rooms", headers=da).json()[0]
    assert room["name"] == "Alle"
    # Saving the translated name along with another change isn't a rename.
    client.patch(f"/api/chat/rooms/{room['id']}", json={"name": "Alle", "icon": "🏠"}, headers=da)
    assert client.get("/api/chat/rooms").json()[0]["name"] == "Everyone"
    client.patch(f"/api/chat/rooms/{room['id']}", json={"name": "Familien"}, headers=da)
    assert client.get("/api/chat/rooms").json()[0]["name"] == "Familien"
    assert client.get("/api/forum/boards", headers=da).json()[0]["name"] == "Generelt"
