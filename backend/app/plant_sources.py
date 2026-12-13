"""Real sources for plant advice: looked up every time before the AI writes anything.

- iNaturalist: checks the species exists, and gives a real photo of it (with the photographer's credit).
- Wikipedia: a short, sourced description.
- ASPCA: its list of plants that are toxic and non-toxic to cats, for cat safety.
- A web search (SearXNG, see TUDU_SEARCH_URL): care pages, read and handed to the AI as sources.

The AI is told to base its advice on these and to cite them, and the sources are kept with the advice so
the person can check them.
"""

import asyncio
import html as htmllib
import json
import re
import time
from datetime import datetime, timezone
from typing import Any
from urllib.parse import quote, unquote

import httpx

from .config import settings

USER_AGENT = "Tudu/1.6 (self-hosted to-do app; +https://github.com/mikamakescode/tudu)"
ASPCA_CATS = "https://www.aspca.org/pet-care/animal-poison-control/cats-plant-list"
# Fewer entries than this means the page changed and wasn't read properly.
MIN_ASPCA = 50
INAT_API = "https://api.inaturalist.org/v1"
WIKI_API = "https://en.wikipedia.org/api/rest_v1"

# Tests swap this for an httpx.MockTransport.
transport: httpx.AsyncBaseTransport | None = None


def _client(timeout: float = 15) -> httpx.AsyncClient:
    return httpx.AsyncClient(
        timeout=timeout, headers={"User-Agent": USER_AGENT}, follow_redirects=True, transport=transport
    )


def _strip(text: str) -> str:
    text = re.sub(r"(?is)<(script|style|noscript|svg|nav|footer|header|form)\b.*?</\1>", " ", text)
    text = re.sub(r"(?s)<[^>]+>", " ", text)
    return re.sub(r"\s+", " ", htmllib.unescape(text)).strip()


def _norm(text: str) -> str:
    text = text.lower().replace("spp.", "").replace("spp", "").replace("×", "x")
    return re.sub(r"\s+", " ", re.sub(r"[^a-z0-9 ]+", " ", text)).strip()


# ---------- ASPCA: plants toxic and non-toxic to cats ----------

def parse_aspca(page: str) -> list[dict[str, Any]]:
    """The ASPCA cats plant list: [{name, other_names, scientific, url, toxic}]."""
    toxic_at = re.search(r"Plants\s+Toxic\s+to\s+Cats", page, re.I)
    safe_at = re.search(r"Plants\s+Non-Toxic\s+to\s+Cats", page, re.I)
    if not toxic_at or not safe_at or safe_at.start() < toxic_at.start():
        return []
    entries: list[dict[str, Any]] = []
    for toxic, part in ((True, page[toxic_at.end():safe_at.start()]), (False, page[safe_at.end():])):
        links = list(re.finditer(r'<a[^>]+href="([^"]*toxic-and-non-toxic-plants/[^"#?]+)"[^>]*>(.*?)</a>', part, re.S | re.I))
        for i, m in enumerate(links):
            tail_end = links[i + 1].start() if i + 1 < len(links) else min(len(part), m.end() + 600)
            tail = _strip(part[m.end():tail_end])
            sci = re.search(r"Scientific Names?:\s*(.*?)\s*(?:\||Family:|$)", tail, re.I)
            if not sci or not sci.group(1).strip():
                continue  # Navigation links, not plants.
            name = _strip(m.group(2))
            others = re.match(r"\s*\(([^)]*)\)", tail)
            url = m.group(1)
            if url.startswith("/"):
                url = "https://www.aspca.org" + url
            entries.append({
                "name": name,
                "other_names": [o.strip() for o in (others.group(1) if others else "").split(",") if o.strip()],
                "scientific": sci.group(1).strip(),
                "url": url,
                "toxic": toxic,
            })
    return entries


_aspca_cache: dict[str, Any] = {"at": 0.0, "entries": None}


async def aspca_entries() -> list[dict[str, Any]] | None:
    """The cats list, fetched at most once a month and kept in the data folder."""
    if _aspca_cache["entries"] is not None and time.time() - _aspca_cache["at"] < 3600:
        return _aspca_cache["entries"]
    path = settings.data_dir / "aspca-cats.json"
    saved = None
    if path.exists():
        try:
            saved = json.loads(path.read_text())
        except ValueError:
            saved = None
    fresh = saved and time.time() - saved.get("fetched", 0) < 30 * 86400 and saved.get("entries")
    if not fresh:
        try:
            async with _client(30) as c:
                r = await c.get(ASPCA_CATS)
            entries = parse_aspca(r.text) if r.status_code == 200 else []
            if len(entries) >= MIN_ASPCA:
                saved = {"fetched": time.time(), "entries": entries}
                settings.data_dir.mkdir(parents=True, exist_ok=True)
                path.write_text(json.dumps(saved))
        except httpx.HTTPError:
            pass
    entries = (saved or {}).get("entries") or None
    _aspca_cache.update(at=time.time(), entries=entries)
    return entries


def _sci_names(entry: dict[str, Any]) -> list[str]:
    return [_norm(s) for s in re.split(r",|;|\bsyn\.?\b|\bor\b", entry["scientific"], flags=re.I) if _norm(s)]


def aspca_match(entries: list[dict[str, Any]], species: str, *names: str) -> dict[str, Any] | None:
    """The ASPCA entry for a plant: by exact species, then genus ("Genus spp."), then common name.
    When the list has the plant as both toxic and non-toxic under different entries, toxic wins."""
    sp = _norm(species)
    binomial = " ".join(sp.split()[:2]) if len(sp.split()) >= 2 else ""
    genus = sp.split()[0] if sp else ""

    def pick(found: list[dict[str, Any]]) -> dict[str, Any] | None:
        return next((e for e in found if e["toxic"]), found[0]) if found else None

    if binomial:
        hit = pick([e for e in entries if any(" ".join(s.split()[:2]) == binomial for s in _sci_names(e))])
        if hit:
            return hit
    if genus:
        hit = pick([e for e in entries if any(s == genus for s in _sci_names(e))])
        if hit:
            return hit
    wanted = {_norm(n) for n in names if n and _norm(n)}
    if wanted:
        hit = pick([e for e in entries if _norm(e["name"]) in wanted or any(_norm(o) in wanted for o in e["other_names"])])
        if hit:
            return hit
    return None


# ---------- iNaturalist: does it exist, and what does it look like ----------

async def inat_taxon(query: str) -> dict[str, Any] | None:
    query = query.strip()
    if not query:
        return None
    async with _client() as c:
        r = await c.get(f"{INAT_API}/taxa", params={"q": query, "is_active": "true", "per_page": 8})
    if r.status_code != 200:
        return None
    results = [t for t in r.json().get("results", []) if t.get("iconic_taxon_name") == "Plantae"]
    if not results:
        return None
    q = _norm(query)
    exact = [t for t in results if _norm(t.get("name", "")) == q or _norm(t.get("preferred_common_name") or "") == q
             or _norm(t.get("matched_term") or "") == q]
    t = (exact or results)[0]
    photo = t.get("default_photo") or {}
    out: dict[str, Any] = {
        "id": t["id"],
        "name": t.get("name", ""),
        "rank": t.get("rank", ""),
        "common_name": t.get("preferred_common_name") or "",
        "url": f"https://www.inaturalist.org/taxa/{t['id']}",
        "wikipedia_url": t.get("wikipedia_url") or "",
        "photo": None,
    }
    if not photo.get("license_code"):
        # Prefer a photo its owner shared under an open licence.
        try:
            async with _client() as c:
                r = await c.get(f"{INAT_API}/taxa/{t['id']}")
            if r.status_code == 200:
                for tp in (r.json().get("results") or [{}])[0].get("taxon_photos") or []:
                    ph = tp.get("photo") or {}
                    if ph.get("license_code") and ph.get("medium_url"):
                        photo = ph
                        break
        except (httpx.HTTPError, ValueError, KeyError, IndexError):
            pass
    if photo.get("medium_url"):
        out["photo"] = {
            "url": photo["medium_url"],
            "credit": photo.get("attribution") or "iNaturalist",
            "license": (photo.get("license_code") or "").upper(),
            "page": f"https://www.inaturalist.org/photos/{photo['id']}" if photo.get("id") else out["url"],
        }
    return out


async def photo_bytes(url: str) -> tuple[bytes, str] | None:
    try:
        async with _client(30) as c:
            r = await c.get(url)
    except httpx.HTTPError:
        return None
    mime = r.headers.get("content-type", "").split(";")[0]
    if r.status_code != 200 or not mime.startswith("image/") or len(r.content) > 8_000_000:
        return None
    return r.content, mime


# ---------- Wikipedia ----------

async def wikipedia(title: str) -> dict[str, Any] | None:
    if not title:
        return None
    async with _client() as c:
        r = await c.get(f"{WIKI_API}/page/summary/{quote(title.replace(' ', '_'), safe='')}")
    if r.status_code != 200:
        return None
    d = r.json()
    if d.get("type") == "disambiguation" or not d.get("extract"):
        return None
    return {
        "title": f"Wikipedia: {d.get('title', title)}",
        "url": (d.get("content_urls") or {}).get("desktop", {}).get("page") or f"https://en.wikipedia.org/wiki/{quote(title)}",
        "text": d["extract"][:1500],
    }


# ---------- Web search (SearXNG) ----------

def search_configured() -> bool:
    return bool(settings.search_url)


async def web_search(query: str, count: int = 4) -> list[dict[str, Any]]:
    if not search_configured():
        return []
    base = settings.search_url.rstrip("/")
    if not base.endswith("/search"):
        base += "/search"
    async with _client() as c:
        r = await c.get(base, params={"q": query, "format": "json", "language": "en"})
    if r.status_code != 200:
        return []
    out = []
    for x in r.json().get("results", []):
        url = x.get("url") or ""
        if not url.startswith("http") or any(o["url"] == url for o in out):
            continue
        out.append({"title": _strip(x.get("title") or url)[:200], "url": url, "text": _strip(x.get("content") or "")[:500]})
        if len(out) >= count:
            break
    return out


async def page_text(url: str, limit: int = 2500) -> str:
    try:
        async with _client(12) as c:
            r = await c.get(url)
    except httpx.HTTPError:
        return ""
    if r.status_code != 200 or "html" not in r.headers.get("content-type", ""):
        return ""
    body = re.search(r"(?is)<(main|article)\b.*?</\1>", r.text)
    return _strip(body.group(0) if body else r.text)[:limit]


async def _safe(coro: Any, default: Any = None) -> Any:
    try:
        return await coro
    except (httpx.HTTPError, ValueError, KeyError, TypeError):
        return default


# ---------- Putting it together ----------

def cats_verdict(entry: dict[str, Any] | None) -> dict[str, Any]:
    if entry is None:
        return {"verdict": "unknown", "title": "", "url": ""}
    return {
        "verdict": "toxic" if entry["toxic"] else "safe",
        "title": f"ASPCA: {entry['name']} ({entry['scientific']})",
        "url": entry["url"],
    }


async def research(name: str, species: str = "") -> dict[str, Any]:
    """Look the plant up in real sources. Never raises: what can't be reached is left out."""
    taxon = await _safe(inat_taxon(species or name))
    if taxon is None and species and name:
        taxon = await _safe(inat_taxon(name))
    sci = (taxon or {}).get("name") or species or name
    common = (taxon or {}).get("common_name") or ""
    wiki_title = unquote((taxon or {}).get("wikipedia_url", "").rsplit("/", 1)[-1]) or sci

    wiki, entries, care_hits, cat_hits = await asyncio.gather(
        _safe(wikipedia(wiki_title)),
        _safe(aspca_entries()),
        _safe(web_search(f"{sci} {common} houseplant care watering light".strip()), []),
        _safe(web_search(f"{sci} toxic to cats"), []),
    )
    aspca = aspca_match(entries, sci, name, common) if entries else None
    if aspca is None and entries and species and species != sci:
        aspca = aspca_match(entries, species, name)

    hits = [h for h in care_hits + cat_hits if "aspca.org" not in h["url"]]
    texts = await asyncio.gather(*[_safe(page_text(h["url"]), "") for h in hits[:3]])
    for h, t in zip(hits, texts):
        if t:
            h["text"] = t

    sources: list[dict[str, Any]] = []
    if taxon:
        sources.append({"title": f"iNaturalist: {taxon['name']}" + (f" ({common})" if common else ""), "url": taxon["url"],
                        "text": f"Scientific name {taxon['name']}, rank {taxon['rank']}. Common name: {common or 'none listed'}."})
    if wiki:
        sources.append(wiki)
    if aspca:
        sources.append({"title": f"ASPCA: {aspca['name']}", "url": aspca["url"],
                        "text": f"The ASPCA lists {aspca['name']} ({aspca['scientific']}) as "
                                f"{'TOXIC' if aspca['toxic'] else 'NON-TOXIC'} to cats."})
    sources += [h for h in hits if h.get("text")]
    return {
        "checked": datetime.now(timezone.utc).isoformat(timespec="seconds"),
        "found": bool(taxon),
        "species": sci if taxon else species,
        "common_name": common,
        "taxon_url": (taxon or {}).get("url", ""),
        "photo": (taxon or {}).get("photo"),
        "cats": cats_verdict(aspca) if entries else {"verdict": "unchecked", "title": "", "url": ""},
        "searched": search_configured(),
        "sources": sources[:8],
    }


def sources_text(found: dict[str, Any]) -> str:
    """The sources, numbered, for the AI."""
    lines = ["Sources (base your answer on these and cite them as [1], [2] ...):"]
    for i, s in enumerate(found["sources"], 1):
        lines.append(f"[{i}] {s['title']} ({s['url']})\n{s.get('text', '')}")
    if len(lines) == 1:
        lines.append("(No sources could be reached. Give only well-established, general houseplant advice.)")
    cats = found["cats"]
    if cats["verdict"] in ("toxic", "safe"):
        lines.append(f"Cat safety (from the ASPCA, authoritative): {'TOXIC' if cats['verdict'] == 'toxic' else 'non-toxic'} to cats.")
    return "\n\n".join(lines)


def public_sources(found: dict[str, Any]) -> list[dict[str, str]]:
    return [{"title": s["title"], "url": s["url"]} for s in found["sources"]]
