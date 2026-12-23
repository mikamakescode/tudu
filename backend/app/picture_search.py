"""Finds pictures of a wish on the web, through the SearXNG that also looks up plant care."""

from typing import Any
from urllib.parse import urlsplit

import httpx

from .config import settings
from .wish_models import PictureFound

# Tests swap this for an httpx.MockTransport.
transport: httpx.AsyncBaseTransport | None = None

MOST = 30
# General search engines know products and honour safe search. The others (Pinterest,
# Wikimedia Commons...) are only used when none of these found anything.
_GENERAL = ("bing", "brave", "duckduckgo", "google", "qwant", "startpage")


class SearchError(Exception):
    """Couldn't search; the message is for the person."""


def _address(v: Any) -> str:
    v = v.strip() if isinstance(v, str) else ""
    if v.startswith("//"):
        v = f"https:{v}"
    return v if v.startswith(("http://", "https://")) and len(v) <= 4000 else ""


def _read(x: dict[str, Any]) -> PictureFound | None:
    image, small = _address(x.get("img_src")), _address(x.get("thumbnail_src"))
    # The app and a page on https can only show pictures that come over https.
    small = next((a for a in (small, image) if a.startswith("https://")), "")
    if not image or not small:
        return None
    try:
        site = (urlsplit(_address(x.get("url"))).hostname or "").removeprefix("www.")
    except ValueError:
        site = ""
    return PictureFound(image_url=image, thumb_url=small, title=str(x.get("title") or "")[:200], site=site)


async def search(query: str) -> list[PictureFound]:
    base = settings.search_url.rstrip("/")
    if not base:
        raise SearchError("Picture search isn't set up on this server")
    if not base.endswith("/search"):
        base += "/search"
    try:
        async with httpx.AsyncClient(timeout=20, transport=transport) as c:
            r = await c.get(base, params={"q": query, "format": "json", "categories": "images", "safesearch": 2})
        r.raise_for_status()
        answer = r.json()
        results = [x for x in answer.get("results", []) if isinstance(x, dict)]
    except (httpx.HTTPError, httpx.InvalidURL, ValueError, AttributeError):
        raise SearchError("The picture search didn't answer. Try again in a moment.") from None
    general = [x for x in results if str(x.get("engine") or "").startswith(_GENERAL)]
    found: dict[str, PictureFound] = {}
    for x in general or results:
        p = _read(x)
        if p:
            found.setdefault(p.image_url, p)
    if not found and answer.get("unresponsive_engines"):
        raise SearchError("The search engines didn't answer. Try again in a moment.")
    return list(found.values())[:MOST]
