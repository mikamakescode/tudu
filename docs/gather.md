# Gather

The **Gather** tab (web and Android, the birthday cake) is for planning events: parties, dinners,
trips, celebrations. An ordinary appointment still belongs in the Calendar.

- **What are you planning?** With your own AI server (`TUDU_AI_URL`, the same one Plants uses), a new
  event starts with that question. The helper asks a few more, one at a time and with answers to
  tap, and then drafts the whole plan. Untick what you don't want, tell it what to change, or put
  the day and place right yourself. Nothing is saved until you press **Start planning**.
- **Fill it in myself** (or **Plan something**, without an AI server): pick a plan to start from (birthday, dinner party, wedding, holiday trip...)
  or your own template. Each brings tasks with a distance to the day ("3 weeks before"), so they get
  their dates once the event has one, and move along when it moves. Change them before you start.
- **What it has**: every event has its own switches for the parts below. Switching one off hides
  it for that event; what you wrote is kept.
- **To do**: ordinary tasks. Give one a day and it shows up in Today, Week and the Calendar with
  the event's name on it. On the web, any task can be added from the task editor ("To do for").
- **Checklists**: as many lists of your own as you like, such as "The morning of" or "Questions for
  the venue". A line can have a time, a length, a name and a note. Type `Put chairs out 10:00 20m`
  to fill in the time and the length at once.
- **Guests**: who is coming, how many they are (a family of four is one line, × 4), and what they
  don't eat. The heading counts heads.
- **Invitation**: makes a link to a page your guests open without an account. They answer, say how
  many they are, tick allergies, pick something to bring and leave a message; it lands in the guest
  list, and you get a notification. No date yet? Add a few days and let them vote. Each guest can
  also have a link of their own that already knows their name. Guests only see the invitation, never
  the rest of your plan. To let people outside your home open it, see [guest-site.md](guest-site.md).
- **Menu**: dishes, with a warning for guests who can't eat them, a cooking plan counted back from
  when you serve, and the ingredients to the shopping list in one tap.
- **To get and bring**: the shopping list, and who brings what.
- **Programme**: what happens when, how long it takes and who sees to it, to tick off as you go.
  Move something and it keeps its length. **Running late?** moves a line and everything after it
  that isn't done. On the web, **The whole day** puts programme, tasks, checklists and cooking in
  one list by the clock (for events of one day). Moving the event moves the programme with it.
- **Travel and places**: turns the programme into a day-by-day trip with flights, places to stay,
  booking numbers and links, and a list of ideas to put on a day later.
- **Packing list**: start from a ready-made list, and save your own for the next trip.
- **Budget and bookings**: estimate and actual price, deposits, contacts. A "pay by" day makes a
  task with a reminder.
- **Split the costs**: who shares, who paid, and who owes whom.
- **Notes**: anything else.

**Need a hand?** on an event's page is the helper again. Ask what you are forgetting, whether the timing
holds, or for a menu everyone can eat. It answers, and suggests lines to add, change or remove; you
tick the ones to use, and can undo them in one go. It never suggests removing a task, and leaves
alone what is done, what guests offered to bring and what has a booking number. The AI server gets
the plan with the guests' names, diets and your notes about them, but no phone numbers, booking
numbers, links, or messages from guests. The conversation isn't stored on the server.

The AI can miss what a dish contains, so Tudu also reads the ingredients of the dishes it suggests (in
English and Danish) and adds what it recognises. It doesn't know every ingredient: check allergies yourself.

Under **What it has** (on Android, some of it in the ⋮ menu) you can also **plan it together** with
others on your Tudu, who then see and change the plan and can be given tasks, and **save it as a
template** without the guests and prices.

The event is flagged on its days in Today, Week and the Calendar on the web, and in Today on
Android. It isn't an appointment in your calendar, so other calendar apps don't show it. **Cancel this plan** keeps everything but
takes the flags away. Events that are over move to "past or cancelled".

On the web, paste several lines into the guest or shopping line to add them all. Each person's
plans are private to their account, unless they let others plan along. On Android, tasks work offline;
the other parts can be read offline, but changing them needs a connection. Android looks for new
answers from guests about every 15 minutes.

## API

`GET/POST /api/gatherings`, `GET/PATCH/DELETE /api/gatherings/{id}` (`?keep_tasks=true` on delete).
`POST /api/gatherings/{id}/{guests|supplies|moments|lists|checks|costs|dishes|packing|dates}` and
`PATCH/DELETE .../{part id}`; each answers with the whole gathering. `GET /api/gatherings/templates`
lists the plans and packing lists; the other actions (`link`, `members`, `shopping`, `packing/use`,
`dates/{id}/pick`...) are in `backend/app/gather_routes.py`. Tasks take `gathering_id`, and
`gathering_days` for their distance to the first day.

`GET /api/gather-helper` says whether there is an AI server; `POST` asks it and saves nothing. It
answers with proposals. Send the ones to use to `POST /api/gatherings/{id}/apply`, which answers with
the gathering and with the proposals that undo them, or as `proposals` when making a gathering.

## Renaming the tab

The name is in two places: the `gather` line in `frontend/src/lib/tabs.svelte.ts`, and the `Gather` entry
of `Tab` in `android/.../MainActivity.kt` (give it a title there, as SHTF has).
