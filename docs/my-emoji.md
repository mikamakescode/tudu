# My emoji

Your own painted pictures can be used as icons for projects and goals, next to
the normal emoji. They are the first group, "My emoji", in the emoji picker on
the web and in the Android app, and you can search them by name.

When a picture's name matches an ordinary emoji (`cat_face` is 🐱, `tada` is
🎉, `evergreen_tree` is 🌲), your picture is shown instead of that emoji
everywhere in Tudu: in the picker, as icons and inside text.

## In text

Task, event, goal and project titles can hold emoji. Use the ☺ button next to
the title (web and Android) to add one, or just type the ordinary emoji. Yours
are stored as the ordinary emoji they stand for, so they still read right in
other apps, notifications and calendar sync. The few with no ordinary match
are written `:name:`, for example `:grey_cat:`. Widgets and notifications
can't show pictures, so they show the ordinary emoji, or leave `:name:` out.

They show as your pictures while you type, too. A text field can only show
letters, so the pictures are also packed into a font that the text fields use
(`scripts/my_emoji_font.py` makes it; the script below runs it for you).

They are built into the app, so adding new ones means updating the app.

## Adding or changing them

The easy way: put the new pictures in your emoji folder and ask Claude to
"add my new emojis". Claude reads the folder, makes the small versions and
opens a pull request.

To do it yourself, from the `tudu` folder:

```sh
pip install "rembg[cpu]" pillow fonttools # once
python3 scripts/my_emoji.py ~/Pictures/My_Emojis
git add -A && git commit -m "Update my emoji" && git push
```

The first run downloads a background-removal model (about 170 MB). Each run
takes a second or two per picture.

What the script does:

- Reads every picture in the folder (PNG, JPG or WebP). Your originals are never changed.
- Cuts the background away so it is transparent, trims the edges and makes a
  128×128 WebP (about 8 KB each).
- Puts them in `frontend/public/my-emoji/` (web) and
  `android/app/src/main/assets/my-emoji/` (Android), with a list of names.
- Packs all of them into one font for the web and one for Android (about 1.5 MB each).
- Matches each name to an ordinary emoji (names and shortcodes from
  emojibase-data, in `scripts/emoji-names.json`). If two pictures match the
  same emoji, the first by name wins (`black_cat` before `black_cat2`).
- If a name picks the wrong emoji, set it in `scripts/my-emoji-match.json`
  (for example `"camel": "🐫"`, since Unicode's plain "camel" is the one-hump 🐪).
- Skips pictures that were already made and haven't changed, so a rerun only
  works on new ones.
- Removes any that are no longer in the folder.

Only adding a few? Put just the new pictures in a folder of their own and run
`python3 scripts/my_emoji.py --add that-folder`. Every emoji already in the
app is kept, and nothing is removed. This is what Claude uses, so it only has
to copy the new pictures from your computer.

The file name is the name: `black_cat2.png` shows as "black cat" and is
found by searching "cat". Don't rename a picture once it's in use: projects
and goals that used the old name lose their icon (Android shows 🏷️ instead).
Pictures that already have a transparent background are kept as they are.

Then update the server (`git pull && docker compose up -d --build`) and make a
new release for the Android app.
