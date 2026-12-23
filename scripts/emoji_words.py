#!/usr/bin/env python3
"""Make the word list behind the emoji that pop up while you type.

"cat" and "kat" both offer the cats. The list has English and Danish words for
every emoji and every own picture, best match first. scripts/my_emoji.py runs
this by itself; to run it alone (after changing emoji-extra-words.json):

    python3 scripts/emoji_words.py

Reads emoji-tags.json (names from emojibase-data, MIT), emoji-extra-words.json
(words added by hand) and the list of own pictures. Writes emoji-words.json for
the web app and the Android app. Needs nothing but Python 3.
"""

from __future__ import annotations

import json
import re
from collections import defaultdict
from pathlib import Path

SCRIPTS = Path(__file__).resolve().parent
ROOT = SCRIPTS.parent
MINE = ROOT / "frontend" / "src" / "lib" / "my-emoji.json"
OUT = [ROOT / "frontend" / "src" / "lib" / "emoji-words.json", ROOT / "android" / "app" / "src" / "main" / "assets" / "emoji-words.json"]
MOST = 12  # emoji kept for one word

WORD = re.compile(r"[^\W\d_]{2,}")


def plain(emoji: str) -> str:
    return emoji.replace("\ufe0f", "")


def words_of(name: str) -> list[str]:
    return WORD.findall(name.lower())


def build() -> dict:
    tags = json.loads((SCRIPTS / "emoji-tags.json").read_text())["emoji"]
    names = json.loads((SCRIPTS / "emoji-names.json").read_text())
    extra = json.loads((SCRIPTS / "emoji-extra-words.json").read_text())
    mine = json.loads(MINE.read_text())["emoji"]
    common = set(" ".join(extra["common"].values()).split())
    short = set(extra["short"].split()) | set(extra["words"])
    unkind = set(extra["unkind"].split())
    painted = {plain(e["char"]): e for e in mine if "char" in e}
    known = {plain(row[0]) for row in tags}

    # word -> {emoji: how well it fits, lower is better}
    found: dict[str, dict[str, float]] = defaultdict(dict)
    order: dict[str, int] = {}

    def add(word: str, emoji: str, score: float) -> None:
        if not WORD.fullmatch(word) or word in unkind or (len(word) == 2 and word not in short):
            return
        order.setdefault(emoji, len(order))
        # Your own pictures go before ordinary emoji that fit as well.
        if emoji.startswith("my:") or plain(emoji) in painted:
            score -= 1.5
        found[word][emoji] = min(score, found[word].get(emoji, 99))

    def name(text: str, emoji: str) -> None:
        """A name of one word says it best; a word out of a longer name says less."""
        words = words_of(text)
        if len(words) == 1:
            add(words[0], emoji, 1)
        elif len(words) <= 3:
            for w in words:
                if w not in common:
                    add(w, emoji, 3)

    for emoji, *languages in tags:
        for label, *words in languages:
            name(label, emoji)
            for w in words:
                add(w, emoji, 2)
    for shortcode, emoji in names.items():
        if plain(emoji) in known:
            add(shortcode, emoji, 2)
    for e in mine:
        emoji = e.get("char") or f"my:{e['id']}"
        name(e["name"], emoji)
        add(re.sub(r"[_\d]", "", e["id"]), emoji, 2)
        for w in extra["pictures"].get(e["id"], "").split():
            add(w, emoji, 2)
    ids = {f"my:{e['id']}" for e in mine}
    for word, list_ in extra["words"].items():
        for i, emoji in enumerate(list_):
            if emoji.startswith("my:") and emoji not in ids:
                print(f"  {word}: there is no picture {emoji}")
            elif not emoji.startswith("my:") and plain(emoji) not in known:
                print(f"  {word}: unknown emoji {emoji}")
            else:
                add(word, emoji, 0)
                found[word][emoji] = -10 + i

    words = {}
    for word in sorted(found):
        fits = found[word]
        words[word] = sorted(fits, key=lambda e: (fits[e], order[e]))[:MOST]
    # "cats" gives what "cat" gives (the apps take the ending off), not only the one emoji called cats.
    for word in list(words):
        single = words.get(word[:-1]) if word.endswith("s") else None
        if single and word not in extra["words"] and set(words[word]) <= set(single):
            del words[word]
    return {"common": sorted(common), "words": words}


def make_words() -> None:
    data = build()
    rows = ",\n".join(f"{json.dumps(w, ensure_ascii=False)}:{json.dumps(e, ensure_ascii=False, separators=(',', ':'))}" for w, e in data["words"].items())
    text = f'{{"common":{json.dumps(" ".join(data["common"]), ensure_ascii=False)},\n"words":{{\n{rows}\n}}}}\n'
    for out in OUT:
        out.write_text(text)
    print(f"{len(data['words'])} words for emoji ready.")


if __name__ == "__main__":
    make_words()
