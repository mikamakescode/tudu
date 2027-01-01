"""The home organizer's questions to the person's own AI server.

Three of them: which things go in the same box and where that box goes, what could leave the house,
and storage ideas for one place. Nothing is saved here: the person accepts what they like. The answer is checked field by
field, as a small model may make up numbers or put one thing in two boxes.
"""

import base64
from typing import Any, get_args

from . import plants as ai
from .config import settings
from .i18n import tr
from .organizer_models import Box, BoxPlan, IdeaFields, Ideas, IdeasAsk, Leaving, StoragePlace, StoredThing, Verdict, Verdicts

TRAIT_TEXT = {
    "damp": "damp",
    "cold": "cold, can freeze",
    "hot": "hot in summer",
    "far": "hard to reach",
    "safe": "out of reach of children and pets",
}
BUDGETS = {
    "free": "only what is in the home already, buy nothing",
    "little": "a few cheap things, such as boxes, hooks or dividers",
    "any": "bigger changes are fine too, such as shelves or furniture",
}

SORT_PROMPT = """You help a person organize their home: which things belong together in the same box, and where that box goes.
You get the home's places with their numbers, and the things to sort with theirs. Answer with JSON only:
{"summary": "one or two plain sentences on the thinking behind it",
 "boxes": [{"name": "short label for the box, such as Christmas lights", "icon": "one emoji",
   "things": [numbers of the things that go together], "place": number of the place it goes in,
   "new_box": true, "why": "one sentence: why these belong together, and why there",
   "tip": "one short sentence on packing or labelling it, or empty"}]}
Rules:
- Use each thing once, and only the numbers given. Never make up a thing or a place.
- Group by when and how things are used, not by what they are made of: things needed at the same moment go together.
- A box must be light enough to lift and its name must say what is in it. Split a group that is too big for one box.
- "new_box" is false when the things go straight into the place as it is: on a shelf, in a drawer, in a box that is there already, or because they are too big for a box.
- Prefer a box or spot that already holds the same kind of things. Otherwise choose the most fitting place in the list, the closer spot inside a room before the room itself.
- What is used daily or weekly goes close to where it is used and between hip and eye height. Seasonal and rarely used things go to the attic, the basement or other places that are hard to reach.
- Attics get hot and freeze, basements and sheds are often damp, unless the list says otherwise. Keep photos, papers, electronics, batteries, candles, medicine, food and textiles away from what harms them.
- Medicine, chemicals and sharp tools go out of reach of children and pets. Nothing that can burn goes near heat.
- If no place in the list fits, leave "place" out and say in "why" what kind of place it needs.
- What the person says themselves comes before these rules."""

IDEAS_PROMPT = """You give smart, practical storage ideas for one place in a person's home. Answer with JSON only:
{"summary": "one or two plain sentences: what the place needs most",
 "ideas": [{"title": "short name", "text": "two to four sentences: what to do, step by step, and what goes where",
   "buy": "what to get, with the size it must have, or empty"}]}
Rules:
- 3 to 6 ideas, the most useful first. Start with one that can be done today with nothing bought.
- Use the real sizes given: everything must fit inside them. Where a size is missing, say what to measure and don't guess it.
- Build on what is kept there now, by name. Say also what would be better off somewhere else in the home, and where.
- Think of unused space: height, doors, corners, under and behind things.
- Nothing that needs drilling if the person rents or doesn't want it. Heavy things low, tall furniture fixed to the wall.
- Stay within the budget given. Never write links, shops, brands or prices.
- What the person says themselves comes before these rules."""


DECIDE_PROMPT = """You help a person who is clearing out their home decide what stays and what goes. Answer with JSON only:
{"verdicts": [{"thing": number, "do": "keep|give|sell|toss", "why": "one short, kind sentence, or a question that helps them decide"}]}
Rules:
- One verdict for each thing, and only the numbers given.
- You can't see the things. When in doubt, say keep and ask the question that settles it, such as when it was last used.
- keep: what a home needs, what is used, and anything of sentimental value. Never tell them to part with photos, letters, heirlooms or gifts from someone dear: leave those to them.
- keep: papers that may be needed, such as contracts, tax papers, warranties and certificates.
- give: usable things they have more than one of, have outgrown or no longer use.
- sell: only what is worth the trouble of selling. Never guess a price.
- toss: what is broken, worn out, expired or unsafe. Say where it goes when that isn't the bin: batteries, electronics, paint and chemicals to the recycling station, medicine to the pharmacy.
- What the person says themselves comes before these rules."""


def paths(places: list[StoragePlace]) -> dict[int, str]:
    """Each place with the ones it is in: "Hallway > Closet > Blue box"."""
    by_id = {p.id: p for p in places}
    out: dict[int, str] = {}
    for p in places:
        names, at, seen = [], p, set()
        while at is not None and at.id not in seen:
            seen.add(at.id)
            names.append(at.name)
            at = by_id.get(at.parent_id)
        out[p.id] = " > ".join(reversed(names))
    return out


def _size(p: StoragePlace) -> str:
    parts = [f"{n} {word}" for n, word in ((p.width_cm, "wide"), (p.height_cm, "high"), (p.depth_cm, "deep")) if n]
    return "inside, in cm: " + ", ".join(parts) if parts else ""


def _place_line(p: StoragePlace, path: str, things: list[StoredThing], most: int) -> str:
    facts = [TRAIT_TEXT[t] for t in p.traits.split(",") if t in TRAIT_TEXT]
    if _size(p):
        facts.append(_size(p))
    if p.note.strip():
        facts.append("note: " + p.note.strip()[:200])
    here = [t.name for t in things if t.place_id == p.id]
    if here:
        facts.append("holds " + ", ".join(here[:most]) + (f" and {len(here) - most} more" if len(here) > most else ""))
    return path + (" (" + "; ".join(facts) + ")" if facts else "")


def clean_plan(raw: Any, sorting: list[int], places: set[int]) -> BoxPlan:
    raw = raw if isinstance(raw, dict) else {}
    items = raw.get("boxes") if isinstance(raw.get("boxes"), list) else []
    left = list(dict.fromkeys(sorting))
    boxes = []
    for it in items[:60]:
        if not isinstance(it, dict) or not isinstance(it.get("things"), list):
            continue
        ids = list(dict.fromkeys(n for n in (ai._int(x, 0, 2**53, None) for x in it["things"]) if n in left))
        name = ai._text(it.get("name"), 80)
        if not ids or not name:
            continue
        left = [n for n in left if n not in ids]
        place = ai._int(it.get("place"), 0, 2**53, None)
        place = place if place in places else None
        icon = ai._text(it.get("icon"), 32)
        boxes.append(Box(
            name=name, icon=icon if icon and not any(c.isascii() and c.isalnum() for c in icon) else "📦", thing_ids=ids, place_id=place,
            straight=it.get("new_box") is False and place is not None,
            why=ai._text(it.get("why"), 400), tip=ai._text(it.get("tip"), 300),
        ))
    if not boxes:
        raise ai.AIError(tr("The AI couldn't sort these this time. Try again, or tell it a bit more."))
    return BoxPlan(summary=ai._text(raw.get("summary"), 600), boxes=boxes, left=left)


async def sort(sorting: list[StoredThing], places: list[StoragePlace], things: list[StoredThing], wish: str) -> BoxPlan:
    path = paths(places)
    moving = {t.id for t in sorting}
    staying = [t for t in things if t.id not in moving]
    text = "\n".join([
        "Places in the home:",
        *([f"{p.id}: " + _place_line(p, path[p.id], staying, 12) for p in sorted(places, key=lambda p: path[p.id].lower())] or ["none written down yet"]),
        "",
        "Things to sort:",
        *(f"{t.id}: {t.name}" + (f" ({t.note.strip()[:150]})" if t.note.strip() else "") + (f", now in {path[t.place_id]}" if t.place_id in path else "") for t in sorting),
        "",
        "In their own words: " + (wish.strip() or "nothing more"),
    ])
    answer = await ai.chat([{"role": "system", "content": SORT_PROMPT}, {"role": "user", "content": text}])
    return clean_plan(ai._parse_json(answer), [t.id for t in sorting], set(path))


def clean_verdicts(raw: Any, asked: list[int]) -> Verdicts:
    raw = raw if isinstance(raw, dict) else {}
    found: dict[int, Verdict] = {}
    for it in raw.get("verdicts") if isinstance(raw.get("verdicts"), list) else []:
        if not isinstance(it, dict):
            continue
        n, do = ai._int(it.get("thing"), 0, 2**53, None), ai._text(it.get("do"), 10).lower()
        do = "" if do == "keep" else do
        if n in asked and n not in found and (do in get_args(Leaving)) and it.get("do"):
            found[n] = Verdict(thing_id=n, leaving=do, why=ai._text(it.get("why"), 300))
    if not found:
        raise ai.AIError(tr("The AI couldn't help with these this time. Try again, or tell it a bit more."))
    return Verdicts(verdicts=[found[n] for n in asked if n in found])


async def decide(things: list[StoredThing], places: list[StoragePlace], wish: str) -> Verdicts:
    path = paths(places)
    text = "\n".join([
        "Things:",
        *(f"{t.id}: {t.name}" + (f" ({t.note.strip()[:150]})" if t.note.strip() else "") + (f", kept in {path[t.place_id]}" if t.place_id in path else "") for t in things),
        "",
        "In their own words: " + (wish.strip() or "nothing more"),
    ])
    answer = await ai.chat([{"role": "system", "content": DECIDE_PROMPT}, {"role": "user", "content": text}])
    return clean_verdicts(ai._parse_json(answer), [t.id for t in things])


def clean_ideas(raw: Any) -> Ideas:
    raw = raw if isinstance(raw, dict) else {}
    items = raw.get("ideas") if isinstance(raw.get("ideas"), list) else []
    ideas = [
        IdeaFields(title=ai._text(it.get("title"), 120), text=ai._text(it.get("text"), 2000), buy=ai._text(it.get("buy"), 300))
        for it in items[:10] if isinstance(it, dict) and ai._text(it.get("title"), 120)
    ]
    if not ideas:
        raise ai.AIError(tr("The AI didn't come up with any ideas this time. Try again, or tell it a bit more."))
    return Ideas(summary=ai._text(raw.get("summary"), 600), ideas=ideas)


async def ideas(
    ask: IdeasAsk, place: StoragePlace, places: list[StoragePlace], things: list[StoredThing], kept: list[str],
    picture: tuple[bytes, str] | None,
) -> Ideas:
    path = paths(places)
    mine = path[place.id]
    inside = [p for p in places if p.id != place.id and path[p.id].startswith(mine + " > ")]
    elsewhere = [p for p in places if p.id != place.id and p not in inside]
    text = "\n".join([
        "The place: " + _place_line(place, mine, things, 60),
        "Inside it:",
        *([_place_line(p, path[p.id], things, 20) for p in inside[:60]] or ["no spots written down"]),
        "Elsewhere in the home: " + (", ".join(path[p.id] for p in elsewhere[:60]) or "nothing written down"),
        "Budget: " + BUDGETS[ask.budget],
        "Ideas they have already: " + (", ".join(kept) or "none"),
        "In their own words: " + (ask.wish.strip() or "nothing more"),
        *(["The picture shows the place as it is now. Go by what you see."] if picture else []),
    ])
    content: Any = text
    if picture:
        data, mime = picture
        content = [
            {"type": "text", "text": text},
            {"type": "image_url", "image_url": {"url": f"data:{mime};base64,{base64.b64encode(data).decode()}"}},
        ]
    answer = await ai.chat(
        [{"role": "system", "content": IDEAS_PROMPT}, {"role": "user", "content": content}],
        model=(settings.ai_vision_model or None) if picture else None,
    )
    return clean_ideas(ai._parse_json(answer))
