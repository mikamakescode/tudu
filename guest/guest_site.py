"""TUDU's guest site: where people without an account open an invitation or a wish list.

It runs on a server that the internet can reach and knows only what has been shared. The
person's own TUDU connects to it (nothing connects the other way), picks up what visitors ask
for, and sends the answers back. While TUDU is away, visitors see the last copy of the page and
are asked to come back later if they want to answer.

Settings: TUDU_GUEST_KEY (the same long secret as in TUDU's .env), TUDU_GUEST_DATA (a folder for
the copies) and TUDU_GUEST_STATIC (the built web files).
"""

import asyncio
import hmac
import html
import json
import os
import secrets
import time
from collections import deque
from pathlib import Path

from fastapi import Depends, FastAPI, Header, HTTPException, Request, Response
from fastapi.staticfiles import StaticFiles

KEEP_WAITING_SEC = 25  # how long TUDU's "anything new?" is held
ANSWER_WITHIN_SEC = 12
MAX_BODY = 64 * 1024
MAX_WAITING = 200
# Requests from one address, per ten minutes. A household or a workplace can share one.
MAX_REQUESTS, WINDOW = 600, 600

AWAY = "This can't be saved right now, because the host's server isn't answering. Please try again a little later."
GONE = "This link doesn't work any more. Ask the person who sent it for a new one."
PRIVATE = {
    "Cache-Control": "no-store",
    "X-Robots-Tag": "noindex, nofollow",
    "Referrer-Policy": "no-referrer",
    "X-Content-Type-Options": "nosniff",
}


class Site:
    def __init__(self, data: Path) -> None:
        self.file = data / "pages.json"
        self.pages: dict[str, dict] = json.loads(self.file.read_text("utf-8")) if self.file.exists() else {}
        self.run = secrets.token_hex(8)
        self.queue: deque[dict] = deque()
        self.news = asyncio.Event()
        self.answers: dict[str, asyncio.Future] = {}
        self.asking = 0
        self.last_asked = float("-inf")
        self.seen: dict[str, deque[float]] = {}

    def save(self) -> None:
        self.file.parent.mkdir(parents=True, exist_ok=True)
        new = self.file.with_suffix(".new")
        new.write_text(json.dumps(self.pages), "utf-8")
        new.replace(self.file)

    @property
    def tudu_is_there(self) -> bool:
        return self.asking > 0 or time.monotonic() - self.last_asked < 5

    def count(self, address: str) -> None:
        now = time.monotonic()
        if len(self.seen) > 5000:
            self.seen = {a: times for a, times in self.seen.items() if times and times[-1] > now - WINDOW}
        times = self.seen.setdefault(address, deque())
        while times and times[0] < now - WINDOW:
            times.popleft()
        if len(times) >= MAX_REQUESTS:
            raise HTTPException(429, "Too many requests. Try again in a few minutes.")
        times.append(now)

    async def ask_tudu(self, req: dict) -> Response | None:
        """Pass a visitor's request on. None if TUDU doesn't answer."""
        if not self.tudu_is_there or len(self.answers) >= MAX_WAITING:
            return None
        req = {**req, "id": secrets.token_urlsafe(12)}
        answer: asyncio.Future = asyncio.get_running_loop().create_future()
        self.answers[req["id"]] = answer
        self.queue.append(req)
        self.news.set()
        try:
            return await asyncio.wait_for(answer, ANSWER_WITHIN_SEC)
        except TimeoutError:
            return None
        finally:
            self.answers.pop(req["id"], None)
            if req in self.queue:
                self.queue.remove(req)

    async def next_requests(self) -> list[dict]:
        self.asking += 1
        try:
            if not self.queue:
                self.news.clear()
                try:
                    await asyncio.wait_for(self.news.wait(), KEEP_WAITING_SEC)
                except TimeoutError:
                    pass
            found = list(self.queue)
            self.queue.clear()
            return found
        finally:
            self.asking -= 1
            self.last_asked = time.monotonic()


def create_site(key: str, data: Path, static: Path) -> FastAPI:
    if len(key) < 20:
        raise SystemExit("Set TUDU_GUEST_KEY to a long secret (at least 20 characters), the same one as in TUDU's .env")
    app = FastAPI(title="TUDU guest site", docs_url=None, redoc_url=None, openapi_url=None)
    site = Site(data)
    app.state.site = site

    def tudu(authorization: str = Header("")) -> None:
        if not hmac.compare_digest(authorization.encode(), f"Bearer {key}".encode()):
            raise HTTPException(401, "Wrong key")

    @app.get("/health")
    def health():
        return {"ok": True, "tudu_connected": site.tudu_is_there}

    # ---------- For TUDU ----------

    @app.post("/bridge/next", dependencies=[Depends(tudu)])
    async def bridge_next():
        return {"run": site.run, "requests": await site.next_requests()}

    @app.post("/bridge/answer/{req_id}", dependencies=[Depends(tudu)], status_code=204)
    async def bridge_answer(req_id: str, request: Request, x_status: int = Header()):
        body = await request.body()
        waiting = site.answers.get(req_id)
        if waiting is not None and not waiting.done():
            waiting.set_result(Response(body, x_status, media_type=request.headers.get("content-type"), headers=PRIVATE))

    @app.post("/bridge/pages", dependencies=[Depends(tudu)], status_code=204)
    async def bridge_pages(request: Request):
        """The pages that changed, and the tokens of all that exist: any other copy is deleted."""
        body = await request.json()
        keep = set(body["all"])
        site.pages = {t: p for t, p in {**site.pages, **body["changed"]}.items() if t in keep}
        site.save()

    # ---------- For visitors ----------

    @app.api_route("/api/open/{path:path}", methods=["GET", "POST", "PUT", "PATCH", "DELETE"])
    async def visitor(path: str, request: Request, x_open_key: str | None = Header(None)):
        site.count(request.client.host if request.client else "")
        body = b""
        async for chunk in request.stream():
            body += chunk
            if len(body) > MAX_BODY:
                raise HTTPException(413, "That's too much text")
        token = path.split("/")[0]
        try:
            text = body.decode()
        except UnicodeDecodeError:
            raise HTTPException(400, "That isn't text") from None
        answer = await site.ask_tudu({
            "method": request.method,
            "path": request.scope["raw_path"].decode("ascii").partition("/api/open/")[2],
            "key": (x_open_key or "")[:100],
            "type": request.headers.get("content-type", "")[:100],
            "lang": request.headers.get("x-tudu-language", "")[:5],
            "body": text,
        })
        if answer is not None:
            return answer
        if request.method == "GET" and path == token:
            page = site.pages.get(token)
            if page is None:
                raise HTTPException(404, GONE, headers=PRIVATE)
            return Response(json.dumps({**page["show"], "away": True}), media_type="application/json", headers=PRIVATE)
        raise HTTPException(503, AWAY, headers=PRIVATE)

    template = (static / "open.html").read_text("utf-8")

    @app.get("/open/{token}")
    def page(token: str):
        found = site.pages.get(token)
        text = template
        if found:
            # The same as fill_head() in backend/app/public_links.py.
            title, about = html.escape(found["title"]), html.escape(found["description"])
            head = f'<title>{title}</title><meta property="og:title" content="{title}" /><meta property="og:type" content="website" />'
            if about:
                head += f'<meta name="description" content="{about}" /><meta property="og:description" content="{about}" />'
            text = template.replace("<title>TUDU</title>", head, 1)
        # A link made seconds ago may not be here yet, so the page itself asks TUDU.
        return Response(text, media_type="text/html", headers={**PRIVATE, "X-Frame-Options": "DENY"})

    @app.get("/")
    def nothing():
        return Response("Nothing to see here. Open the link you were sent.", media_type="text/plain", headers=PRIVATE)

    app.mount("/", StaticFiles(directory=static), name="static")
    return app


if __name__ == "__main__":
    import uvicorn

    uvicorn.run(
        create_site(
            os.environ.get("TUDU_GUEST_KEY", ""),
            Path(os.environ.get("TUDU_GUEST_DATA", "./data")),
            Path(os.environ.get("TUDU_GUEST_STATIC", "./static")),
        ),
        host="0.0.0.0",
        port=8000,
        proxy_headers=True,
        forwarded_allow_ips="*",
        server_header=False,
    )
