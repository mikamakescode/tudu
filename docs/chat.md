# Chat

TUDU has a small chat for the people who have an account on your server.

- **Everyone**: every server has this room, and every account is in it, also ones the admin
  adds later. It can't be deleted or left; mute it instead if it's too chatty.
- **New room**: anyone can make a room, either for everyone or for the people they pick. The
  person who made a room (and any admin) can rename it, change its emoji and who is in it, or
  delete it. Anyone can leave a room that isn't for everyone.
- **Messages**: write and press Enter (Shift+Enter for a new line; on a phone, press Send).
  Your own messages can be edited or deleted (on the web, hover over a message; on Android,
  hold it). Admins can delete anyone's message. A deleted message stays as "Message deleted"
  so the conversation still makes sense. Links can be clicked.
- **Unread**: the Chat tab (web, desktop) or the speech bubble at the top of every page (phone
  and Android app) shows how many messages you haven't read. Opening a room marks it read.
- **Notifications**: on the web, turn on notifications in Settings (the same switch as
  reminders) and new messages arrive as notifications; tapping one opens the room. The Android
  app checks for new messages when it syncs in the background (about every 15 minutes) and
  shows a note per room. **Mute notifications** in a room's menu turns them off for that room.

When an account is deleted, its messages stay in the rooms with its name, so conversations still
read right.

Open rooms ask the server for new messages every few seconds, so there is nothing extra to set
up on the server.

## API

All under `/api/chat`, with the usual login or API key:

| | |
|---|---|
| `GET /people` | everyone with an account (id, user name) |
| `GET /rooms` | your rooms with members, unread count, last message, muted |
| `POST /rooms` | `{name, icon, everyone, member_ids}` |
| `PATCH /rooms/{id}` / `DELETE /rooms/{id}` | change or delete (maker or admin) |
| `POST /rooms/{id}/leave` | leave a room that isn't for everyone |
| `POST /rooms/{id}/read` | `{last_read_id}` and/or `{muted}` |
| `GET /rooms/{id}/messages` | newest 60; `?after=<id>` for new ones, `?before=<id>` for older |
| `GET /rooms/{id}/changes?since=<time>` | messages edited or deleted since then |
| `POST /rooms/{id}/messages` | `{body}` |
| `PATCH` / `DELETE /rooms/{id}/messages/{mid}` | edit or delete a message |
