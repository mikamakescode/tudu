# My emoji

Your own painted pictures can be used as icons for projects and goals, next to
the normal emoji. They are the first group, "My emoji", in the emoji picker on
the web and in the Android app, and you can search them by name.

They are built into the app, so adding new ones means updating the app.

## Adding or changing them

The easy way: put the new pictures in your emoji folder and ask Claude to
"add my new emojis". Claude reads the folder, makes the small versions and
opens a pull request.

To do it yourself, from the `tudu` folder:

```sh
pip install "rembg[cpu]" pillow          # once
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
- Removes any that are no longer in the folder.

The file name is the name: `black_cat2.png` shows as "black cat" and is
found by searching "cat". Don't rename a picture once it's in use: projects
and goals that used the old name lose their icon (Android shows 🏷️ instead).
Pictures that already have a transparent background are kept as they are.

Then update the server (`git pull && docker compose up -d --build`) and make a
new release for the Android app.
