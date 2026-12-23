# Pigeon Post (chat rooms and boards)

TUDU has a small chat for the people who have an account on your server.
The tab is called **Pigeon Post**. It has two sides: quick **chat rooms** and message **boards**.

- **Everyone**: every server has this room, and every account is in it, also ones the admin
  adds later. It can't be deleted or left; mute it instead if it's too chatty.
- **New room**: anyone can make a room, either for everyone or private (invite only: just the people they pick). The
  person who made a room (and any admin) can rename it, change its emoji and who is in it, or
  delete it. Anyone can leave a room that isn't for everyone.
- **Messages**: write and press Enter (Shift+Enter for a new line; on a phone, press Send).
  Your own messages can be edited or deleted (on the web, hover over a message; on Android,
  hold it). Admins can delete anyone's message. A deleted message stays as "Message deleted"
  so the conversation still makes sense. Links can be clicked.
- **Emoji on their own** are shown bigger, here and in boards: up to three are large, four or
  more are medium. With any text in the message they are the usual size.
- **Reactions**: put an emoji on anyone's message or post, ordinary or one of your own. On a
  computer, point at a message and press ☺; on a phone, tap the message first; in the Android
  app, hold it. Posts on boards have a **React** button. Press an emoji under a message to add
  yours too, or to take it away; **+** shows who reacted. Reactions don't notify anyone or count
  as unread, and they also work in locked topics.
- **Unread**: the Pigeon Post tab (web, desktop) or the pigeon at the top of every page (phone
  and Android app) shows how many messages you haven't read. Opening a room marks it read.
- **Notifications**: on the web, turn on **Notifications** in Settings (TUDU also offers
  it once on each device) and new messages arrive as notifications; tapping one opens the room. The Android
  app checks for new messages when it syncs in the background (about every 15 minutes) and
  shows a note per room. **Mute notifications** in a room's menu turns them off for that room.

## Boards (the forum)

Next to the chat rooms, Chat has **Boards**: message boards for longer talks that people come
back to, like a small forum. Switch between **Chat rooms** and **Boards** at the top of Chat.

- **Boards** are for everyone on the server, or **private (invite only)**: only the people the
  board's maker invites can see it, its topics and posts. Every server has a **General** board
  (always for everyone, can't be deleted). Anyone can make a new board with a name, an emoji and
  a short description.
- **Topics**: on a board, press **New topic**, give it a title and write the first post. The
  board lists its topics with the newest activity first; pinned topics stay at the top.
- **Replies**: a topic reads from the top, oldest post first. Write at the bottom (Ctrl+Enter
  posts on a computer). **Reply** on a post quotes it, so it's clear what you answer; click the
  quote to jump to that post. Your own posts can be edited or deleted.
- **What's new**: topics with posts you haven't read are bold with a "new" count, boards show how
  many topics have news, and a topic opens at the first post you haven't read.
- **Looking after a board**: the person who made a board (and any admin) can rename it, delete
  it, and pin, lock (no new replies), move or delete topics, and remove posts. Whoever started a
  topic can rename it, and delete it while nobody else has answered.
- **Notifications**: you hear about new replies in topics you started or wrote in (the same
  notification switch as chat). **Mute replies** in a topic's menu stops that. A new topic
  doesn't notify everyone. The Chat badge counts these replies too.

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
| `GET /rooms/{id}/changes?since=<time>` | messages edited, deleted or reacted to since then |
| `POST /rooms/{id}/messages` | `{body}` |
| `PATCH` / `DELETE /rooms/{id}/messages/{mid}` | edit or delete a message |
| `PUT /rooms/{id}/messages/{mid}/reactions` | `{emoji, on}`: add your reaction, or take it away with `on: false`. An own emoji is `my:<id>` |

### Boards API

Under `/api/forum`:

| | |
|---|---|
| `GET /boards` | all boards with topic and post counts, topics with news, newest post |
| `POST /boards` | `{name, icon, description, everyone, member_ids}` (private when everyone is false) |
| `PATCH /boards/{id}` / `DELETE /boards/{id}` | change or delete (maker or admin) |
| `POST /boards/{id}/read` | mark every topic on the board read |
| `GET /boards/{id}/topics` | pinned first, then newest activity; unread count per topic |
| `POST /boards/{id}/topics` | `{title, body}` (body is the first post) |
| `GET /topics/{id}` / `PATCH /topics/{id}` / `DELETE /topics/{id}` | `{title, pinned, locked, board_id}` |
| `POST /topics/{id}/read` | `{last_read_id}` and/or `{muted}` |
| `GET /topics/{id}/posts` | first 100 posts; `?after=<id>` for newer, `?before=<id>` for older |
| `GET /topics/{id}/changes?since=<time>` | posts edited, deleted or reacted to since then |
| `POST /topics/{id}/posts` | `{body, reply_to}` (reply_to: a post in the topic to quote) |
| `PATCH` / `DELETE /topics/{id}/posts/{post_id}` | edit your post; delete yours (moderators: any) |
| `PUT /topics/{id}/posts/{post_id}/reactions` | `{emoji, on}`, as in chat rooms |
| `GET /news` | topics you started or wrote in with replies you haven't read |
