# The helper in Today

For a day that slides, or when you want to put a few things down quickly. On today's page, on the web and in the
Android app, *Help me with today* opens it. It only suggests: you see each change first, untick what you don't want, and
*Undo* takes back all of it at once.

**Three quick moves**, which work without an AI:

- **Running late.** Everything with a time that is left today moves 15 minutes, 30 minutes, 1 hour or 2 hours. The order
  stays, nothing lands on top of an appointment, and what would end after midnight goes to tomorrow.
- **Fit in what's left.** What you missed, what is late and what has no time yet gets a time in the free parts of the day,
  between now and 22:00. What has a time still to come stays put. What doesn't fit goes to tomorrow. Something without a
  length counts as half an hour.
- **Rest to tomorrow.** Everything still open, chores too.

**In your own words**, through your own AI server (`TUDU_AI_URL`, the same one as for plants and Gather):

- "Milk, call the bank tomorrow at 10 and remind me 10 minutes before, gym on Friday"
- "The meeting ran over, push everything after three by 45 minutes"
- "Plan the cleaning. Nothing before 9, but laundry at 8:50, then the dishes at 9, then the rest. What doesn't fit goes to tomorrow"
- "I only have an hour left. What can wait?"
- "The laundry is done, and the bike can wait until someday"

When something lands on top of an appointment or another task, or moves further than you asked to get past an
appointment, the suggestion says so. Answer it to change what it suggests: "make the gym Saturday".

It can't change appointments or delete anything. The task whose timer is running stays where it is. A reminder moves along
with its task. *Undo* doesn't untick a task that repeats, because its next one has already been made.

The AI gets your open tasks for the coming week and Someday, chores, the names of your projects, and the times and titles
of your appointments. No notes, no other people's tasks, and none of the projects that show their tasks only on their own page. It says
what should happen; the times are worked out by TUDU (`backend/app/day_plan.py`), because small models are bad at sums.
The conversation isn't kept.

## API

- `GET /api/day-helper`: `{"ready": true}` when there is an AI server.
- `POST /api/day-helper`: `now` (`"HH:MM"`, the person's own clock), `busy` (appointments: `title`, `day`, `start`, `end`), and either
  `quick` (`"later"` with `minutes`, `"fit"` or `"tomorrow"`) or `messages` (`[{"me": true, "text": "..."}]`). Answers with `say` and
  `proposals`. Nothing is saved: the app carries out what was kept through `/api/tasks` and `/api/cleaning`.
