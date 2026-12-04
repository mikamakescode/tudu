# App icon

`icon-source.png` is the original: a stitched leather patch with a gold
checkmark, 1254 × 1254 px on white.

Android icons change shape (circle, rounded square, squircle), so the app uses
an adaptive icon made from it:

- `mipmap-*/ic_launcher_foreground.png`: the patch cut out of its white
  background, about 70 of the 108 dp, with a soft shadow.
- `mipmap-*/ic_launcher_background.png`: a darker, softened piece of the same
  leather behind it.
- `drawable/ic_launcher_mono.xml`: the checkmark alone, for themed icons.
- `drawable-nodpi/ic_app_badge.png`: the patch on the login screen.

# Analogue theme

- `drawable-nodpi/analogue_paper.webp`, `analogue_edges.webp`,
  `analogue_leather.webp` are the web app's Analogue textures
  (`frontend/src/assets/analogue/*.svg`) drawn out as pictures, since Android
  can't draw those SVG filters. The paper is the yellowed colour, mottle and
  grain in one tile.
- Fonts, all under the SIL Open Font License from Google Fonts:
  IM Fell English (headings), EB Garamond (text), La Belle Aurore (handwriting).
