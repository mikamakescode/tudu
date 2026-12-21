# Notes

Notes are pages you write in TUDU, on the web and in the Android app. They are **private to
you** until you share one.

- **Writing**: tap or click anywhere on a note to write there. The text is Markdown, shown as
  you type with the marks faded and headings picked out: `## ` makes a heading, `- [ ] ` a
  checklist item, `- ` a bullet, `> ` a quote, `**bold**`, `==highlight==`. Lists carry on when
  you press Enter, and Enter on an empty item ends the list. The buttons above the text do the
  same if you'd rather not type the marks.
- **Reading**: a note opens as a tidy page. Tick checklist boxes straight on the page.
  **+ task** next to a checklist item (or the **+ task** button while writing) adds that line
  to your tasks: the Inbox, or the note's project if it has one.
- **Links and tags**: `[[Another note]]` links to that note (or makes it, if it doesn't exist
  yet), and a note shows which notes link to it under **Linked from**. `#word` is a tag: click
  one to see every note with it.
- **Filing**: give a note an emoji, pin it to the top, put it in a notebook, or attach it to a
  project (it then shows on the project's page, on the web). Search finds words in titles and
  text.
- **Sharing**: **Share** lets you pick, for each person on your TUDU, *Not shared*, *Can read*
  or *Can write*. People who can write see each other's words within a few seconds. If two
  people change a note at the same time, both changes are kept: changes to different lines are
  merged, and when both changed the same lines, both versions are kept one under the other, so
  nothing anyone wrote is lost. Only the owner can share, file or delete a note; someone it's
  shared with can take it off their own list.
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
| `PATCH /api/notes/{id}` | Change it. Send `base_version` (the `version` you started from) with `title`/`body` so others' changes are merged in, not overwritten |
| `DELETE /api/notes/{id}` | To the trash (owner; `?forever=true` deletes it), or off your list (others) |
| `POST /api/notes/{id}/restore` | Back from the trash |
| `PUT /api/notes/{id}/shares` | Who it's shared with: `[{"user_id": 2, "can_edit": true}]` |
| `GET /api/notes/{id}/history` | Earlier versions, newest first |

AI assistants connected over MCP can use `read_notes` and `write_note` ([how](api.md)).
