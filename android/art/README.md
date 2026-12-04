# App icon

A leather diary cover with a gold-tooled ring and tick, and a red bookmark.

- `icon-background.svg` is the leather, stitching and bookmark. It's drawn with
  SVG filters for the grain, which Android vectors can't do, so it ships as
  PNGs in `app/src/main/res/mipmap-*/ic_launcher_background.png`
  (108 dp: 108, 162, 216, 324 and 432 px). Replace `SIZE` with the pixel size and render
  each one in a browser to make new ones.
- `icon-foreground.svg` is the gold ring and tick, which ships as the vector
  `drawable/ic_launcher_foreground.xml`.
