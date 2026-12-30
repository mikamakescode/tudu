"""Finds shops that sell a wish: in one country, anywhere, or only in shops the person saved.

The addresses come from SearXNG (see picture_search.py). Each page is then read the same
way as a link someone pastes (see shop_page.py), for its price and picture.
"""

import asyncio
import re
from itertools import chain, zip_longest
from typing import NamedTuple
from urllib.parse import urlsplit

from . import picture_search, shop_page
from .i18n import N_, tr
from .wish_models import PreviewRead, ShopFound

# How many pages to read, how many to answer with, and how long a shop may take.
READ = 14
MOST = 10
PATIENCE = 8
# How many questions to ask the search engines at once; more and they stop answering.
QUESTIONS = 6


class Country(NamedTuple):
    name: str
    ending: str
    # For the search engines.
    locale: str
    buy: str
    # How shops with one address for the whole world call it: "ikea.com/dk/da", "lego.com/da-dk".
    codes: tuple[str, ...]


def _country(name: str, ending: str, locale: str, buy: str) -> Country:
    lang, cc = locale.lower().split("-")
    return Country(name, ending, locale, buy, (cc, lang, f"{lang}-{cc}", f"{cc}-{lang}", f"en-{cc}", f"{cc}-en"))


COUNTRIES = {
    "dk": _country(N_("Denmark"), ".dk", "da-DK", "køb"),
    "de": _country(N_("Germany"), ".de", "de-DE", "kaufen"),
    "se": _country(N_("Sweden"), ".se", "sv-SE", "köp"),
    "no": _country(N_("Norway"), ".no", "nb-NO", "kjøp"),
    "fi": _country(N_("Finland"), ".fi", "fi-FI", "osta"),
    "nl": _country(N_("Netherlands"), ".nl", "nl-NL", "kopen"),
    "fr": _country(N_("France"), ".fr", "fr-FR", "acheter"),
    # "/en" alone is any country's English page.
    "uk": Country(N_("United Kingdom"), ".uk", "en-GB", "buy", ("uk", "gb", "en-gb", "en-uk", "gb-en", "uk-en")),
    "at": _country(N_("Austria"), ".at", "de-AT", "kaufen"),
    "es": _country(N_("Spain"), ".es", "es-ES", "comprar"),
    "it": _country(N_("Italy"), ".it", "it-IT", "acquista"),
    "pl": _country(N_("Poland"), ".pl", "pl-PL", "kup"),
}
_CODES = {code for c in COUNTRIES.values() for code in c.codes}

# Not shops that sell it new: second-hand, price comparison, reviews, encyclopedias and social
# media. They can still be saved as a shop, and are searched then.
_NOT_SHOPS = {
    "dba", "guloggratis", "vinted", "reshopper", "pricerunner", "prisjagt", "prisjakt", "pricespy", "kelkoo", "idealo",
    "geizhals", "ceneo", "trustpilot", "wikipedia", "facebook", "instagram", "pinterest", "youtube", "reddit", "linkedin",
    "tiktok", "kleinanzeigen", "blocket", "tradera", "marktplaats", "leboncoin", "gumtree", "wallapop", "subito", "olx",
}
_NOT_SHOP_SITES = ("finn.no", "tori.fi")


def _parts(url: str) -> tuple[str, list[str], bool] | None:
    """The shop's name on the web, the steps after it, and whether there is a question in the address."""
    try:
        parts = urlsplit(url)
        host = (parts.hostname or "").encode("idna").decode().lower().removeprefix("www.")
    except ValueError:
        return None
    if parts.scheme not in ("http", "https") or len(url) > 2000 or not re.fullmatch(r"([a-z0-9-]+\.)+[a-z][a-z0-9-]+", host):
        return None
    return host, [s for s in parts.path.split("/") if s], bool(parts.query)


def _code(step: str) -> str:
    return step.lower().replace("_", "-")


def site_of(url: str) -> str:
    """The shop an address belongs to: "shop.dk", or "ikea.com/dk" for one country's part of it. "" = none."""
    found = _parts(url)
    if not found:
        return ""
    host, steps, _ = found
    if any(host.endswith(c.ending) for c in COUNTRIES.values()):
        return host
    country = []
    for s in steps[:2]:
        if _code(s) not in _CODES:
            break
        country.append(s.lower())
    return "/".join([host, *country])


def _is_page(url: str) -> bool:
    """A front page sells nothing in particular."""
    found = _parts(url)
    return bool(found) and (found[2] or len(found[1]) > site_of(url).count("/"))


def _is_shop(url: str) -> bool:
    host = _parts(url)[0]
    return not _NOT_SHOPS & set(host.split(".")) and not any(host == n or host.endswith("." + n) for n in _NOT_SHOP_SITES)


def _in_country(url: str, c: Country) -> bool:
    host, steps, _ = _parts(url)
    if host.endswith(c.ending):
        return True
    # Another country's shop may well have a "/de" of its own.
    if any(host.endswith(other.ending) for other in COUNTRIES.values()):
        return False
    return any(_code(s) in c.codes for s in [*steps[:2], host.split(".")[0]])


def _in_site(url: str, site: str) -> bool:
    host, steps, _ = _parts(url)
    want, *path = site.split("/")
    return (host == want or host.endswith("." + want)) and [s.lower() for s in steps[: len(path)]] == path


async def _read(url: str, title: str) -> ShopFound | None:
    try:
        page = await asyncio.wait_for(shop_page.preview(url), PATIENCE)
    except shop_page.PageGone:
        return None
    except (shop_page.ShopError, TimeoutError):
        # Many shops only let people in. The link is still good.
        page = PreviewRead(url=url)
    site = site_of(url)
    return ShopFound(**page.model_dump(exclude={"title"}), title=page.title or title or site, site=site)


def _questions(query: str, place: str, sites: list[str]) -> list[dict[str, str]]:
    # Some search engines only know "site:", others only the language or the shop's name.
    if len(sites) == 1:
        return [{"q": f"{query} site:{sites[0]}"}, {"q": f"{query} {sites[0].split('/')[0]}"}]
    if sites:
        groups = [sites[i::QUESTIONS] for i in range(min(QUESTIONS, len(sites)))]
        return [{"q": f"{query} " + " OR ".join(f"site:{s}" for s in g)} for g in groups]
    if c := COUNTRIES.get(place):
        return [{"q": f"{query} site:{c.ending}", "language": c.locale}, {"q": f"{query} {c.buy}", "language": c.locale}]
    return [{"q": f"{query} buy"}, {"q": f"{query} shop"}]


async def search(query: str, place: str = "dk", sites: list[str] | None = None) -> list[ShopFound]:
    """With sites, only those shops; else the shops of a country, or of any when it isn't one we know."""
    sites = sites or []
    answers = await asyncio.gather(
        *(picture_search.ask(N_("Shop"), categories="general", **q) for q in _questions(query, place, sites)),
        return_exceptions=True,
    )
    worked = [a for a in answers if not isinstance(a, BaseException)]
    if not worked:
        raise answers[0]

    def fits(url: str) -> bool:
        if not _is_page(url):
            return False
        if sites:
            return any(_in_site(url, s) for s in sites)
        return _is_shop(url) and (place not in COUNTRIES or _in_country(url, COUNTRIES[place]))

    pages: dict[str, str] = {}
    for x in chain.from_iterable(zip_longest(*(results for results, _ in worked))):
        url = str((x or {}).get("url") or "")
        if fits(url):
            pages.setdefault(url, str(x.get("title") or "")[:300])
    if not pages and any(unanswered for _, unanswered in worked):
        raise picture_search.SearchError(tr(picture_search.NO_ENGINES))
    read = await asyncio.gather(*(_read(url, title) for url, title in list(pages.items())[:READ]))
    # A page with a price sells something; otherwise the search engines' order stands.
    found = sorted((f for f in read if f), key=lambda f: f.price is None)
    return found[:MOST]
