"""Wish lists shared with other accounts: what they can do, and what the owner must not find out."""

import pytest
from fastapi.testclient import TestClient
from sqlmodel import Session, select

from app import db, public_links, push
from app.open_routes import open_app
from app.wish_models import WishListShare, WishReservation

from .test_accounts import _login
from .test_wishes import PNG, _list, _wish

SHARED = "/api/shared-wishlists"


@pytest.fixture
def sent(monkeypatch):
    out = []
    monkeypatch.setattr(push, "send_to", lambda session, user_id, payload: out.append((user_id, payload())))
    return out


@pytest.fixture
def people(client, sent):
    """Anna and Bob: their ids and how they log in."""
    out = {}
    for name in ("anna", "bob"):
        uid = client.post("/api/users", json={"username": name, "password": "password1"}).json()["id"]
        out[name] = (uid, _login(client, name, "password1"))
    return out


@pytest.fixture
def shared(client, people):
    """A list with one lamp and three pairs of socks, shared with Anna only."""
    public_links._changes.clear()
    w = _list(client, "My birthday", note="Size M")
    lamp, socks = _wish(client, w["id"], "Lamp"), _wish(client, w["id"], "Socks", quantity=3)
    r = client.put(f"/api/wishlists/{w['id']}/people", json={"user_ids": [people["anna"][0]]})
    assert [p["username"] for p in r.json()["people"]] == ["anna"]
    return w["id"], lamp["id"], socks["id"]


def _give(client, who, list_id, wish_id, count=1):
    return client.post(f"{SHARED}/{list_id}/reserve", json={"wish_id": wish_id, "count": count}, headers=who[1])


def test_only_the_chosen_people_see_it(client, people, shared, sent):
    list_id, lamp, _ = shared
    anna, bob = people["anna"], people["bob"]
    assert [(uid, p["url"]) for uid, p in sent] == [(anna[0], f"#/wishes/shared/{list_id}")]
    got = client.get(SHARED, headers=anna[1]).json()
    assert [(w["title"], w["owner"], w["note"], w["taken"], w["mine"]) for w in got] == [("My birthday", "admin", "Size M", {}, [])]
    assert client.get(SHARED, headers=bob[1]).json() == client.get(SHARED).json() == []
    assert _give(client, bob, list_id, lamp).status_code == 404
    # Seeing a list doesn't open it for changes.
    assert client.get("/api/wishlists", headers=anna[1]).json() == []
    assert client.patch(f"/api/wishes/{lamp}", json={"note": "x"}, headers=anna[1]).status_code == 404
    assert client.put(f"/api/wishlists/{list_id}/people", json={"user_ids": []}, headers=anna[1]).status_code == 404
    # Pictures too are only for them.
    name = client.put(f"/api/wishes/{lamp}/picture", content=PNG).json()["wishes"][0]["image"]
    url = f"{SHARED}/{list_id}/pictures/{name}"
    assert client.get(url, headers=anna[1]).content == PNG
    assert client.get(url, headers=bob[1]).status_code == client.get(url).status_code == 404


def test_choosing_people(client, people, shared, sent):
    list_id, _, _ = shared
    url = f"/api/wishlists/{list_id}/people"
    me = client.get("/api/me").json()["id"]
    both = [people["anna"][0], people["bob"][0]]
    # Not with yourself, and only the new one is told.
    assert [p["username"] for p in client.put(url, json={"user_ids": [*both, me]}).json()["people"]] == ["anna", "bob"]
    assert [uid for uid, _ in sent] == both
    assert client.put(url, json={"user_ids": [9999]}).status_code == 404
    assert client.put(url, json={"user_ids": []}).json()["people"] == []
    assert client.get(SHARED, headers=people["anna"][1]).json() == []


def test_the_owner_never_finds_out(client, people, shared):
    list_id, lamp, socks = shared

    def owner_sees():
        return [client.get("/api/wishlists").json(), client.get(f"/api/wishlists/{list_id}").json(), client.get(SHARED).json()]

    before = owner_sees()
    assert _give(client, people["anna"], list_id, lamp).json()["taken"] == {str(lamp): 1}
    _give(client, people["anna"], list_id, socks, 2)
    assert owner_sees() == before
    me = (0, {})
    assert _give(client, me, list_id, lamp).status_code == 404  # not "already taken"


def test_in_step_with_the_link(client, people, shared):
    list_id, lamp, socks = shared
    anna = people["anna"]
    guest = TestClient(open_app())
    link = client.post(f"/api/wishlists/{list_id}/link").json()["link"]["token"]

    def outside(wish, count=1):
        return guest.post(f"/api/open/{link}/reserve", json={"wish_id": wish, "count": count}, headers={"X-Open-Key": "carl"})

    assert outside(lamp).status_code == 200
    assert _give(client, anna, list_id, lamp).status_code == 409
    assert _give(client, anna, list_id, socks, 2).status_code == 200
    assert outside(socks, 2).status_code == 409
    assert outside(socks, 1).json()["taken"] == {str(lamp): 1, str(socks): 3}
    got = client.get(SHARED, headers=anna[1]).json()[0]
    assert got["taken"] == {str(lamp): 1, str(socks): 3}
    assert [(m["title"], m["count"]) for m in got["mine"]] == [("Socks", 2)]
    # Giving back is only for what is one's own.
    assert _give(client, anna, list_id, lamp, 0).json()["taken"][str(lamp)] == 1
    assert _give(client, anna, list_id, socks, 0).json()["mine"] == []


def test_a_giver_hears_that_a_wish_is_gone(client, people, shared):
    list_id, lamp, _ = shared
    _give(client, people["anna"], list_id, lamp)
    client.delete(f"/api/wishes/{lamp}")
    got = client.get(SHARED, headers=people["anna"][1]).json()[0]
    assert [w["title"] for w in got["wishes"]] == ["Socks"]
    assert [(m["title"], m["gone"]) for m in got["mine"]] == [("Lamp", "removed")]
    assert _give(client, people["anna"], list_id, lamp, 0).json()["mine"] == []


def test_taken_off_and_deleted(client, people, shared):
    list_id, lamp, _ = shared
    anna, bob = people["anna"], people["bob"]
    _give(client, anna, list_id, lamp)
    # Off the list, the reservation stands: they may have bought it.
    client.put(f"/api/wishlists/{list_id}/people", json={"user_ids": [bob[0]]})
    assert _give(client, anna, list_id, lamp, 0).status_code == 404
    assert _give(client, bob, list_id, lamp).status_code == 409
    # An account that is deleted takes its reservations along.
    assert client.delete(f"/api/users/{anna[0]}").status_code == 204
    assert _give(client, bob, list_id, lamp).status_code == 200
    client.delete(f"/api/wishlists/{list_id}")
    with Session(db.engine) as s:
        assert s.exec(select(WishListShare)).all() == s.exec(select(WishReservation)).all() == []


def test_everyone_sees_the_order(client, people, shared):
    list_id, lamp, socks = shared
    link = client.post(f"/api/wishlists/{list_id}/link").json()["link"]["token"]

    def seen():
        page = TestClient(open_app()).get(f"/api/open/{link}").json()["data"]
        inside = client.get(SHARED, headers=people["anna"][1]).json()[0]
        return [(d["prioritized"], [w["title"] for w in d["wishes"]]) for d in (page, inside)]

    client.patch(f"/api/wishlists/{list_id}", json={"prioritized": True})
    client.put(f"/api/wishlists/{list_id}/order", json={"ids": [socks, lamp]})
    assert seen() == [(True, ["Socks", "Lamp"])] * 2
    client.patch(f"/api/wishlists/{list_id}", json={"prioritized": False})
    assert seen() == [(False, ["Lamp", "Socks"])] * 2
    assert client.put(f"/api/wishlists/{list_id}/order", json={"ids": [lamp]}, headers=people["anna"][1]).status_code == 404
