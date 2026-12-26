# Notes

Notes are pages you write in TUDU, on the web and in the Android app. They are **private to
you** until you share one.

- **Writing**: tap or click anywhere on a note to write there. The text is Markdown, shown as
  you type with the marks faded and headings picked out: `## ` makes a heading, `- [ ] ` a
  checklist item, `- ` a bullet, `> ` a quote, `**bold**`, `==highlight==`. Lists carry on when
  you press Enter, and Enter on an empty item ends the list. The buttons above the text do the
  same if you'd rather not type the marks.
- **Reading**: a note opens as a tidy page. Tick checklist boxes straight on the page; ticked
  ones are shown at the bottom of their list, while the note's text keeps its order.
  **+ task** next to a checklist item (or the **+ task** button while writing) adds that line
  to your tasks: Someday (at the bottom of Today), or the note's project if it has one.
- **Links and tags**: `[[Another note]]` links to that note (or makes it, if it doesn't exist
  yet), and a note shows which notes link to it under **Linked from**. `#word` is a tag: click
  one to see every note with it.
- **Folders**: folders inside folders (`Home/Garden`). On the web, drag a note or a folder onto
  another folder to move it; right-click (or ⋯) a folder to rename, move or delete it. Give a
  note an emoji, pin it, or attach it to a project (it then shows on the project's page).
- **Obsidian-style Markdown**: `[[Note#Heading]]` and `[[Note|shown text]]`, `![[Note]]` shows
  another note (or one of its sections) inside this one, `![[photo.jpg]]` shows a picture,
  callouts (`> [!tip] Title`, foldable with `+`/`-`), tables, `- [/]` half-done and `- [-]`
  cancelled items, `%%hidden comments%%`, nested tags (`#home/garden`), and properties at the
  top between `---` lines (`aliases:` gives a note other names its links can use; `tags:` adds
  tags). Renaming a note updates the links to it in your other notes.
- **Pictures and files**: paste or drop them into a note while writing (web), or 📎 to pick one
  (web and Android). They're private like the note; people a note is shared with see its
  pictures.
- **Finding your way**: **Ctrl+O** jumps to a note by name (or **🔎 Jump to** on the phone),
  **Ctrl+P** lists every command, **Ctrl+G** opens the graph of all notes and their links.
  Typing `[[` suggests notes to link. Search understands `#tag`, `tag:x`, `path:folder` and
  `file:name`. Each note shows its outline, the notes that link to it (with the line that does),
  notes that **mention** it without linking (one tap makes the link), its properties and a
  small graph of its neighbours. On the web, hover a link to preview the note.
- **Daily notes**: **🗓️ Today** (and **📓 Day note** on the Today page) opens the note for the
  day in the *Daily notes* folder, made from your *Daily note* template if you have one; ‹ ›
  go to the day before and after.
- **Templates**: notes in a folder called *Templates*. Insert one from the ⋯ menu or 📄;
  `{{title}}`, `{{date}}`, `{{time}}` and formats like `{{date:dddd D MMMM}}` are filled in.
- **Canvas**: a board of cards and notes joined by lines (Obsidian's `.canvas` format). Web:
  double-click to add a card, drag a card's edge dot to another card to connect them, group,
  colour, zoom. Android: move cards, add and edit cards, **Connect**, colour and delete.
- **Obsidian vault**: ⌘ Commands → *Import an Obsidian vault* takes a zip of your vault
  (folders, notes, canvases, attachments; the `.obsidian` settings folder is skipped).
  *Export* gives everything back as a vault zip that Obsidian opens.
- **Sharing**: **Share** lets you pick, for each person on your TUDU, *Not shared*, *Can read*
  or *Can write*. People who can write see each other's words within a few seconds. If two
  people change a note at the same time, both changes are kept: changes to different lines are
  merged, and when both changed the same lines, both versions are kept one under the other, so
  nothing anyone wrote is lost. Only the owner can share, file or delete a note; someone it's
  shared with can take it off their own list.
- **Hiding the contents**: ⋯ → **🙈 Hide the contents** covers a note's text. Lists, search
  results, link previews, canvases and the project page then show only its title, and opening it
  shows a cover with a **Show the contents** button. Leaving the note (or **🙈 Hide**) covers it
  again. This is for keeping text away from people looking at your screen. It isn't a lock:
  there is no password, and the text is stored like any other note. Searching still finds the
  note by its words. Only the owner can switch it on or off, and people it's shared with get
  the cover too.
- **Earlier versions** (web): every save is kept for two days, and after that the last version
  of each writing session. Pick one to see it and go back to it.
- **Trash**: deleted notes stay in the trash for 30 days, and can be put back.
- **Offline**: notes are kept on the device. Writing offline is saved there and sent when
  there is a connection. Sending and fetching happen quietly in the background (on Android
  with the rest of the sync, about every 15 minutes, and right after you write), and never
  cover the screen or block the menu.

## API

All under `/api/notes`, with the usual login or API key:

| | |
| --- | --- |
| `GET /api/notes` | Your notes and those shared with you (`?q=` searches, `?trash=true` lists the trash) |
| `POST /api/notes` | New note: `title`, `body`, `icon`, `notebook`, `pinned`, `project_id`, and an optional `uid` so a retry doesn't make it twice |
| `GET /api/notes/{id}` | One note |
| `PATCH /api/notes/{id}` | Change it. Send `base_version` (the `version` you started from) with `title`/`body` so others' changes are merged in, not overwritten. When sending again from the same `base_version` before an answer came back, give both saves the same `writer` (any id), so the second continues the first instead of clashing with it |
| `DELETE /api/notes/{id}` | To the trash (owner; `?forever=true` deletes it), or off your list (others) |
| `POST /api/notes/{id}/restore` | Back from the trash |
| `PUT /api/notes/{id}/shares` | Who it's shared with: `[{"user_id": 2, "can_edit": true}]` |
| `GET /api/notes/{id}/history` | Earlier versions, newest first |

Folders: `GET/POST/PATCH/DELETE /api/note-folders` (`{"path"}`, `{"from","to"}`, `?path=`).
Files: `GET /api/note-files` (`?owner=` for a sharer's), `POST /api/note-files?name=` with the
raw bytes (25 MB max), `GET` / `DELETE /api/note-files/{id}`. Vault: `GET /api/notes-vault/export`
(zip), `POST /api/notes-vault/import` (zip body). A note made with `"kind": "canvas"` holds JSON
Canvas in its body.

AI assistants connected over MCP can use `read_notes` and `write_note` ([how](api.md)).
