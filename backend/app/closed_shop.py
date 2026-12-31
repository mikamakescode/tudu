"""What is known about a product whose shop doesn't let Tudu read the page.

Many big shops only let people in. Tudu doesn't try to get past that: it asks SearXNG
(see picture_search.py) what the search engines show for exactly that page, and otherwise
reads the name in the address. The price is never guessed.
"""

import asyncio
import re
from typing import Any
from urllib.parse import unquote, urlsplit

from . import picture_search
from .i18n import N_, tr
from .wish_models import LinkRead

PATIENCE = 8


def _page(url: Any) -> tuple[str, str] | None:
    """The same page, however the address is written."""
    try:
        parts = urlsplit(str(url or ""))
        return (parts.hostname or "").removeprefix("www."), unquote(parts.path).rstrip("/").lower()
    except ValueError:
        return None


def name_in(url: str) -> str:
    """"/skechers-vinterstoevler-choco-sk111n07v-o11.html" is "Skechers vinterstoevler choco". "" = no name in it."""
    steps = [s for s in unquote(urlsplit(url).path).split("/") if s]
    for step in reversed(steps):
        words = [w for w in re.split(r"[-_+\s]+", re.sub(r"\.\w{2,5}$", "", step)) if w]
        # Article numbers are at either end; a number in the middle belongs to the name.
        while words and re.search(r"\d", words[-1]):
            words.pop()
        while words and re.fullmatch(r"\d{4,}|(?=.*\d)(?=.*[a-z])\w{6,}", words[0], re.I):
            words.pop(0)
        if len(words) > 1 and sum(len(w) for w in words) > 5:
            name = " ".join(words)
            return (name[0].upper() + name[1:])[:300]
    return ""


async def _ask(what: str, **params: Any) -> list[dict[str, Any]]:
    try:
        return (await asyncio.wait_for(picture_search.ask(what, **params), PATIENCE))[0]
    except (picture_search.SearchError, TimeoutError):
        return []


async def look_up(url: str) -> LinkRead | None:
    """Only what belongs to this very page counts: a similar product would be the wrong present."""
    name, page = name_in(url), _page(url)
    if not name or not page:
        return None
    # With the article number, which finds the page itself.
    words = re.sub(r"\.\w{2,5}$", "", page[1].rsplit("/", 1)[-1]).replace("-", " ")
    pages, pictures = await asyncio.gather(
        _ask(N_("Shop"), q=f"{words} site:{page[0]}", categories="general"),
        _ask(N_("Picture"), q=f"{words} {page[0]}", categories="images"),
    )
    title = next((t for x in pages if _page(x.get("url")) == page and (t := str(x.get("title") or "").strip())), "")
    found = (picture_search.read(x) for x in pictures if _page(x.get("url")) == page)
    image = next((p.image_url for p in found if p), "")
    return LinkRead(
        url=url,
        title=(title or name)[:300],
        image_url=image,
        hint=tr("This shop doesn't let Tudu read its pages. Check the name and fill in the price yourself.") if image
        else tr("This shop doesn't let Tudu read its pages. Check the name, and add the price and a picture yourself."),
    )
