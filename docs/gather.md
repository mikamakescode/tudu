# Gather

The **Gather** tab (web and Android, the birthday cake) is for planning events: parties, dinners,
trips, celebrations. An ordinary appointment still belongs in the Calendar.

- **Plan something**: give it a name and pick a kind. Each kind suggests a short list of things to
  do, which you can change before you start. The day can wait until you know it.
- **To do**: ordinary tasks. Give one a day and it shows up in Today, Week and the Calendar with
  the event's name on it. On the web, any task can be added from the task editor ("To do for").
- **Guests**: note who is coming, how many they are (a family of four is one line, × 4), and
  allergies or other notes. The heading counts heads. Tudu doesn't send the invitations; the list
  is for keeping track of the answers.
- **To get and bring**: food, drinks, decorations. Note who brings it and what it costs; with a
  budget set, a bar shows how much is spent.
- **Programme**: what happens when. A trip of several days gets a heading for each day. Moving the
  event to another date moves the programme with it.
- **Notes**: anything else.

The event is flagged on its days in Today, Week and the Calendar on the web, and in Today on
Android. It isn't written to your Nextcloud calendar. **Cancel this plan** keeps everything but
takes the flags away. Events that are over move to "past or cancelled".

On the web, paste several lines into the guest or shopping line to add them all. Each person's
plans are private to their account.

## API

`GET/POST /api/gatherings`, `GET/PATCH/DELETE /api/gatherings/{id}` (`?keep_tasks=true` on delete).
`POST /api/gatherings/{id}/{guests|supplies|moments}` and `PATCH/DELETE .../{part id}`; each answers
with the whole gathering. Tasks take `gathering_id`.

## Renaming the tab

The name is in two places: the `gather` line in `frontend/src/lib/tabs.svelte.ts`, and the `Gather` entry
of `Tab` in `android/.../MainActivity.kt` (give it a title there, as SHTF has).
