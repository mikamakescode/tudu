"""Houseplants that are poisonous to cats (and mostly dogs too).

A safety net under the AI: a plant found here is always flagged and never suggested, whatever the AI says.
Based on the ASPCA list of toxic plants. Matching is on the botanical or common name, so "Monstera deliciosa",
"Swiss cheese plant" and "monstera" all match.
"""

import re
from typing import Any

from .i18n import N_, tr

# (words to look for, what it is, how bad). "deadly" means even a nibble or pollen can kill a cat.
_LIST: list[tuple[tuple[str, ...], str, str]] = [
    (("lilium", "hemerocallis", "daylily", "day lily", "easter lily", "tiger lily", "stargazer", "asiatic lily",
      "oriental lily"), N_("Lilies: even pollen or vase water can cause kidney failure in cats"), "deadly"),
    (("cycas", "sago palm", "zamia"), N_("Sago palm: liver failure, often deadly"), "deadly"),
    (("nerium", "oleander"), N_("Oleander: affects the heart"), "deadly"),
    (("convallaria", "lily of the valley", "lily-of-the-valley"), N_("Lily of the valley: affects the heart"), "deadly"),
    (("digitalis", "foxglove"), N_("Foxglove: affects the heart"), "deadly"),
    (("taxus", "yew"), N_("Yew: affects the heart"), "deadly"),
    (("ricinus", "castor bean"), N_("Castor bean: very poisonous"), "deadly"),
    (("kalanchoe", "mother of thousands", "flaming katy"), N_("Kalanchoe: vomiting, can affect the heart"), "toxic"),
    (("monstera", "swiss cheese"), N_("Monstera: mouth and stomach irritation"), "toxic"),
    (("epipremnum", "pothos", "devil's ivy", "devils ivy"), N_("Pothos: mouth and stomach irritation"), "toxic"),
    (("philodendron",), N_("Philodendron: mouth and stomach irritation"), "toxic"),
    (("dieffenbachia", "dumb cane"), N_("Dieffenbachia: mouth and throat swelling"), "toxic"),
    (("spathiphyllum", "peace lily"), N_("Peace lily: mouth and stomach irritation"), "toxic"),
    (("zantedeschia", "calla"), N_("Calla lily: mouth and stomach irritation"), "toxic"),
    (("aglaonema", "chinese evergreen"), N_("Chinese evergreen: mouth and stomach irritation"), "toxic"),
    (("alocasia", "colocasia", "elephant ear", "caladium"), N_("Elephant ear: mouth and stomach irritation"), "toxic"),
    (("syngonium", "arrowhead"), N_("Arrowhead plant: mouth and stomach irritation"), "toxic"),
    (("anthurium", "flamingo flower"), N_("Anthurium: mouth and stomach irritation"), "toxic"),
    (("zamioculcas", "zz plant", "zanzibar gem"), N_("ZZ plant: mouth and stomach irritation"), "toxic"),
    (("schefflera", "umbrella tree", "umbrella plant"), N_("Schefflera: mouth and stomach irritation"), "toxic"),
    (("dracaena", "sansevieria", "snake plant", "mother-in-law", "dragon tree", "corn plant", "lucky bamboo"),
     N_("Dracaena and snake plant: vomiting, drooling"), "toxic"),
    (("cordyline", "ti plant"), N_("Cordyline: vomiting"), "toxic"),
    (("yucca",), N_("Yucca: vomiting"), "toxic"),
    (("ficus", "rubber plant", "rubber tree", "fiddle leaf", "fiddle-leaf", "weeping fig"),
     N_("Ficus: sap irritates mouth and skin"), "toxic"),
    (("aloe",), N_("Aloe: vomiting, lethargy"), "toxic"),
    (("crassula", "jade plant"), N_("Jade plant: vomiting, wobbliness"), "toxic"),
    (("euphorbia", "poinsettia", "crown of thorns"), N_("Euphorbia: irritating sap"), "toxic"),
    (("cyclamen",), N_("Cyclamen: vomiting; the tuber is the worst"), "toxic"),
    (("narcissus", "daffodil", "tulipa", "tulip", "hyacinth", "hippeastrum", "amaryllis", "crocus autumnale",
      "colchicum"), N_("Spring bulb: vomiting; the bulbs are worst"), "toxic"),
    (("clivia", "kaffir lily", "bush lily"), N_("Clivia: vomiting, drooling"), "toxic"),
    (("chrysanthemum", "mum "), N_("Chrysanthemum: vomiting, drooling"), "toxic"),
    (("begonia",), N_("Begonia: mouth irritation; the tubers are worst"), "toxic"),
    (("hedera", "english ivy", "irish ivy"), N_("Ivy: vomiting, drooling"), "toxic"),
    (("asparagus",), N_("Asparagus fern: berries and sap irritate"), "toxic"),
    (("tradescantia", "wandering"), N_("Tradescantia: skin and mouth irritation"), "toxic"),
    (("codiaeum", "croton"), N_("Croton: vomiting, irritating sap"), "toxic"),
    (("senecio", "curio", "string of pearls", "string of bananas", "string of dolphins"),
     N_("String of pearls: vomiting, drooling"), "toxic"),
    (("hydrangea", "azalea", "rhododendron", "gardenia", "pelargonium", "geranium", "oxalis", "agave",
      "adenium", "desert rose", "solanum", "jerusalem cherry", "lantana", "plumeria"),
     N_("Poisonous to cats"), "toxic"),
]

# Plants with "lily" in the name that are not true lilies and are not on the list above.
_LILY_SAFE = ("peace lily", "calla", "kaffir lily", "bush lily", "lily of the valley", "lily-of-the-valley")


def _words(text: str) -> str:
    return " " + re.sub(r"[^a-z' -]+", " ", text.lower()) + " "


def check(*names: str) -> dict[str, Any] | None:
    """{"level": "deadly"|"toxic", "why": "..."} if any of the names is a plant poisonous to cats."""
    text = _words(" ".join(n for n in names if n))
    if not text.strip():
        return None
    found: dict[str, Any] | None = None
    for words, why, level in _LIST:
        for w in words:
            if re.search(r"(?<![a-z])" + re.escape(w.strip()) + r"(?![a-z])", text):
                if found is None or (level == "deadly" and found["level"] != "deadly"):
                    found = {"level": level, "why": tr(why)}
                break
    if found is None and re.search(r"(?<![a-z])lil(y|ies)(?![a-z])", text) and not any(s in text for s in _LILY_SAFE):
        found = {"level": "deadly", "why": tr("Lilies: even pollen or vase water can cause kidney failure in cats")}
    return found


def has_pets(home: dict[str, Any] | None) -> bool:
    pets = ((home or {}).get("pets") or "").strip().lower()
    return bool(pets) and pets not in ("no", "none", "no pets", "-")


def plant_warning(name: str, species: str, care: dict[str, Any] | None) -> dict[str, Any] | None:
    """The warning to show for a plant. The ASPCA's verdict (looked up with the care advice) comes first,
    then Tudu's own list, then the AI's advice."""
    care = care or {}
    cats = care.get("cats") or {}
    local = check(name, species, care.get("species", ""), care.get("common_name", ""))
    if cats.get("verdict") == "toxic":
        level = local["level"] if local else "toxic"
        why = local["why"] if local else tr("Listed as toxic to cats by the ASPCA")
        return {"level": level, "why": why, "source": cats.get("title", ""), "url": cats.get("url", "")}
    if cats.get("verdict") == "safe":
        return None
    if local:
        return local
    if care.get("pet_safe") is False:
        return {"level": "toxic", "why": care.get("toxicity") or tr("Poisonous to pets")}
    return None


def cat_status(care: dict[str, Any] | None) -> dict[str, Any]:
    """What is known about cat safety, and from where: verdict safe|toxic|unknown|unchecked."""
    cats = (care or {}).get("cats")
    return cats if isinstance(cats, dict) and cats.get("verdict") else {"verdict": "unchecked", "title": "", "url": ""}


async def warning_for(name: str, species: str) -> dict[str, Any] | None:
    """Check a plant that's being added: the ASPCA list first, then Tudu's own list."""
    from . import plant_sources as sources

    local = check(name, species)
    entries = await sources._safe(sources.aspca_entries())
    entry = sources.aspca_match(entries, species, name) if entries else None
    if entry and entry["toxic"]:
        return {"level": local["level"] if local else "toxic",
                "why": local["why"] if local else tr("Listed as toxic to cats by the ASPCA ({name})", name=entry["name"]),
                "source": f"ASPCA: {entry['name']}", "url": entry["url"]}
    if entry:
        return None
    return local
