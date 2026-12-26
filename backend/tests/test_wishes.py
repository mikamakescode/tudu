import asyncio

import httpx
import pytest

from app import picture_search, shop_page
from app.config import settings

from .test_accounts import _login

PNG = b"\x89PNG\r\n\x1a\nnot really a picture"

SHOP = """<html><head><title>Shop</title><meta property="og:title" content="Lamp | Shop">
<meta property="og:image" content="/lamp.png">
<script type="application/ld+json">{"@graph": [{"@type": "BreadcrumbList"}, {"@type": "Product",
"name": "Desk &amp; lamp", "offers": {"@type": "Offer", "price": "1.299,00", "priceCurrency": "DKK"}}]}</script></head></html>"""


@pytest.fixture
def shop(monkeypatch):
    """A pretend web with one shop, one home router and a redirect between them."""
    def answer(r: httpx.Request) -> httpx.Response:
        if r.url.path == "/lamp":
            return httpx.Response(200, html=SHOP)
        if r.url.path == "/lamp.png":
            return httpx.Response(200, content=PNG, headers={"Content-Type": "image/png"})
        if r.url.path == "/script.png":
            return httpx.Response(200, content=b"<svg onload='x'/>", headers={"Content-Type": "image/png"})
        if r.url.path == "/inside":
            return httpx.Response(302, headers={"Location": "http://router.lan/"})
        return httpx.Response(404)

    async def addresses(host: str) -> list[str]:
        return ["192.168.1.1"] if host.endswith(".lan") else ["93.184.216.34"]

    monkeypatch.setattr(shop_page, "transport", httpx.MockTransport(answer))
    monkeypatch.setattr(shop_page, "_addresses", addresses)


def _list(client, title="Birthday", **kw):
    return client.post("/api/wishlists", json={"title": title, **kw}).json()


def _wish(client, list_id, title="Lamp", **kw):
    r = client.post(f"/api/wishlists/{list_id}/wishes", json={"title": title, **kw})
    assert r.status_code == 201, r.text
    return next(w for w in r.json()["wishes"] if w["title"] == title)


def _pictures():
    folder = settings.data_dir / "wish-images"
    return list(folder.iterdir()) if folder.exists() else []


def test_lists_and_wishes(client):
    w = _list(client, day="2027-02-06", note="Size M")
    _wish(client, w["id"], "Socks", quantity=3)
    lamp = _wish(client, w["id"], "Lamp", url="shop.example/lamp", price=199.5, currency="kr", favourite=True)
    assert lamp["url"] == "https://shop.example/lamp"
    got = client.get(f"/api/wishlists/{w['id']}").json()
    assert [x["title"] for x in got["wishes"]] == ["Lamp", "Socks"]  # the most wanted first

    url = f"/api/wishes/{lamp['id']}"
    got = client.patch(url, json={"price": None, "received": True, "note": "Green"}).json()["wishes"][0]
    assert got["price"] is None and got["received"] and got["note"] == "Green"
    assert client.patch(url, json={"url": "javascript:alert(1)"}).status_code == 422
    assert client.patch(url, json={"quantity": 0}).status_code == 422
    assert [x["title"] for x in client.delete(url).json()["wishes"]] == ["Socks"]
    assert client.patch(url, json={"note": "x"}).status_code == 404

    changed = client.patch(f"/api/wishlists/{w['id']}", json={"title": "40!", "day": None}).json()
    assert (changed["title"], changed["day"], changed["note"]) == ("40!", None, "Size M")
    assert client.delete(f"/api/wishlists/{w['id']}").status_code == 204
    assert client.get("/api/wishlists").json() == []


def _titles(w):
    return [x["title"] for x in w["wishes"]]


def test_order_of_priority(client):
    w = _list(client, prioritized=True)
    url = f"/api/wishlists/{w['id']}"
    assert w["prioritized"]
    a, b, c = (_wish(client, w["id"], t)["id"] for t in "ABC")
    assert _titles(client.get(url).json()) == ["A", "B", "C"]
    # A mark doesn't move a wish, and one the app didn't know about yet goes last.
    client.patch(f"/api/wishes/{b}", json={"favourite": True})
    assert _titles(client.put(f"{url}/order", json={"ids": [c, 9999, a]}).json()) == ["C", "A", "B"]
    assert _wish(client, w["id"], "D")["title"] == "D"
    assert _titles(client.get(url).json()) == ["C", "A", "B", "D"]
    # Off: the marked ones first, as they were added. The order is there again when it's switched on.
    assert _titles(client.patch(url, json={"prioritized": False}).json()) == ["B", "A", "C", "D"]
    assert _titles(client.patch(url, json={"prioritized": True}).json()) == ["C", "A", "B", "D"]


def test_lists_from_before_have_no_order(client):
    from sqlalchemy import text

    from app import db

    w = _list(client)
    _wish(client, w["id"], "Old"), _wish(client, w["id"], "Dear", favourite=True)
    with db.engine.begin() as con:
        con.execute(text("ALTER TABLE wishlist DROP COLUMN prioritized"))
        con.execute(text("ALTER TABLE wish DROP COLUMN sort_order"))
    db.upgrade(db.engine)
    url = f"/api/wishlists/{w['id']}"
    assert client.get(url).json()["prioritized"] is False
    # Switched on, it starts with the ones wished for the most; new ones go to the bottom.
    assert _titles(client.patch(url, json={"prioritized": True}).json()) == ["Dear", "Old"]
    _wish(client, w["id"], "New", favourite=True)
    assert _titles(client.get(url).json()) == ["Dear", "Old", "New"]


def test_details_from_a_shop(client, shop):
    r = client.post("/api/wish-preview", json={"url": "shop.example/lamp"}).json()
    assert r == {
        "url": "https://shop.example/lamp", "title": "Desk & lamp", "price": 1299, "currency": "DKK",
        "image_url": "https://shop.example/lamp.png",
    }
    w = _list(client)
    lamp = _wish(client, w["id"], image_url=r["image_url"])
    got = client.get(f"/api/wishes/{lamp['id']}/picture")
    assert got.content == PNG and got.headers["content-type"] == "image/png"
    # Something that only claims to be a picture isn't kept, but the wish is.
    assert _wish(client, w["id"], "Trap", image_url="https://shop.example/script.png")["image"] == ""


@pytest.mark.parametrize("url", ["http://router.lan/", "https://shop.example/inside", "https://shop.example/gone", "file:///etc/passwd"])
def test_no_looking_around_the_home_network(client, shop, url):
    assert client.post("/api/wish-preview", json={"url": url}).status_code == 422


@pytest.mark.parametrize(("text", "price"), [
    ("1299", 1299), ("1.299,00 kr", 1299), ("1,299.95", 1299.95), ("49,5", 49.5), ("1.299", 1299), (12.5, 12.5), ("free", None), (None, None),
])
def test_prices(text, price):
    assert shop_page._price(text) == price


def test_real_addresses_are_checked():
    with pytest.raises(shop_page.ShopError):
        asyncio.run(shop_page._check_public("http://127.0.0.1:8636/"))


def _searxng(monkeypatch, answer, status=200):
    asked = []

    def handler(r: httpx.Request) -> httpx.Response:
        asked.append(r.url)
        return httpx.Response(status, json=answer)

    monkeypatch.setattr(settings, "search_url", "http://searxng:8080")
    monkeypatch.setattr(picture_search, "transport", httpx.MockTransport(handler))
    return asked


def test_picture_search(client, monkeypatch):
    lamp = {"url": "https://www.shop.example/lamp", "title": "Lamp", "engine": "bing images"}
    asked = _searxng(monkeypatch, {"results": [
        {**lamp, "img_src": "https://shop.example/lamp.png", "thumbnail_src": "//small.example/1"},
        {**lamp, "img_src": "https://shop.example/lamp.png", "thumbnail_src": "https://small.example/again"},
        {**lamp, "img_src": "https://shop.example/two.png", "thumbnail_src": ""},
        {**lamp, "img_src": "http://shop.example/three.png", "thumbnail_src": ""},
        {**lamp, "img_src": "data:image/png;base64,x"},
        {**lamp, "engine": "pinterest", "img_src": "https://pins.example/lamp.png"},
    ]})
    got = client.post("/api/wish-pictures", json={"query": "desk lamp"}).json()
    assert got == [
        {"image_url": "https://shop.example/lamp.png", "thumb_url": "https://small.example/1", "title": "Lamp", "site": "shop.example"},
        {"image_url": "https://shop.example/two.png", "thumb_url": "https://shop.example/two.png", "title": "Lamp", "site": "shop.example"},
    ]
    assert asked[0].path == "/search"
    assert dict(asked[0].params) == {"q": "desk lamp", "format": "json", "categories": "images", "safesearch": "2"}


def test_picture_search_that_fails(client, monkeypatch):
    def ask():
        return client.post("/api/wish-pictures", json={"query": "lamp"})

    _searxng(monkeypatch, {"results": []})
    assert ask().json() == []
    _searxng(monkeypatch, {"results": [], "unresponsive_engines": [["bing images", "timeout"]]})
    assert ask().status_code == 503
    _searxng(monkeypatch, {}, 403)
    assert ask().status_code == 503
    monkeypatch.setattr(settings, "search_url", "")
    assert "set up" in ask().json()["detail"]


def test_fetching_a_found_picture(client, shop):
    def fetch(url):
        return client.post("/api/wish-pictures/fetch", json={"url": url})

    got = fetch("https://shop.example/lamp.png")
    assert got.content == PNG and got.headers["content-type"] == "image/png"
    for url in ("https://shop.example/script.png", "https://shop.example/inside", "http://router.lan/lamp.png", "file:///etc/passwd"):
        assert fetch(url).status_code == 422


def test_pictures(client):
    w = _list(client)
    lamp = _wish(client, w["id"])
    url = f"/api/wishes/{lamp['id']}/picture"
    assert client.put(url, content=b"<svg/>").status_code == 415
    first = client.put(url, content=PNG).json()["wishes"][0]["image"]
    second = client.put(url, content=PNG).json()["wishes"][0]["image"]
    assert first and second and first != second and len(_pictures()) == 1
    assert client.delete(url).json()["wishes"][0]["image"] == ""
    assert client.get(url).status_code == 404
    client.put(url, content=PNG)
    client.delete(f"/api/wishlists/{w['id']}")
    assert _pictures() == []


def test_private_and_gone_with_the_account(client):
    w = _list(client)
    lamp = _wish(client, w["id"])
    bob_id = client.post("/api/users", json={"username": "bob", "password": "bobs-pass"}).json()["id"]
    bob = _login(client, "bob", "bobs-pass")
    assert client.get("/api/wishlists", headers=bob).json() == []
    assert client.get(f"/api/wishlists/{w['id']}", headers=bob).status_code == 404
    assert client.patch(f"/api/wishes/{lamp['id']}", json={"title": "x"}, headers=bob).status_code == 404
    assert client.post(f"/api/wishlists/{w['id']}/start-over", headers=bob).status_code == 404
    his = client.post("/api/wishlists", json={"title": "Bob's"}, headers=bob).json()
    wish = client.post(f"/api/wishlists/{his['id']}/wishes", json={"title": "Boat"}, headers=bob).json()["wishes"][0]
    client.put(f"/api/wishes/{wish['id']}/picture", content=PNG, headers=bob)
    assert client.delete(f"/api/users/{bob_id}").status_code == 204
    assert _pictures() == []
    assert len(client.get("/api/wishlists").json()) == 1


def test_danish_shops(client, shop, monkeypatch):
    asked = _searxng(monkeypatch, {"results": [
        {"url": "https://www.closed.dk/lamp-9", "title": "Closed to robots"},
        {"url": "https://www.lamper.dk/lamp", "title": "From the search engine"},
        {"url": "https://shop.example/lamp", "title": "Not Danish"},
        {"url": "https://www.lamper.dk/", "title": "Front page"},
        {"url": "https://www.lamper.dk/sold-out", "title": "Gone"},
        {"url": "https://www.dba.dk/lamp", "title": "Second-hand"},
        {"url": "https://da.wikipedia.org/wiki/Lampe", "title": "Encyclopedia"},
        {"url": "https://world.example/dk/da/lamp", "title": "Closed too"},
        {"url": "https://world.example/dk/da/", "title": "Danish front page"},
        {"url": None},
    ]})

    def answer(r: httpx.Request) -> httpx.Response:
        if r.url.host == "www.lamper.dk":
            return httpx.Response(200, html=SHOP) if r.url.path == "/lamp" else httpx.Response(404)
        return httpx.Response(403)

    monkeypatch.setattr(shop_page, "transport", httpx.MockTransport(answer))
    got = client.post("/api/wish-shops", json={"query": "desk lamp"}).json()
    # The one with a price first; shops that keep Tudu out are still offered, dead links aren't.
    assert [(s["url"], s["title"], s["price"], s["currency"], s["site"]) for s in got] == [
        ("https://www.lamper.dk/lamp", "Desk & lamp", 1299.0, "DKK", "lamper.dk"),
        ("https://www.closed.dk/lamp-9", "Closed to robots", None, "", "closed.dk"),
        ("https://world.example/dk/da/lamp", "Closed too", None, "", "world.example"),
    ]
    assert {a.params["q"] for a in asked} == {"desk lamp site:.dk", "desk lamp køb"}
    assert {a.params["language"] for a in asked} == {"da-DK"}

    _searxng(monkeypatch, {"results": []})
    assert client.post("/api/wish-shops", json={"query": "lamp"}).json() == []
    _searxng(monkeypatch, {}, 500)
    assert client.post("/api/wish-shops", json={"query": "lamp"}).status_code == 503


def test_children_cannot_search_for_shops(client, monkeypatch):
    _searxng(monkeypatch, {"results": []})
    kid = client.post("/api/users", json={"username": "kid", "password": "kids-pass", "is_child": True}).json()
    assert kid["is_child"]
    login = _login(client, "kid", "kids-pass")

    def ask():
        return client.post("/api/wish-shops", json={"query": "lamp"}, headers=login).status_code

    assert client.get("/api/me", headers=login).json()["is_child"]
    assert ask() == 403
    # Pictures are for everyone.
    assert client.post("/api/wish-pictures", json={"query": "lamp"}, headers=login).status_code == 200
    # They can't change it themselves.
    assert client.patch(f"/api/users/{kid['id']}", json={"is_child": False}, headers=login).status_code == 403
    assert not client.patch(f"/api/users/{kid['id']}", json={"is_child": False}).json()["is_child"]
    assert ask() == 200


def test_a_child_is_never_an_admin(client):
    both = {"username": "kid", "password": "kids-pass", "is_child": True, "is_admin": True}
    assert client.post("/api/users", json=both).status_code == 409
    kid = client.post("/api/users", json={**both, "is_admin": False}).json()
    url = f"/api/users/{kid['id']}"
    assert client.patch(url, json={"is_admin": True}).status_code == 409
    # Setting a password leaves it a child's account.
    assert client.patch(url, json={"password": "new-password"}).json()["is_child"]
    assert client.patch(url, json={"is_child": False, "is_admin": True}).json()["is_admin"]
    assert client.patch(f"/api/users/{client.get('/api/me').json()['id']}", json={"is_child": True}).status_code == 409
