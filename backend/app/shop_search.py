"""Finds Danish shops that sell a wish.

The addresses come from SearXNG (see picture_search.py). Each page is then read the same
way as a link someone pastes (see shop_page.py), for its price and picture.
"""

import asyncio
import re
from itertools import chain, zip_longest
from urllib.parse import urlsplit

from . import picture_search, shop_page
from .wish_models import PreviewRead, ShopFound

# How many pages to read, how many to answer with, and how long a shop may take.
READ = 14
MOST = 10
PATIENCE = 8

# "ikea.com/dk/da", "lego.com/da-dk", "dk.shop.com"
_DANISH = re.compile(r"(dk|da|da[-_]dk|dk[-_]da|en[-_]dk|dk[-_]en)", re.IGNORECASE)
# Not shops that sell it new: second-hand, price comparison, reviews, encyclopedias and social media.
_NOT_SHOPS = (
    "dba.dk", "guloggratis.dk", "vinted.dk", "reshopper.com", "pricerunner.dk", "pricerunner.com", "prisjagt.dk",
    "kelkoo.dk", "idealo.dk", "trustpilot.com", "wikipedia.org", "facebook.com", "instagram.com", "pinterest.com",
    "pinterest.dk", "youtube.com", "reddit.com", "linkedin.com", "tiktok.com",
)


def _site(url: str) -> str:
    """The Danish shop at that address, or "" if it isn't a page in one."""
    try:
        parts = urlsplit(url)
        host = (parts.hostname or "").lower().removeprefix("www.")
    except ValueError:
        return ""
    if parts.scheme not in ("http", "https") or not host or len(url) > 2000:
        return ""
    if any(host == n or host.endswith("." + n) for n in _NOT_SHOPS):
        return ""
    steps = [s for s in parts.path.split("/") if s]
    if host.endswith(".dk"):
        # A front page sells nothing in particular.
        return host if steps or parts.query else ""
    country = [s for s in steps[:2] if _DANISH.fullmatch(s)]
    if not country and not _DANISH.fullmatch(host.split(".")[0]):
        return ""
    return host if len(steps) > len(country) or parts.query else ""


async def _read(url: str, title: str, site: str) -> ShopFound | None:
    try:
        page = await asyncio.wait_for(shop_page.preview(url), PATIENCE)
    except shop_page.PageGone:
        return None
    except (shop_page.ShopError, TimeoutError):
        # Many shops only let people in. The link is still good.
        page = PreviewRead(url=url)
    return ShopFound(**page.model_dump(exclude={"title"}), title=page.title or title or site, site=site)


async def search(query: str) -> list[ShopFound]:
    # Some search engines only know "site:", others only the language.
    answers = await asyncio.gather(
        picture_search.ask("Shop", q=f"{query} site:.dk", categories="general", language="da-DK"),
        picture_search.ask("Shop", q=f"{query} køb", categories="general", language="da-DK"),
        return_exceptions=True,
    )
    worked = [a for a in answers if not isinstance(a, BaseException)]
    if not worked:
        raise answers[0]
    pages: dict[str, tuple[str, str]] = {}
    for x in chain.from_iterable(zip_longest(*(results for results, _ in worked))):
        url = str((x or {}).get("url") or "")
        if site := _site(url):
            pages.setdefault(url, (str(x.get("title") or "")[:300], site))
    if not pages and any(unanswered for _, unanswered in worked):
        raise picture_search.SearchError(picture_search.NO_ENGINES)
    read = await asyncio.gather(*(_read(url, *about) for url, about in list(pages.items())[:READ]))
    # A page with a price sells something; otherwise the search engines' order stands.
    found = sorted((f for f in read if f), key=lambda f: f.price is None)
    return found[:MOST]
