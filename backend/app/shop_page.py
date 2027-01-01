"""Reads a product's name, price and picture from a shop's web page.

Shops describe their products for search engines and link previews: JSON-LD
(schema.org Product) and Open Graph <meta> tags. That is all this looks at.
The address comes from a person, so requests to the home network are refused.
"""

import asyncio
import ipaddress
import html as htmllib
import json
import re
import socket
from html.parser import HTMLParser
from typing import Any
from urllib.parse import urljoin, urlsplit

import httpx

from .i18n import tr
from .wish_models import PreviewRead

# Tests swap this for an httpx.MockTransport.
transport: httpx.AsyncBaseTransport | None = None

HEADERS = {
    "User-Agent": "Mozilla/5.0 (compatible; Tudu; +https://github.com/mikamakescode/tudu)",
    "Accept-Language": "en,da;q=0.8,*;q=0.5",
}
MAX_PAGE = 3 * 1024 * 1024
MAX_PICTURE = 10 * 1024 * 1024
MAX_HOPS = 5


class ShopError(Exception):
    """Couldn't read the page; the message is for the person."""


class PageGone(ShopError):
    """There is no page at that address (any more)."""


class PageClosed(ShopError):
    """The shop only lets people in, not programs. The link itself may be fine."""


async def _addresses(host: str) -> list[str]:
    try:
        found = await asyncio.get_running_loop().getaddrinfo(host, None, type=socket.SOCK_STREAM)
    except (OSError, UnicodeError):
        raise ShopError(tr("Couldn't find that website")) from None
    return [f[4][0] for f in found]


async def _check_public(url: str) -> None:
    parts = urlsplit(url)
    if parts.scheme not in ("http", "https") or not parts.hostname:
        raise ShopError(tr("That isn't a web address"))
    for a in await _addresses(parts.hostname):
        if not ipaddress.ip_address(a.split("%")[0]).is_global:
            raise ShopError(tr("That address is on a private network"))


async def _get(url: str, accept: str, limit: int) -> tuple[str, str, bytes, str]:
    """The final address, content type, body and charset. Follows redirects itself, to check each one."""
    async with httpx.AsyncClient(timeout=15, headers={**HEADERS, "Accept": accept}, transport=transport) as c:
        for _ in range(MAX_HOPS):
            await _check_public(url)
            try:
                async with c.stream("GET", url) as r:
                    if r.is_redirect:
                        url = urljoin(url, r.headers.get("location", ""))
                        continue
                    if r.status_code in (404, 410):
                        raise PageGone(tr("The shop didn't let Tudu read that page"))
                    if r.status_code != 200:
                        raise PageClosed(tr("The shop didn't let Tudu read that page"))
                    body = b""
                    async for chunk in r.aiter_bytes():
                        body += chunk
                        if len(body) > limit:
                            raise ShopError(tr("That page is too big"))
                    mime = r.headers.get("content-type", "").split(";")[0].strip().lower()
                    return url, mime, body, r.charset_encoding or "utf-8"
            except (httpx.HTTPError, httpx.InvalidURL):
                raise ShopError(tr("Couldn't reach that website")) from None
    raise ShopError(tr("That address keeps sending Tudu elsewhere"))


class _Head(HTMLParser):
    """Collects the <meta> tags, the <title> and the JSON-LD blocks."""

    def __init__(self) -> None:
        super().__init__(convert_charrefs=True)
        self.meta: dict[str, str] = {}
        self.title = ""
        self.blocks: list[str] = []
        self._in = ""

    def handle_starttag(self, tag, attrs):
        a = {k: v or "" for k, v in attrs}
        if tag == "meta":
            key = (a.get("property") or a.get("name") or a.get("itemprop") or "").lower()
            if key and a.get("content"):
                self.meta.setdefault(key, a["content"].strip())
        elif tag == "title" and not self.title:
            self._in = "title"
        elif tag == "script" and "ld+json" in a.get("type", "").lower():
            self._in = "json"
            self.blocks.append("")

    def handle_endtag(self, tag):
        if tag in ("title", "script"):
            self._in = ""

    def handle_data(self, data):
        if self._in == "title":
            self.title += data
        elif self._in == "json":
            self.blocks[-1] += data


def _walk(node: Any, depth: int = 0):
    if depth > 8:
        return
    if isinstance(node, list):
        for x in node:
            yield from _walk(x, depth + 1)
    elif isinstance(node, dict):
        yield node
        for x in node.values():
            if isinstance(x, (dict, list)):
                yield from _walk(x, depth + 1)


def _is(node: dict, *names: str) -> bool:
    kind = node.get("@type")
    kinds = kind if isinstance(kind, list) else [kind]
    return any(isinstance(k, str) and k.rsplit("/", 1)[-1] in names for k in kinds)


def _price(v: Any) -> float | None:
    """1299, "1299.00", "1.299,00 kr" and "1,299.00" are all the same price."""
    if isinstance(v, bool) or v is None:
        return None
    if isinstance(v, (int, float)):
        return float(v) if 0 <= v < 1e12 else None
    m = re.search(r"\d[\d.,\s\u00a0']*", str(v))
    if not m:
        return None
    s = re.sub(r"[\s\u00a0']", "", m.group(0)).rstrip(".,")
    last = max(s.rfind("."), s.rfind(","))
    # A last separator with one or two digits after it marks the decimals.
    if last >= 0 and len(s) - last - 1 in (1, 2):
        s = re.sub(r"[.,]", "", s[:last]) + "." + s[last + 1:]
    else:
        s = re.sub(r"[.,]", "", s)
    n = float(s)
    return n if n < 1e12 else None


def _first(v: Any) -> Any:
    return v[0] if isinstance(v, list) and v else v


def _image(v: Any) -> str:
    v = _first(v)
    if isinstance(v, dict):
        v = _first(v.get("url") or v.get("contentUrl"))
    return v if isinstance(v, str) else ""


def parse(url: str, page: str) -> PreviewRead:
    head = _Head()
    head.feed(page)
    title, image, price, currency = "", "", None, ""
    for block in head.blocks:
        try:
            nodes = list(_walk(json.loads(block, strict=False)))
        except (ValueError, RecursionError):
            continue
        product = next((n for n in nodes if _is(n, "Product", "ProductGroup", "Book")), None)
        if product is None:
            continue
        title = product["name"] if isinstance(product.get("name"), str) else ""
        image = _image(product.get("image"))
        for offer in _walk(product.get("offers") or product.get("hasVariant") or []):
            spec = _first(offer.get("priceSpecification"))
            spec = spec if isinstance(spec, dict) else {}
            found = _price(next((x for x in (offer.get("price"), offer.get("lowPrice"), spec.get("price")) if x is not None), None))
            if found is not None:
                price = found
                currency = offer.get("priceCurrency") or spec.get("priceCurrency") or ""
                break
        break
    meta = head.meta
    title = title or meta.get("og:title") or meta.get("twitter:title") or head.title
    image = image or meta.get("og:image:secure_url") or meta.get("og:image") or meta.get("twitter:image") or ""
    if price is None:
        for key in ("product:price:amount", "og:price:amount", "product:sale_price:amount", "price"):
            if (price := _price(meta.get(key))) is not None:
                break
        if price is not None:
            currency = meta.get("product:price:currency") or meta.get("og:price:currency") or meta.get("pricecurrency") or ""
    image = urljoin(url, image.strip()) if image.strip() else ""
    return PreviewRead(
        url=url,
        title=re.sub(r"\s+", " ", htmllib.unescape(title)).strip()[:300],
        price=price,
        currency=str(currency).strip()[:10],
        image_url=image if image.startswith(("http://", "https://")) and len(image) <= 4000 else "",
    )


async def preview(url: str) -> PreviewRead:
    final, mime, body, charset = await _get(url, "text/html,application/xhtml+xml", MAX_PAGE)
    if "html" not in mime:
        raise ShopError(tr("That isn't a web page"))
    try:
        page = body.decode(charset, "replace")
    except LookupError:
        page = body.decode("utf-8", "replace")
    found = parse(final, page)
    # Keep the address as pasted: redirects may add things that only worked for this visit.
    found.url = url
    return found


def picture_type(data: bytes) -> str | None:
    """What the picture really is, whatever the sender calls it. None = not a picture guests may be shown."""
    if data.startswith(b"\xff\xd8\xff"):
        return "image/jpeg"
    if data.startswith(b"\x89PNG\r\n\x1a\n"):
        return "image/png"
    if data[:6] in (b"GIF87a", b"GIF89a"):
        return "image/gif"
    if data[:4] == b"RIFF" and data[8:12] == b"WEBP":
        return "image/webp"
    return None


async def picture(url: str) -> bytes | None:
    """The picture at that address, or None if it can't be used."""
    try:
        _, _, body, _ = await _get(url, "image/webp,image/jpeg,image/png,image/gif", MAX_PICTURE)
    except ShopError:
        return None
    return body if picture_type(body) else None
