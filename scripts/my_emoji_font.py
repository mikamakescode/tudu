#!/usr/bin/env python3
"""Make "My emoji" into a font, so the pictures also show while you type.

A text field can only show letters, not pictures. So the pictures are also
packed into a colour font, which the web app and the Android app use in their
text fields. scripts/my_emoji.py runs this by itself; to run it alone:

    python3 scripts/my_emoji_font.py

Each picture gets a private character of its own ("code" in my-emoji.json,
kept for good once given). It is also drawn for the ordinary emoji it stands
for, if any. Needs Python 3, Pillow and fontTools:  pip install fonttools pillow
"""

from __future__ import annotations

import base64
import io
import json
from pathlib import Path

from fontTools.feaLib.builder import addOpenTypeFeaturesFromString
from fontTools.fontBuilder import FontBuilder
from fontTools.pens.ttGlyphPen import TTGlyphPen
from fontTools.ttLib import newTable
from fontTools.ttLib.tables.BitmapGlyphMetrics import SmallGlyphMetrics
from fontTools.ttLib.tables.C_B_D_T_ import cbdt_bitmap_format_17
from fontTools.ttLib.tables.E_B_L_C_ import BitmapSizeTable, SbitLineMetrics, Strike as IndexStrike, eblc_index_sub_table_1
from fontTools.ttLib.tables.S_V_G_ import SVGDocument
from fontTools.ttLib.tables.sbixGlyph import Glyph as SbixGlyph
from fontTools.ttLib.tables.sbixStrike import Strike
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
PICTURES = ROOT / "frontend" / "public" / "my-emoji"
LIST = ROOT / "frontend" / "src" / "lib" / "my-emoji.json"
WEB_FONT = ROOT / "frontend" / "src" / "assets" / "my-emoji.ttf"
FIREFOX_FONT = ROOT / "frontend" / "src" / "assets" / "my-emoji-firefox.ttf"
WEB_CSS = ROOT / "frontend" / "src" / "my-emoji-font.css"
ANDROID_FONT = ROOT / "android" / "app" / "src" / "main" / "res" / "font" / "my_emoji.ttf"

FIRST_CODE = 0xF0000  # a private-use area, so no other font has these
EM = 1000
SIDE = 1.3  # a picture is this many times the text size, like in EmojiText
PX = 96  # pixels across a picture
PAD = 0.04  # space on each side, in ems
VS16 = 0xFE0F
ZWJ = 0x200D


def give_codes(items: list[dict]) -> None:
    """New pictures get the next free private character."""
    top = max((int(i["code"], 16) for i in items if "code" in i), default=FIRST_CODE - 1)
    for i in items:
        if "code" not in i:
            top += 1
            i["code"] = f"{top:X}"


def png(id_: str) -> bytes:
    with Image.open(PICTURES / f"{id_}.webp") as im:
        im = im.convert("RGBA").resize((PX, PX), Image.Resampling.LANCZOS)
    out = io.BytesIO()
    # 256 colours is plenty at this size, and makes the font a third as big.
    im.quantize(256, method=Image.Quantize.FASTOCTREE).save(out, "PNG", optimize=True)
    return out.getvalue()


def webp(id_: str) -> bytes:
    """Smaller than the PNG, and Firefox can show it inside a font."""
    with Image.open(PICTURES / f"{id_}.webp") as im:
        im = im.convert("RGBA").resize((PX, PX), Image.Resampling.LANCZOS)
    out = io.BytesIO()
    im.save(out, "WEBP", quality=85)
    return out.getvalue()


def build(items: list[dict], kind: str) -> bytes:
    """kind: "CBDT" (what Android uses), "sbix" (Chrome, Edge, Safari) or "SVG"
    (Firefox, which can't show the other two on every system)."""
    side = round(SIDE * EM)
    advance = round((SIDE + 2 * PAD) * EM)
    bottom = -round(0.3 * EM)
    ppem = round(PX / SIDE)

    names = {i["id"]: f"e{i['code']}" for i in items}
    cmap: dict[int, str] = {}
    ligatures = []
    parts: set[int] = set()
    for i in items:
        glyph = names[i["id"]]
        cmap[int(i["code"], 16)] = glyph
        chars = [ord(c) for c in i.get("char", "") if ord(c) != VS16]
        if len(chars) == 1:
            cmap[chars[0]] = glyph
        elif chars:
            ligatures.append((chars, glyph))
            parts.update(chars)
    # The parts of joined emoji (black bird = bird + black square) have to be in
    # the font. One with no picture of its own is left as an empty glyph.
    blanks = {c: f"u{c:04X}" for c in sorted(parts | {ZWJ, VS16}) if c not in cmap}
    cmap.update(blanks)

    order = [".notdef", "space", *blanks.values(), *names.values()]
    cmap[0x20] = "space"
    pictures = set(names.values())

    def outline(name: str):
        pen = TTGlyphPen(None)
        if name in pictures and kind == "sbix":  # sbix places the picture by the outline's box
            x = round(PAD * EM)
            pen.moveTo((x, bottom)), pen.lineTo((x, bottom + side)), pen.lineTo((x + side, bottom + side)), pen.lineTo((x + side, bottom))
            pen.closePath()
        return pen.glyph()

    fb = FontBuilder(EM, isTTF=True)
    fb.setupGlyphOrder(order)
    fb.setupCharacterMap(cmap)
    fb.setupGlyf({n: outline(n) for n in order})
    fb.setupHorizontalMetrics(
        {n: (advance if n in pictures else 250 if n == "space" else 0, round(PAD * EM) if n in pictures and kind == "sbix" else 0) for n in order}
    )
    # Like the text fonts, so a line with a picture isn't taller than the others.
    fb.setupHorizontalHeader(ascent=900, descent=-220)
    fb.setupOS2(sTypoAscender=900, sTypoDescender=-220, sTypoLineGap=0, usWinAscent=900, usWinDescent=220)
    fb.setupNameTable({"familyName": "Tudu My Emoji", "styleName": "Regular"})
    fb.setupPost()
    font = fb.font
    if ligatures:
        rows = "\n".join(
            f"  sub {' '.join(cmap[c] for c in chars)} by {glyph};" for chars, glyph in sorted(ligatures, key=lambda l: -len(l[0]))
        )
        # The variation mark inside a sequence (bear + joiner + snowflake + mark) is skipped.
        addOpenTypeFeaturesFromString(
            font,
            f"table GDEF {{ GlyphClassDef , , [{cmap[VS16]}], ; }} GDEF;\n"
            f"feature ccmp {{\n lookupflag IgnoreMarks;\n{rows}\n}} ccmp;",
        )

    pngs = {names[i["id"]]: png(i["id"]) for i in items} if kind != "SVG" else {}
    if kind == "SVG":
        table = font["SVG "] = newTable("SVG ")
        table.docList = []
        for i in items:
            gid = font.getGlyphID(names[i["id"]])
            data = base64.b64encode(webp(i["id"])).decode()
            # In an SVG glyph y points down and 0 is the line the letters stand on.
            doc = (
                f'<svg xmlns="http://www.w3.org/2000/svg"><g id="glyph{gid}"><image x="{round(PAD * EM)}" y="{-(bottom + side)}" '
                f'width="{side}" height="{side}" href="data:image/webp;base64,{data}"/></g></svg>'
            )
            table.docList.append(SVGDocument(doc, gid, gid, True))
        table.docList.sort(key=lambda d: d.startGlyphID)
    elif kind == "sbix":
        table = font["sbix"] = newTable("sbix")
        strike = Strike(ppem=ppem, resolution=72)
        for n in order:
            strike.glyphs[n] = SbixGlyph(glyphName=n, graphicType="png " if n in pngs else None, imageData=pngs.get(n))
        table.strikes[ppem] = strike
    else:
        top_px = round((bottom + side) * ppem / EM)
        cbdt = font["CBDT"] = newTable("CBDT")
        cbdt.version = 3.0
        data = {}
        for n, image in pngs.items():
            g = cbdt_bitmap_format_17(b"", font)
            g.metrics = SmallGlyphMetrics()
            g.metrics.height = g.metrics.width = PX
            g.metrics.BearingX = round(PAD * ppem)
            g.metrics.BearingY = top_px
            g.metrics.Advance = round(advance * ppem / EM)
            g.imageData = image
            data[n] = g
        cbdt.strikeData = [data]
        cblc = font["CBLC"] = newTable("CBLC")
        cblc.version = 3.0
        size = BitmapSizeTable()
        for d in ("hori", "vert"):
            m = SbitLineMetrics()
            m.ascender, m.descender, m.widthMax = top_px, top_px - PX, round(advance * ppem / EM)
            for k in ("caretSlopeNumerator", "caretSlopeDenominator", "caretOffset", "minOriginSB", "minAdvanceSB", "maxBeforeBL", "minAfterBL", "pad1", "pad2"):
                setattr(m, k, 0)
            setattr(size, d, m)
        size.colorRef, size.ppemX, size.ppemY, size.bitDepth, size.flags = 0, ppem, ppem, 32, 1
        index = eblc_index_sub_table_1(b"", font)
        index.indexFormat, index.imageFormat = 1, 17
        index.names = list(pngs)
        index.firstGlyphIndex, index.lastGlyphIndex = font.getGlyphID(index.names[0]), font.getGlyphID(index.names[-1])

        s = IndexStrike()
        s.bitmapSizeTable, s.indexSubTables = size, [index]
        cblc.strikes = [s]
    out = io.BytesIO()
    font.save(out)
    return out.getvalue()


def css(items: list[dict]) -> str:
    codes = set()
    for i in items:
        codes.add(int(i["code"], 16))
        codes.update(ord(c) for c in i.get("char", ""))
    codes -= {ZWJ, VS16}
    ranges: list[list[int]] = []
    for c in sorted(codes):
        if ranges and c == ranges[-1][1] + 1:
            ranges[-1][1] = c
        else:
            ranges.append([c, c])
    # The joiner and the variation mark go along, or joined emoji fall apart.
    text = ", ".join(["U+200D", "U+FE0F"] + [f"U+{a:X}" if a == b else f"U+{a:X}-{b:X}" for a, b in ranges])
    return (
        "/* Made by scripts/my_emoji_font.py. Only downloaded when one of these characters is on the page. */\n"
        "@font-face {\n  font-family: 'Tudu My Emoji';\n"
        # The first line is for older browsers, which skip the second. Firefox shows
        # white squares with the usual font, so it gets one of its own.
        "  src: url('./assets/my-emoji.ttf') format('truetype');\n"
        "  src:\n    url('./assets/my-emoji.ttf') format('truetype') tech(color-sbix),\n"
        "    url('./assets/my-emoji-firefox.ttf') format('truetype') tech(color-SVG);\n"
        f"  font-display: swap;\n  unicode-range: {text};\n}}\n"
    )


def make_fonts(items: list[dict]) -> None:
    for path, kind in ((WEB_FONT, "sbix"), (FIREFOX_FONT, "SVG"), (ANDROID_FONT, "CBDT")):
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(build(items, kind))
        print(f"  {path.relative_to(ROOT)}: {path.stat().st_size // 1024} KB")
    WEB_CSS.write_text(css(items))


def list_text(items: list[dict]) -> str:
    return '{"emoji": [\n' + ",\n".join("  " + json.dumps(i, ensure_ascii=False) for i in items) + "\n]}\n"


def main() -> None:
    items = json.loads(LIST.read_text())["emoji"]
    give_codes(items)
    for path in (LIST, ROOT / "android" / "app" / "src" / "main" / "assets" / "my-emoji.json"):
        path.write_text(list_text(items))
    make_fonts(items)


if __name__ == "__main__":
    main()
