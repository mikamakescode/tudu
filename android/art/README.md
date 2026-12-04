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
