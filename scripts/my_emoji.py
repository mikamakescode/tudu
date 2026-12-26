#!/usr/bin/env python3
"""Turn a folder of your own emoji pictures into Tudu's "My emoji".

Run it again whenever you add, change or remove pictures in the folder:

    python3 scripts/my_emoji.py ~/Pictures/My_Emojis

Or, to add only some new pictures and keep all the ones already in the app:

    python3 scripts/my_emoji.py --add path/to/new-pictures

The folder is the source of truth. Each picture (PNG, JPG or WebP, with or
without a file ending) becomes a small 128x128 WebP with the background
cut away (transparent), so it sits nicely on every theme, light or dark.
The results go into the web app and the Android app:

    frontend/public/my-emoji/<name>.webp   + frontend/src/lib/my-emoji.json
    android/app/src/main/assets/my-emoji/<name>.webp + .../assets/my-emoji.json

and into a font for each app (see my_emoji_font.py), so they also show in the
fields you type in.

Pictures that are no longer in the folder are removed from the app. The file
name is the emoji's name and search word: "black_cat2.png" shows as "black cat".
When the name matches an ordinary emoji ("cat_face" is 🐱, "tada" is 🎉), the
picture is shown instead of that emoji everywhere in Tudu, also in text.
Renaming a picture changes its name, so projects that used the old one go back
to their coloured dot. Your original pictures are only read, never changed.

Needs Python 3, Pillow, fontTools and rembg:  pip install "rembg[cpu]" pillow fonttools
The first run downloads rembg's background model (about 170 MB).
"""

from __future__ import annotations

import json
import re
import sys
from pathlib import Path

from PIL import Image

from emoji_words import make_words
from my_emoji_font import give_codes, list_text, make_fonts

ROOT = Path(__file__).resolve().parent.parent
WEB_DIR = ROOT / "frontend" / "public" / "my-emoji"
WEB_LIST = ROOT / "frontend" / "src" / "lib" / "my-emoji.json"
ANDROID_DIR = ROOT / "android" / "app" / "src" / "main" / "assets" / "my-emoji"
ANDROID_LIST = ROOT / "android" / "app" / "src" / "main" / "assets" / "my-emoji.json"

SIZE = 128  # pixels; sharp enough for the biggest place an icon is shown
# A stored icon is "my:<id>" and the server allows 32 characters for an icon.
MAX_ID = 29


# Danish letters (and a few others) spelled out, so "løbehjul" is lobehjul, not l_behjul.
_LETTERS = str.maketrans({"æ": "ae", "ø": "o", "å": "aa", "ä": "a", "ö": "o", "ü": "u", "é": "e", "ß": "ss"})


def slug(stem: str) -> str:
    s = re.sub(r"[^a-z0-9]+", "_", stem.lower().translate(_LETTERS)).strip("_")
    return s[:MAX_ID].rstrip("_")


def label(stem: str) -> str:
    """black_cat2 -> black cat, T-rex -> t rex"""
    s = re.sub(r"[_\-\s]+", " ", stem).strip().lower()
    s = re.sub(r"\d+$", "", s).strip()
    return s or stem.lower()


_session = None


def session():
    """The background remover. Its model (about 170 MB) downloads on first use."""
    global _session
    if _session is None:
        try:
            from rembg import new_session
        except ImportError:
            sys.exit('This needs rembg to cut out the backgrounds:  pip install "rembg[cpu]" pillow')
        _session = new_session("isnet-general-use")
    return _session


def make_icon(src: Path) -> Image.Image:
    img = Image.open(src)
    img.load()
    img = img.convert("RGBA")
    if sum(img.getchannel("A").histogram()[:128]) > img.width * img.height // 50:
        alpha = img.getchannel("A")  # already a cut-out: keep its own transparency
    else:
        from rembg import remove

        img = remove(img.convert("RGB"), session=session())
        alpha = img.getchannel("A")
    box = alpha.point(lambda v: 255 if v > 40 else 0).getbbox() or (0, 0, img.width, img.height)
    l, t, r, b = box
    side = max(r - l, b - t)
    side = int(side * 1.04)
    cx, cy = (l + r) // 2, (t + b) // 2
    sq = Image.new("RGBA", (side, side), (0, 0, 0, 0))
    sq.paste(img.crop((cx - side // 2, cy - side // 2, cx - side // 2 + side, cy - side // 2 + side)), (0, 0))
    return sq.resize((SIZE, SIZE), Image.Resampling.LANCZOS)


NAMES = json.loads((Path(__file__).with_name("emoji-names.json")).read_text())


# Hand-picked matches where the name alone gets it wrong (camel is 🐫 here).
MATCH = {k: v for k, v in json.loads((Path(__file__).with_name("my-emoji-match.json")).read_text()).items() if not k.startswith("_")}


def standard_for(id_: str) -> str | None:
    """The ordinary emoji this picture stands for, by its name: cat -> 🐈,
    cat_face -> 🐱, tada -> 🎉 (names and shortcodes from emojibase-data, MIT)."""
    return NAMES.get(id_) or NAMES.get(re.sub(r"_?\d+$", "", id_))


def pictures(folder: Path) -> list[Path]:
    out = []
    for p in sorted(folder.iterdir(), key=lambda p: p.name.lower()):
        if not p.is_file() or p.name.startswith("."):
            continue
        try:
            with Image.open(p) as im:
                im.verify()
        except Exception:
            print(f"  skipped {p.name}: not a picture")
            continue
        out.append(p)
    return out


def main() -> None:
    args = sys.argv[1:]
    add_only = "--add" in args
    args = [a for a in args if a != "--add"]
    if len(args) != 1:
        sys.exit(__doc__)
    folder = Path(args[0]).expanduser()
    if not folder.is_dir():
        sys.exit(f"No such folder: {folder}")

    WEB_DIR.mkdir(parents=True, exist_ok=True)
    ANDROID_DIR.mkdir(parents=True, exist_ok=True)
    before: list[dict] = json.loads(WEB_LIST.read_text())["emoji"] if WEB_LIST.exists() else []
    items: list[dict] = []
    used: set[str] = set()
    taken: set[str] = set()
    for p in pictures(folder):
        stem = p.stem if p.suffix.lower() in {".png", ".jpg", ".jpeg", ".webp"} else p.name
        id_ = slug(stem)
        if not id_:
            print(f"  skipped {p.name}: needs letters or digits in its name")
            continue
        if id_ in used:
            print(f"  skipped {p.name}: same name as another picture")
            continue
        used.add(id_)
        outs = [d / f"{id_}.webp" for d in (WEB_DIR, ANDROID_DIR)]
        # Pictures already made, and not changed since, are kept as they are.
        if not all(o.exists() and o.stat().st_mtime >= p.stat().st_mtime for o in outs):
            icon = make_icon(p)
            for o in outs:
                icon.save(o, "WEBP", quality=88, method=6)
        item = {"id": id_, "name": label(stem)}
        items.append(item)

    if add_only:
        # --add: the folder holds only new or changed pictures. Keep every
        # emoji already in the app, so nothing is removed.
        for old in before:
            if old["id"] not in used and all((d / f"{old['id']}.webp").exists() for d in (WEB_DIR, ANDROID_DIR)):
                used.add(old["id"])
                items.append({"id": old["id"], "name": old["name"]})
        items.sort(key=lambda i: i["id"])

    # Which ordinary emoji each picture is shown instead of: exact names first
    # (cat -> 🐈, black_cat -> 🐈‍⬛), then the last word for the rest (eagle_owl
    # -> 🦉), each emoji going to one picture only.
    for item in items:
        if item["id"] in MATCH:
            if MATCH[item["id"]]:
                item["char"] = MATCH[item["id"]]
                taken.add(item["char"])
            else:
                item["char"] = None
    for exact in (True, False):
        for item in items:
            if "char" in item:
                continue
            id_ = item["id"]
            char = standard_for(id_) if exact else (standard_for(id_.rsplit("_", 1)[1]) if "_" in id_ else None)
            if char and char not in taken:
                taken.add(char)
                item["char"] = char
    for item in items:
        if item.get("char") is None:
            item.pop("char", None)
        print(f"  {item['id']}" + (f" -> {item['char']}" if "char" in item else ""))

    for d in (WEB_DIR, ANDROID_DIR):
        for old in d.glob("*.webp"):
            if old.stem not in used:
                old.unlink()
                print(f"  removed {old.stem} (no longer in the folder)")

    # Each picture keeps its private character in the font for good.
    codes = {i["id"]: i["code"] for i in before if "code" in i}
    for item in items:
        if item["id"] in codes:
            item["code"] = codes[item["id"]]
    give_codes(items)
    text = list_text(items)
    WEB_LIST.write_text(text)
    ANDROID_LIST.write_text(text)
    make_fonts(items)
    make_words()
    print(f"{len(items)} emoji ready. Commit the changes and build a new release to use them.")


if __name__ == "__main__":
    main()
