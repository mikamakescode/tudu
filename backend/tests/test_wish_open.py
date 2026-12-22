"""A shared wish list: what guests can do, and what the owner must not find out."""

import pytest
from fastapi.testclient import TestClient

from app import public_links
from app.open_routes import open_app

from .test_wishes import PNG, _list, _wish


@pytest.fixture
def shared(client):
    """A shared list with one lamp and three pairs of socks, and a guest who can only use the open routes."""
    public_links._changes.clear()
    w = _list(client, "My birthday", note="Size M")
    lamp, socks = _wish(client, w["id"], "Lamp"), _wish(client, w["id"], "Socks", quantity=3)
    link = client.post(f"/api/wishlists/{w['id']}/link").json()["link"]
    return w["id"], lamp["id"], socks["id"], f"/api/open/{link['token']}"


@pytest.fixture
def guest():
    return TestClient(open_app())


def _reserve(guest, url, wish, key=None, **kw):
    return guest.post(f"{url}/reserve", json={"wish_id": wish, **kw}, headers={"X-Open-Key": key} if key else {})


def test_reserving(client, guest, shared):
    _, lamp, socks, url = shared
    first = _reserve(guest, url, lamp).json()
    anna = first["key"]
    assert first["taken"] == {str(lamp): 1} and first["mine"][0]["title"] == "Lamp"
    # Someone else sees that it is taken, but not by whom, and can't take it too or give it back.
    seen = guest.get(f"{url}/taken").json()
    assert seen == {"taken": {str(lamp): 1}, "mine": [], "key": None}
    assert _reserve(guest, url, lamp, "bob").status_code == 409
    assert _reserve(guest, url, lamp, "bob", count=0).json()["taken"] == {str(lamp): 1}

    assert _reserve(guest, url, socks, anna, count=2).status_code == 200
    assert _reserve(guest, url, socks, "bob", count=2).status_code == 409
    assert _reserve(guest, url, socks, "bob", count=1).json()["taken"][str(socks)] == 3
    assert _reserve(guest, url, socks, anna, count=1).json()["taken"][str(socks)] == 2  # changes, not adds
    assert _reserve(guest, url, lamp, anna, count=0).json()["taken"] == {str(socks): 2}
    assert _reserve(guest, url, lamp, "bob").status_code == 200


def test_undo_from_another_device(client, guest, shared):
    _, lamp, socks, url = shared
    _reserve(guest, url, lamp, "phone", word="Blue  Whale")
    _reserve(guest, url, socks, "phone")
    assert guest.post(f"{url}/undo", json={"wish_id": lamp, "word": "red whale"}).status_code == 404
    assert guest.post(f"{url}/undo", json={"wish_id": socks, "word": " "}).status_code == 404
    assert guest.post(f"{url}/undo", json={"wish_id": lamp, "word": "blue whale "}).json()["taken"] == {str(socks): 1}


def _owner_sees(client, list_id):
    """Every answer the owner can get about the list."""
    return [client.get("/api/wishlists").json(), client.get(f"/api/wishlists/{list_id}").json()]


def test_the_owner_never_finds_out(client, guest, shared):
    list_id, lamp, socks, url = shared
    before, page = _owner_sees(client, list_id), guest.get(url).json()
    _reserve(guest, url, lamp, "anna")
    _reserve(guest, url, socks, "anna", count=2)
    # Not in the app, and not on the page the link opens before a visitor says they are giving.
    assert _owner_sees(client, list_id) == before
    assert guest.get(url).json() == guest.get(url, headers={"X-Open-Key": "anna"}).json() == page

    # Changing, taking off and starting over go just the same with and without a reservation.
    spare = _wish(client, list_id, "Spare")["id"]
    assert client.patch(f"/api/wishes/{socks}", json={"quantity": 1}).status_code == 200
    taken, free = client.delete(f"/api/wishes/{lamp}"), client.delete(f"/api/wishes/{spare}")
    assert taken.status_code == free.status_code == 200
    assert [x["title"] for x in taken.json()["wishes"]] == ["Socks", "Spare"]
    assert [client.post(f"/api/wishlists/{list_id}/start-over").content for _ in range(2)] == [b"", b""]
    assert guest.get(f"{url}/taken").json()["taken"] == {}


def test_a_giver_hears_that_a_wish_is_gone(client, guest, shared):
    list_id, lamp, socks, url = shared
    _reserve(guest, url, lamp, "anna")
    _reserve(guest, url, socks, "anna")
    client.delete(f"/api/wishes/{lamp}")
    client.patch(f"/api/wishes/{socks}", json={"received": True})
    assert guest.get(url).json()["data"]["wishes"] == []
    mine = guest.get(f"{url}/taken", headers={"X-Open-Key": "anna"}).json()["mine"]
    assert [(m["title"], m["gone"]) for m in mine] == [("Lamp", "removed"), ("Socks", "received")]
    assert _reserve(guest, url, lamp, "bob").status_code == 409
    assert [m["title"] for m in _reserve(guest, url, lamp, "anna", count=0).json()["mine"]] == ["Socks"]
    assert _reserve(guest, url, lamp, "bob").status_code == 404


def test_the_link_opens_only_its_own_list(client, guest, shared):
    list_id, lamp, _, url = shared
    other = _list(client, "Secret")
    boat = _wish(client, other["id"], "Boat")["id"]
    client.put(f"/api/wishes/{lamp}/picture", content=PNG)
    hidden = client.put(f"/api/wishes/{boat}/picture", content=PNG).json()["wishes"][0]["image"]
    data = guest.get(url).json()["data"]
    assert data["title"] == "My birthday" and data["note"] == "Size M"
    assert guest.get(f"{url}/pictures/{data['wishes'][0]['image']}").content == PNG
    assert guest.get(f"{url}/pictures/{hidden}").status_code == 404
    assert guest.get(f"{url}/pictures/..%2Ftudu.db").status_code == 404
    assert _reserve(guest, url, boat).status_code == 404

    assert client.delete(f"/api/wishlists/{list_id}/link").json()["link"] is None
    assert guest.get(url).status_code == guest.get(f"{url}/taken").status_code == 404
    again = client.post(f"/api/wishlists/{list_id}/link").json()["link"]["token"]
    assert again not in url
    client.delete(f"/api/wishlists/{list_id}")
    assert guest.get(f"/api/open/{again}").status_code == 404
