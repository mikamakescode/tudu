"""Plant care: care plans, seasons, and the person's own AI server.

Each plant has two care plans, "best" and "good" (good enough). A plan is some
advice (light, water, soil...) and a list of care tasks, each repeating every so
many days, with a longer gap in winter. The chosen plan becomes repeating tasks
in a "Plants" project, so they show up in Today, Week and the calendar.

Care advice comes from an AI server that speaks the OpenAI chat API (Ollama,
LM Studio, LocalAI, Open WebUI, vLLM, llama.cpp ...), set in .env. Without one,
Tudu uses a simple plan worked out from the plant's light and pot size.
"""

import asyncio
import base64
import json
import logging
import re
from datetime import date, timedelta
from typing import Any

import httpx

from . import pet_safety
from . import plant_sources as sources
from .config import settings
from .i18n import N_, for_ai, tr

log = logging.getLogger("tudu")

CARE_KINDS = ("water", "feed", "mist", "rotate", "clean", "prune", "repot", "check")
ADVICE_KEYS = ("light", "water", "humidity", "temperature", "soil", "feeding", "repotting", "pruning")

# The verb for each kind of care, used in task titles.
VERBS = {
    "water": N_("Water {name}"),
    "feed": N_("Feed {name}"),
    "mist": N_("Mist {name}"),
    "rotate": N_("Turn {name}"),
    "clean": N_("Dust leaves of {name}"),
    "prune": N_("Prune {name}"),
    "repot": N_("Repot {name}"),
    "check": N_("Check {name}"),
}


class AIError(Exception):
    """The AI server couldn't be reached or gave an answer Tudu can't use."""


# ---------- Seasons ----------

def is_winter(d: date) -> bool:
    return d.month in settings.plant_winter_months


def interval(task: dict[str, Any], d: date) -> int:
    """Days between care on date d: the winter gap in winter months."""
    if is_winter(d) and task.get("winter_every_days"):
        return int(task["winter_every_days"])
    return int(task["every_days"])


def into_season(d: date, months: list[int]) -> date:
    """d, or the first day of the next month the task is done in."""
    if not months or d.month in months:
        return d
    for _ in range(12):
        d = (d.replace(day=1) + timedelta(days=32)).replace(day=1)
        if d.month in months:
            return d
    return d


def first_due(task: dict[str, Any], today: date) -> date:
    return into_season(today + timedelta(days=int(task.get("start_in_days") or 0)), task.get("months") or [])


def next_due(task: dict[str, Any], today: date) -> date:
    """When care is next due, counted from the day it was done."""
    return into_season(today + timedelta(days=interval(task, today)), task.get("months") or [])


# ---------- Cleaning up a care plan ----------

def _int(v: Any, lo: int, hi: int, default: int | None) -> int | None:
    try:
        n = int(round(float(v)))
    except (TypeError, ValueError):
        return default
    return max(lo, min(hi, n))


def _text(v: Any, limit: int = 600) -> str:
    if v is None:
        return ""
    if isinstance(v, list):
        v = " ".join(str(x) for x in v)
    return str(v).strip()[:limit]


def clean_task(raw: Any) -> dict[str, Any] | None:
    if not isinstance(raw, dict):
        return None
    kind = str(raw.get("kind", "")).strip().lower()
    if kind not in CARE_KINDS:
        return None
    every = _int(raw.get("every_days"), 1, 730, None)
    if every is None:
        return None
    winter = _int(raw.get("winter_every_days"), 1, 730, None)
    months = raw.get("months") or []
    if not isinstance(months, list):
        months = []
    months = sorted({m for m in (_int(x, 1, 12, None) for x in months) if m})
    if len(months) == 12:
        months = []
    return {
        "kind": kind,
        "every_days": every,
        "winter_every_days": winter if winter and winter != every else None,
        "months": months,
        "start_in_days": _int(raw.get("start_in_days"), 0, 730, 0),
        "how": _text(raw.get("how"), 400),
    }


def clean_plan(raw: Any) -> dict[str, Any]:
    raw = raw if isinstance(raw, dict) else {}
    advice_in = raw.get("advice") if isinstance(raw.get("advice"), dict) else {}
    advice = {k: _text(advice_in.get(k)) for k in ADVICE_KEYS if _text(advice_in.get(k))}
    tasks: list[dict[str, Any]] = []
    seen = set()
    for t in raw.get("tasks") or []:
        c = clean_task(t)
        if c and c["kind"] not in seen:
            seen.add(c["kind"])
            tasks.append(c)
    tasks.sort(key=lambda t: CARE_KINDS.index(t["kind"]))
    return {"summary": _text(raw.get("summary"), 400), "advice": advice, "tasks": tasks}


def clean_care(raw: Any, source: str, model: str = "") -> dict[str, Any]:
    raw = raw if isinstance(raw, dict) else {}
    plans = raw.get("plans") if isinstance(raw.get("plans"), dict) else {}
    best, good = clean_plan(plans.get("best")), clean_plan(plans.get("good"))
    if not best["tasks"] or not any(t["kind"] == "water" for t in best["tasks"]):
        raise AIError(tr("The care plan had no watering schedule"))
    if not good["tasks"]:
        good = best
    problems = raw.get("problems") or []
    fit_in = raw.get("fit") if isinstance(raw.get("fit"), dict) else {}
    verdict = _text(fit_in.get("verdict"), 10).lower()
    fit = {
        "verdict": verdict if verdict in ("good", "ok", "poor") else "",
        "notes": [_text(n, 300) for n in (fit_in.get("notes") or []) if _text(n)][:6]
        if isinstance(fit_in.get("notes"), list) else [],
        "better_spot": _text(fit_in.get("better_spot"), 300),
        "setup": _text(fit_in.get("setup"), 500),
    }
    return {
        "species": _text(raw.get("species"), 200),
        "common_name": _text(raw.get("common_name"), 200),
        "about": _text(raw.get("about"), 600),
        "toxicity": _text(raw.get("toxicity"), 300),
        "pet_safe": raw.get("pet_safe") if isinstance(raw.get("pet_safe"), bool) else None,
        "problems": [_text(p, 300) for p in problems if _text(p)][:8] if isinstance(problems, list) else [],
        "plans": {"best": best, "good": good},
        "fit": fit if (fit["verdict"] or fit["notes"] or fit["setup"]) else None,
        "source": source,
        "model": model,
    }


# ---------- A simple plan, when there is no AI ----------

def basic_care(light: str, pot_cm: int | None) -> dict[str, Any]:
    """A sensible plan for an ordinary houseplant, from its light and pot size."""
    water = {"low": 10, "medium": 8, "bright": 6, "direct": 5}.get(light, 7)
    if pot_cm and pot_cm >= 25:
        water += 3
    elif pot_cm and pot_cm <= 10:
        water -= 2
    growing = [3, 4, 5, 6, 7, 8, 9]
    best = {
        "summary": tr("A general houseplant routine. Add an AI server in Tudu's settings for advice for this exact plant."),
        "advice": {
            "water": tr("Water when the top 2-3 cm of soil is dry. Water until it runs out of the bottom, then empty the saucer."),
            "light": tr("Most houseplants like bright light without hot midday sun."),
            "feeding": tr("Feed with half-strength liquid plant food in spring and summer. No food in winter."),
            "repotting": tr("Repot in spring, into a pot 2-4 cm wider, when roots fill the pot."),
        },
        "tasks": [
            {"kind": "water", "every_days": water, "winter_every_days": water * 2, "how": tr("Water when the top few cm are dry, until it drains.")},
            {"kind": "feed", "every_days": 14, "months": growing, "start_in_days": 14, "how": tr("Half-strength liquid plant food in the water.")},
            {"kind": "rotate", "every_days": 14, "start_in_days": 7, "how": tr("Turn the pot a quarter so it grows evenly.")},
            {"kind": "clean", "every_days": 60, "start_in_days": 30, "how": tr("Wipe dust off the leaves with a damp cloth.")},
            {"kind": "repot", "every_days": 365, "months": [3, 4, 5], "start_in_days": 300, "how": tr("Check the roots; move up one pot size if they circle the pot.")},
        ],
    }
    good = {
        "summary": tr("The minimum to keep it healthy."),
        "advice": {
            "water": tr("Water when the soil is dry a finger deep."),
            "feeding": tr("Feed once a month in spring and summer."),
        },
        "tasks": [
            {"kind": "water", "every_days": water + 2, "winter_every_days": (water + 2) * 2, "how": tr("Water when the soil is dry a finger deep.")},
            {"kind": "feed", "every_days": 30, "months": growing, "start_in_days": 30, "how": tr("Liquid plant food in the water.")},
            {"kind": "repot", "every_days": 730, "months": [3, 4, 5], "start_in_days": 600, "how": tr("Move up one pot size if the roots fill the pot.")},
        ],
    }
    return clean_care({"plans": {"best": best, "good": good}}, "basic")


# ---------- The AI server ----------

def ai_configured() -> bool:
    return bool(settings.ai_url)


_found_model = ""


async def model_name() -> str:
    """TUDU_AI_MODEL, or else the first model the server lists (most serve one)."""
    global _found_model
    if settings.ai_model:
        return settings.ai_model
    if _found_model:
        return _found_model
    url = settings.ai_url.rstrip("/").removesuffix("/chat/completions") + "/models"
    headers = {"Authorization": f"Bearer {settings.ai_key}"} if settings.ai_key else {}
    try:
        async with httpx.AsyncClient(timeout=20) as client:
            r = await client.get(url, headers=headers)
        r.raise_for_status()
        _found_model = r.json()["data"][0]["id"]
    except (httpx.HTTPError, ValueError, KeyError, IndexError, TypeError):
        raise AIError(tr("Couldn't find a model at {url}. Set TUDU_AI_MODEL in the .env file.", url=url)) from None
    return _found_model


CARE_PROMPT = """You are an expert horticulturist. Write care plans for one houseplant as JSON only, no other text.

Return this shape:
{
  "species": "botanical name (best guess)",
  "common_name": "common name",
  "about": "one or two sentences about the plant",
  "toxicity": "is it toxic to cats, dogs or children (short)",
  "pet_safe": true,
  "problems": ["common problem: what it means and what to do", ...],
  "fit": {
    "verdict": "good|ok|poor: how well this spot suits it",
    "notes": ["short points: the room's light and window direction, humidity, the other plants in the room
               (shared pests, different needs), and pets (is it safe within their reach)", ...],
    "better_spot": "if the spot is poor, a better room or spot in this home (else empty)",
    "setup": "how to set it up here: pot and saucer, hanging basket or shelf, a moss pole, and how to keep pets
              off it (e.g. a heavy pot with pebbles or pine cones on the soil against digging and scratching)"
  },
  "plans": {
    "best": {
      "summary": "one sentence: the ideal routine",
      "advice": {"light": "...", "water": "...", "humidity": "...", "temperature": "...", "soil": "...",
                 "feeding": "...", "repotting": "...", "pruning": "..."},
      "tasks": [
        {"kind": "water", "every_days": 7, "winter_every_days": 14, "months": [], "start_in_days": 0,
         "how": "short instruction shown on the task"}
      ]
    },
    "good": { same shape: a simpler, low-effort routine that still keeps the plant healthy }
  }
}

Rules:
- "best" is the optimal care. "good" is the second-best: fewer and less frequent tasks.
- task kind is one of: water, feed, mist, rotate, clean, prune, repot, check. Each kind at most once per plan.
- Every plan has a "water" task.
- every_days is the gap in days during the growing season. winter_every_days is the gap in the dark winter months
  (leave it out if it is the same). months lists the months (1-12) the task is done in, e.g. feeding [3,4,5,6,7,8,9];
  an empty list means all year. start_in_days is how many days from now the first one is due.
- Only add mist, prune or check if this plant really benefits. Repotting is every 365-730 days, in spring.
- Base the gaps on the pot size, the light and the room given. Keep advice practical and short (one or two sentences each).
- Base every fact on the numbered sources you are given and cite them in the text like [1] or [2][3]. Where the
  sources don't cover something, give standard houseplant practice without a citation. Never make up facts,
  numbers or sources. If the sources disagree, follow the more cautious one.
- Cat safety: if the sources give the ASPCA verdict, use exactly that for "pet_safe" and "toxicity".
- "pet_safe" is false if the plant is poisonous to cats or dogs (ASPCA list), even mildly. If the home has pets and
  the plant is poisonous to them, the fit verdict is "poor": say plainly in "fit" that it should not be kept in this
  home, and name a pet-safe plant that would look similar in that spot.
"""


def home_text(home: dict[str, Any] | None, plants: list[Any] = ()) -> list[str]:
    """The home, its rooms and the plants already there, for the AI."""
    lines: list[str] = []
    if not home:
        return lines
    if home.get("pets"):
        lines.append(f"Pets in the home: {home['pets']}")
    if home.get("notes"):
        lines.append(f"About the home: {home['notes']}")
    for r in home.get("rooms") or []:
        bits = [r["name"]]
        if r.get("windows"):
            bits.append("windows facing " + "/".join(r["windows"]))
        else:
            bits.append("no windows")
        if r.get("light"):
            bits.append(f"{r['light']} light")
        if r.get("notes"):
            bits.append(r["notes"])
        here = [p.name + (f" ({p.species})" if p.species else "") for p in plants if p.room == r["name"]]
        if here:
            bits.append("plants already there: " + ", ".join(here))
        lines.append("Room: " + "; ".join(bits))
    return lines


def _plant_text(plant: Any, home: dict[str, Any] | None = None, others: list[Any] = ()) -> str:
    lines = [f"Name the person gave it: {plant.name}"]
    if plant.species:
        lines.append(f"Species: {plant.species}")
    if plant.room:
        lines.append(f"Where it lives: {plant.room}")
    if plant.light:
        lines.append(f"Light there: {plant.light}")
    if plant.pot_cm:
        lines.append(f"Pot width: {plant.pot_cm} cm")
    if plant.notes:
        lines.append(f"Notes: {plant.notes}")
    mates = [o for o in others if o.room and o.room == plant.room and o.id != plant.id]
    if mates:
        lines.append("Other plants in the same room: " + ", ".join(o.name + (f" ({o.species})" if o.species else "") for o in mates))
    home_lines = home_text(home, [o for o in others if o.id != plant.id])
    if home_lines:
        lines.append("The home:")
        lines += ["  " + x for x in home_lines]
    lines.append(f"Region/climate: {settings.plant_region or 'northern hemisphere, temperate'}")
    lines.append(f"Winter (darker, slower growth) months there: {', '.join(map(str, settings.plant_winter_months))}")
    lines.append(f"Today's date: {date.today().isoformat()}")
    return "\n".join(lines)


def _parse_json(text: str) -> Any:
    text = text.strip()
    # Some models wrap the answer in ``` fences or add thoughts first.
    text = re.sub(r"<think>.*?</think>", "", text, flags=re.S).strip()
    m = re.search(r"```(?:json)?\s*(.*?)```", text, flags=re.S)
    if m:
        text = m.group(1)
    start, end = text.find("{"), text.rfind("}")
    if start < 0 or end <= start:
        raise AIError(tr("The AI didn't answer with JSON"))
    try:
        return json.loads(text[start : end + 1])
    except json.JSONDecodeError as e:
        raise AIError(tr("The AI's answer wasn't valid JSON ({msg})", msg=e.msg)) from None


async def chat(messages: list[dict[str, Any]], model: str | None = None, translate: bool = True) -> str:
    """Send a chat to the AI server and return its answer, in the person's language unless told not to."""
    if translate and for_ai() and messages[0]["role"] == "system":
        messages = [{**messages[0], "content": messages[0]["content"] + for_ai()}, *messages[1:]]
    if not ai_configured():
        raise AIError(tr("No AI server is set up. Add TUDU_AI_URL to the .env file."))
    url = settings.ai_url.rstrip("/")
    if not url.endswith("/chat/completions"):
        url += "/chat/completions"
    headers = {"Authorization": f"Bearer {settings.ai_key}"} if settings.ai_key else {}
    body: dict[str, Any] = {
        "model": model or await model_name(),
        "messages": messages,
        "temperature": 0.2,
        "stream": False,
        "response_format": {"type": "json_object"},
    }
    async with httpx.AsyncClient(timeout=settings.ai_timeout) as client:
        try:
            r = await client.post(url, json=body, headers=headers)
            if r.status_code in (400, 422) and "response_format" in r.text:
                # Some servers don't know JSON mode; ask again without it.
                body.pop("response_format")
                r = await client.post(url, json=body, headers=headers)
        except httpx.TimeoutException:
            raise AIError(tr("The AI server took too long to answer")) from None
        except httpx.HTTPError as e:
            raise AIError(tr("Couldn't reach the AI server at {ai_url} ({error})", ai_url=settings.ai_url, error=type(e).__name__)) from None
    if r.status_code >= 400:
        raise AIError(tr("The AI server said {status_code}: {text}", status_code=r.status_code, text=r.text[:200]))
    try:
        return r.json()["choices"][0]["message"]["content"] or ""
    except (ValueError, KeyError, IndexError, TypeError):
        raise AIError(tr("The AI server's answer wasn't in the expected format")) from None


async def ai_care(plant: Any, home: dict[str, Any] | None = None, others: list[Any] = (),
                  found: dict[str, Any] | None = None) -> dict[str, Any]:
    text = _plant_text(plant, home, others)
    if found is not None:
        text += "\n\n" + sources.sources_text(found)
    answer = await chat([
        {"role": "system", "content": CARE_PROMPT},
        {"role": "user", "content": text},
    ])
    return clean_care(_parse_json(answer), "ai", await model_name())


def add_research(data: dict[str, Any], found: dict[str, Any]) -> dict[str, Any]:
    """Keep the sources with the advice, and let the ASPCA decide cat safety."""
    data["sources"] = sources.public_sources(found)
    data["cats"] = found["cats"]
    data["checked"] = found["checked"]
    data["searched"] = found["searched"]
    if found.get("found") and found.get("species"):
        data["species"] = found["species"]
        data["common_name"] = data.get("common_name") or found.get("common_name", "")
    if found["cats"]["verdict"] == "toxic":
        data["pet_safe"] = False
    elif found["cats"]["verdict"] == "safe":
        data["pet_safe"] = True
    return data


IDENTIFY_PROMPT = """Identify the plant in the photo. Answer with JSON only:
{"species": "botanical name", "common_name": "common name", "confidence": "high|medium|low",
 "alternatives": ["other possible species", ...], "light": "low|medium|bright|direct (what it likes)"}"""


async def identify(photo: bytes, mime: str) -> dict[str, Any]:
    data_url = f"data:{mime};base64,{base64.b64encode(photo).decode()}"
    answer = await chat(
        [
            {"role": "system", "content": IDENTIFY_PROMPT},
            {"role": "user", "content": [
                {"type": "text", "text": "Which plant is this?"},
                {"type": "image_url", "image_url": {"url": data_url}},
            ]},
        ],
        model=settings.ai_vision_model or None,
    )
    raw = _parse_json(answer)
    if not isinstance(raw, dict) or not _text(raw.get("species")):
        raise AIError(tr("The AI couldn't tell which plant this is"))
    light = _text(raw.get("light")).lower()
    alts = raw.get("alternatives") if isinstance(raw.get("alternatives"), list) else []
    taxon = await sources._safe(sources.inat_taxon(_text(raw.get("species"), 200)))
    if taxon:
        raw["species"] = taxon["name"]
        raw["common_name"] = raw.get("common_name") or taxon["common_name"]
    return {
        "species": _text(raw.get("species"), 200),
        "common_name": _text(raw.get("common_name"), 200),
        "confidence": _text(raw.get("confidence"), 20).lower() or "medium",
        "alternatives": [_text(a, 200) for a in alts if _text(a)][:4],
        "light": light if light in ("low", "medium", "bright", "direct") else "",
        "pet_warning": await pet_safety.warning_for(_text(raw.get("common_name"), 200), _text(raw.get("species"), 200)),
        "verified": bool(taxon),
        "photo": (taxon or {}).get("photo"),
    }


# ---------- Suggestions ----------

SUGGEST_PROMPT = """You are an expert at houseplants and at setting them up in homes. Suggest houseplants that suit
this home, as JSON only, no other text:
{"suggestions": [
  {"name": "common name", "species": "botanical name", "room": "one of the home's room names",
   "spot": "where exactly, e.g. on the floor 1 m from the south window, or hanging in the east window",
   "light": "low|medium|bright|direct",
   "why": "one sentence: why it suits that spot",
   "pet_safe": true,
   "difficulty": "easy|medium|hard",
   "setup": "how to set it up: pot size, hanging basket on a hook, shelf, moss pole, and how to keep pets off it",
   "companions": "plants already in the home (or other suggestions) it goes well with, and why (short)"}
]}

Rules:
- 6 to 10 suggestions, spread over the rooms that have light, unless one room is asked for.
- Match the light: window direction matters (in the northern hemisphere south is brightest, north is dimmest,
  east gets gentle morning sun, west gets hot afternoon sun). Rooms with no windows only get very low-light plants.
- If the home has pets, ONLY suggest plants that are safe for them (non-toxic to cats and dogs on the ASPCA list).
  Never suggest a plant that is poisonous to them, not even hanging or on a high shelf: the person can't have
  those in the home at all. No lilies, pothos, monstera, philodendron, snake plant, ZZ, ficus, aloe, jade, ivy.
- For cats: for plants on the floor, say how to protect them from claws and digging
  (heavy wide pot, pebbles or pine cones on the soil, a cat-grass pot nearby as a decoy).
- Don't suggest plants the home already has, but do suggest good companions for them.
- Mix easy plants with a few more special ones, and both floor, shelf and hanging plants.
"""


def clean_suggestion(raw: Any, rooms: list[str]) -> dict[str, Any] | None:
    if not isinstance(raw, dict) or not _text(raw.get("name")):
        return None
    light = _text(raw.get("light"), 10).lower()
    room = _text(raw.get("room"), 100)
    match = next((r for r in rooms if r.lower() == room.lower()), room)
    diff = _text(raw.get("difficulty"), 10).lower()
    return {
        "name": _text(raw.get("name"), 100),
        "species": _text(raw.get("species"), 200),
        "room": match,
        "spot": _text(raw.get("spot"), 300),
        "light": light if light in ("low", "medium", "bright", "direct") else "",
        "why": _text(raw.get("why"), 400),
        "pet_safe": raw.get("pet_safe") is not False and pet_safety.check(
            _text(raw.get("name"), 100), _text(raw.get("species"), 200)) is None,
        "difficulty": diff if diff in ("easy", "medium", "hard") else "",
        "setup": _text(raw.get("setup"), 600),
        "companions": _text(raw.get("companions"), 400),
    }


async def suggest(home: dict[str, Any], plants: list[Any], room: str = "", wish: str = "") -> list[dict[str, Any]]:
    lines = home_text(home, plants) or ["(The person hasn't described their rooms yet.)"]
    if plants:
        lines.append("Plants the home already has: " + ", ".join(
            f"{p.name} ({p.species or 'unknown'}) in {p.room or 'unknown room'}" for p in plants))
    else:
        lines.append("The home has no plants yet.")
    if room:
        lines.append(f"Only suggest plants for this room: {room}")
    if wish:
        lines.append(f"The person would like: {wish}")
    lines.append(f"Region/climate: {settings.plant_region or 'northern hemisphere, temperate'}")
    query = "houseplants " + ("safe for cats " if has_cat(home) else "") + (wish or "") + (f" for a {room}" if room else "")
    hits = await sources._safe(sources.web_search(query.strip(), 6), [])
    if hits:
        lines.append("Web search results (ideas only; every plant is checked afterwards):\n" +
                     "\n".join(f"- {h['title']}: {h['text'][:300]}" for h in hits))
    answer = await chat([
        {"role": "system", "content": SUGGEST_PROMPT},
        {"role": "user", "content": "\n".join(lines)},
    ])
    raw = _parse_json(answer)
    items = raw.get("suggestions") if isinstance(raw, dict) else raw
    if not isinstance(items, list):
        raise AIError(tr("The AI's answer had no suggestions"))
    rooms = [r["name"] for r in home.get("rooms") or []]
    out = [c for c in (clean_suggestion(x, rooms) for x in items) if c]
    if not out:
        raise AIError(tr("The AI's answer had no suggestions"))
    entries = await sources._safe(sources.aspca_entries())
    cat = has_cat(home)
    if cat and not entries:
        raise AIError(tr("Couldn't reach the ASPCA plant list to check the ideas are safe for your cat. Try again later."))
    checked = await asyncio.gather(*[verify_suggestion(x, entries) for x in out])
    out = [x for x in checked if x]
    if not out:
        raise AIError(tr("None of the AI's ideas could be found on iNaturalist, so none could be checked. Try again."))
    if cat:
        # Only plants the ASPCA lists as non-toxic to cats; never anything unverified.
        out = [x for x in out if x["cats"]["verdict"] == "safe"]
        if not out:
            raise AIError(tr("None of the ideas are on the ASPCA's list of plants that are safe for cats. Try again."))
    elif pet_safety.has_pets(home):
        out = [x for x in out if x["pet_safe"]]
        if not out:
            raise AIError(tr("The AI only suggested plants that are poisonous to pets. Try again."))
    return sorted(out, key=lambda x: not x["pet_safe"])[:12]


def has_cat(home: dict[str, Any] | None) -> bool:
    return bool(re.search(r"\b(cats?|kitten|kitty|kat|katte)\b", ((home or {}).get("pets") or ""), re.I))


async def verify_suggestion(sg: dict[str, Any], entries: list[dict[str, Any]] | None) -> dict[str, Any] | None:
    """Check an idea against real sources: it must exist on iNaturalist (which also gives its photo),
    and its cat safety comes from the ASPCA. Returns None for a plant that can't be found."""
    taxon = await sources._safe(sources.inat_taxon(sg["species"] or sg["name"]))
    if taxon is None and sg["species"]:
        taxon = await sources._safe(sources.inat_taxon(sg["name"]))
    if taxon is None:
        return None
    sg["species"] = taxon["name"]
    sg["photo"] = taxon["photo"]
    aspca = sources.aspca_match(entries, taxon["name"], sg["name"], taxon["common_name"]) if entries else None
    sg["cats"] = sources.cats_verdict(aspca) if entries else {"verdict": "unchecked", "title": "", "url": ""}
    found = [{"title": f"iNaturalist: {taxon['name']}", "url": taxon["url"]}]
    if aspca:
        found.append({"title": sg["cats"]["title"], "url": aspca["url"]})
    if taxon.get("wikipedia_url"):
        found.append({"title": "Wikipedia", "url": taxon["wikipedia_url"]})
    sg["sources"] = found
    if sg["cats"]["verdict"] == "toxic" or pet_safety.check(sg["name"], sg["species"]) and sg["cats"]["verdict"] != "safe":
        sg["pet_safe"] = False
    elif sg["cats"]["verdict"] == "safe":
        sg["pet_safe"] = True
    return sg
