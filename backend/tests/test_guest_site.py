"""Pages without an account, straight from TUDU and through the guest site."""

import asyncio
import importlib.util
from pathlib import Path

import httpx
import pytest
from fastapi import APIRouter, Depends
from sqlmodel import Session

from app import db, guest_bridge, open_routes, public_links
from app.config import settings
from app.models import PublicLink
from app.public_links import OpenPage, VisitorKey, drop_link, make_link, open_page, read_link, visitor

spec = importlib.util.spec_from_file_location("guest_site", Path(__file__).parents[2] / "guest" / "guest_site.py")
guest_site = importlib.util.module_from_spec(spec)
spec.loader.exec_module(guest_site)

KEY = "k" * 32


@pytest.fixture
def board(monkeypatch):
    """A made-up kind of page that visitors can write on."""
    said = []
    monkeypatch.setitem(public_links._pages, "board", None)

    @open_page("board")
    def show(session, link, key):
        return OpenPage(title="Board <1>", description="Say hi", data={"said": list(said), "key": key})

    router = APIRouter(prefix="/api/open")

    @router.post("/{token}/say", status_code=201)
    def say(body: dict, link: PublicLink = Depends(visitor("board")), key: str | None = VisitorKey):
        said.append([key, body["text"]])
        return {"ok": True}

    monkeypatch.setattr(open_routes, "OPEN_ROUTERS", [*open_routes.OPEN_ROUTERS, router])
    public_links._changes.clear()


def _link(client) -> str:
    me = client.get("/api/me").json()["id"]
    with Session(db.engine) as s:
        link = make_link(s, me, "board", 1)
        assert make_link(s, me, "board", 1).token == link.token
        s.commit()
        return link.token


def _drop():
    with Session(db.engine) as s:
        drop_link(s, "board", 1)
        s.commit()


def test_link_opens_one_page(client, board):
    token = _link(client)
    client.headers.pop("Authorization")
    r = client.get(f"/api/open/{token}")
    assert r.json() == {"kind": "board", "title": "Board <1>", "data": {"said": [], "key": None}}
    assert r.headers["cache-control"] == "no-store" and "noindex" in r.headers["x-robots-tag"]
    assert client.get("/api/open/other").status_code == 404
    assert client.get("/api/tasks").status_code == 401
    _drop()
    assert client.get(f"/api/open/{token}").status_code == 404


def test_page_preview_is_escaped(client, board):
    token = _link(client)
    template = "<head><title>TUDU</title></head>"
    with Session(db.engine) as s:
        page = public_links.render(template, s, token)
        assert b"<title>Board &lt;1&gt;</title>" in page.body and b'content="Say hi"' in page.body
        gone = public_links.render(template, s, "nope")
        assert gone.status_code == 404 and b"<title>TUDU</title>" in gone.body


def test_too_many_changes(client, board, monkeypatch):
    monkeypatch.setattr(public_links, "MAX_CHANGES", 2)
    token = _link(client)
    app = open_routes.open_app()
    from fastapi.testclient import TestClient

    guest = TestClient(app)
    codes = [guest.post(f"/api/open/{token}/say", json={"text": "hi"}).status_code for _ in range(3)]
    assert codes == [201, 201, 429]
    assert guest.get(f"/api/open/{token}").status_code == 200
    assert guest.get("/api/tasks").status_code == 404  # nothing but the open routes


def test_link_address(client, monkeypatch):
    link = PublicLink(token="abc", kind="board", target_id=1)
    assert read_link(link).url == "/open/abc"
    monkeypatch.setattr(settings, "guest_url", "https://guests.example.org")
    assert read_link(link).url == "https://guests.example.org/open/abc"


def test_through_the_guest_site(client, board, monkeypatch, tmp_path):
    (tmp_path / "static").mkdir()
    (tmp_path / "static" / "open.html").write_text("<title>TUDU</title>")
    token = _link(client)
    monkeypatch.setattr(settings, "guest_url", "http://guests")
    monkeypatch.setattr(settings, "guest_key", KEY)
    monkeypatch.setattr(guest_site, "KEEP_WAITING_SEC", 0.2)
    monkeypatch.setattr(guest_site, "ANSWER_WITHIN_SEC", 5)

    async def run():
        site = guest_site.create_site(KEY, tmp_path / "copies", tmp_path / "static")
        transport = httpx.ASGITransport(app=site)
        monkeypatch.setattr(guest_bridge, "transport", transport)
        async with httpx.AsyncClient(transport=transport, base_url="http://guests") as guest:
            # The bridge is only for TUDU.
            assert (await guest.post("/bridge/next")).status_code == 401
            assert (await guest.post("/bridge/pages", json={}, headers={"Authorization": "Bearer x"})).status_code == 401
            # Before TUDU has connected there is nothing to show.
            assert (await guest.get(f"/api/open/{token}")).status_code == 404
            assert (await guest.post(f"/api/open/{token}/say", json={"text": "x"})).status_code == 503

            bridge = asyncio.create_task(guest_bridge.run_bridge())
            for _ in range(100):
                await asyncio.sleep(0.02)
                if site.state.site.pages:
                    break
            assert "Board &lt;1&gt;" in (await guest.get(f"/open/{token}")).text

            r = await guest.post(f"/api/open/{token}/say", json={"text": "hæ 🎉"}, headers={"X-Open-Key": "me"})
            assert r.status_code == 201 and r.json() == {"ok": True}
            r = await guest.get(f"/api/open/{token}", headers={"X-Open-Key": "me"})
            assert r.json()["data"] == {"said": [["me", "hæ 🎉"]], "key": "me"} and "away" not in r.json()
            assert (await guest.get("/api/open/nope")).status_code == 404
            assert (await guest.get(f"/api/open/{token}/../../tasks")).status_code == 404
            big = await guest.post(f"/api/open/{token}/say", json={"text": "x" * 70000})
            assert big.status_code == 413

            bridge.cancel()
            await asyncio.gather(bridge, return_exceptions=True)
            site.state.site.last_asked = float("-inf")
            # TUDU is away: the last copy, without anyone's key, and no changes.
            r = (await guest.get(f"/api/open/{token}", headers={"X-Open-Key": "me"})).json()
            assert r["away"] is True and r["data"] == {"said": [["me", "hæ 🎉"]], "key": None}
            assert (await guest.post(f"/api/open/{token}/say", json={"text": "x"})).status_code == 503

            # A link that was switched off disappears from the guest site.
            _drop()
            bridge = asyncio.create_task(guest_bridge.run_bridge())
            for _ in range(100):
                await asyncio.sleep(0.02)
                if not site.state.site.pages:
                    break
            assert (await guest.get(f"/api/open/{token}")).status_code == 404
            assert guest_site.Site(tmp_path / "copies").pages == {}
            bridge.cancel()
            await asyncio.gather(bridge, return_exceptions=True)

    asyncio.run(run())
