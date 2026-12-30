"""The connection to the guest site: a small server on the internet (guest/ in this repository)
where people without an account open invitations and wish lists.

This server stays private. It connects out to the guest site and asks, over and over, what
visitors want ("next"); the guest site answers as soon as someone does something. Each request
is then handled here by the open routes alone, and the answer sent back. The guest site also
gets a copy of every shared page, to show while this server is away.
"""

import asyncio
import hashlib
import json
import logging

import httpx
from sqlmodel import Session, select

from . import db
from .config import settings
from .models import PublicLink
from .open_routes import open_app
from .public_links import preview

log = logging.getLogger("tudu")

# The guest site holds a "next" for up to 25 seconds.
WAIT = httpx.Timeout(15, read=40)
COPY_EVERY_SEC = 20

# Tests put a fake guest site here.
transport: httpx.AsyncBaseTransport | None = None


def shared_pages() -> dict[str, dict]:
    with Session(db.engine) as session:
        found = {link.token: preview(session, link) for link in session.exec(select(PublicLink))}
    return {token: page for token, page in found.items() if page is not None}


class Bridge:
    def __init__(self) -> None:
        self.site = httpx.AsyncClient(
            base_url=settings.guest_url,
            headers={"Authorization": f"Bearer {settings.guest_key}"},
            timeout=WAIT,
            transport=transport,
        )
        self.home = httpx.AsyncClient(transport=httpx.ASGITransport(app=open_app(), raise_app_exceptions=False), base_url="http://home")
        # What the guest site has. None = not known, so everything is sent (even "nothing is shared").
        self.sent: dict[str, str] | None = None
        # The guest site's own number, new each time it starts, so its copies can be sent again.
        self.run: str | None = None
        self.working: set[asyncio.Task] = set()

    async def close(self) -> None:
        for task in self.working:
            task.cancel()
        await self.site.aclose()
        await self.home.aclose()

    async def copy_pages(self) -> None:
        """Send the pages that changed since last time, and which ones still exist."""
        pages = await asyncio.to_thread(shared_pages)
        marks = {t: hashlib.sha256(json.dumps(p, sort_keys=True).encode()).hexdigest() for t, p in pages.items()}
        if marks == self.sent:
            return
        changed = {t: p for t, p in pages.items() if (self.sent or {}).get(t) != marks[t]}
        (await self.site.post("/bridge/pages", json={"changed": changed, "all": sorted(pages)})).raise_for_status()
        self.sent = marks

    async def handle(self, req: dict) -> None:
        headers = {k: v for k, v in (("X-Open-Key", req.get("key")), ("Content-Type", req.get("type")), ("X-Tudu-Language", req.get("lang"))) if v}
        try:
            url = httpx.URL("http://home/api/open/").copy_with(raw_path=b"/api/open/" + str(req["path"]).encode("ascii"))
            res = await self.home.request(req["method"], url, headers=headers, content=(req.get("body") or "").encode())
            await self.site.post(
                f"/bridge/answer/{req['id']}",
                content=res.content,
                headers={"X-Status": str(res.status_code), "Content-Type": res.headers.get("content-type", "application/json")},
            )
        except Exception:
            log.warning("A guest's request couldn't be answered", exc_info=True)
        if req["method"] != "GET":
            await self.try_copy()

    async def try_copy(self) -> None:
        try:
            await self.copy_pages()
        except httpx.HTTPError as e:
            log.warning("Couldn't update the guest site: %s", e)

    async def next(self) -> None:
        res = await self.site.post("/bridge/next")
        res.raise_for_status()
        answer = res.json()
        if answer["run"] != self.run:
            self.run, self.sent = answer["run"], None
            await self.try_copy()
        for req in answer["requests"]:
            task = asyncio.create_task(self.handle(req))
            self.working.add(task)
            task.add_done_callback(self.working.discard)

    async def keep_copying(self) -> None:
        while True:
            await asyncio.sleep(COPY_EVERY_SEC)
            if self.run is not None:
                try:
                    await self.try_copy()
                except Exception:
                    log.exception("Copying pages to the guest site failed")


async def run_bridge() -> None:
    bridge = Bridge()
    copier = asyncio.create_task(bridge.keep_copying())
    pause = 1
    try:
        while True:
            try:
                await bridge.next()
                if pause > 1:
                    log.info("Connected to the guest site again")
                pause = 1
            except Exception as e:
                if pause == 1:
                    log.warning("No connection to the guest site at %s: %s", settings.guest_url, e)
                await asyncio.sleep(pause)
                pause = min(60, pause * 2)
    finally:
        copier.cancel()
        await bridge.close()
