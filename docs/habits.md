# Habits, stars and trophies

Habits are the other half of the **Goals** tab (web and Android): *Goals | Habits* at the top.
They also show on **Today**, where they are ticked. With the Goals tab switched off, habits are
hidden too.

- **A family list.** You are on it from the start. *+ Someone in the family* adds others by name
  and emoji; they don't need an account. The list and its habits belong to your account only.
- **Target and bad-day floor.** Each habit has a target ("15 minutes") and, if you like, the
  least that still counts on a bad day ("One page"). Both count as showing up.
- **On days or times a week.** Every day, chosen weekdays, or a number of times a week on any day.
  "3 times a week" leaves Today once it has been done three times that week.
- **With a Start button**, for meditation and other things that take a while; see below.
- **A reminder** at a time you choose, on the days it is planned, unless it is done already. The
  Android app sets its own alarm; browsers with notifications switched on get it from the server.
- **24 of 30 days**, not a streak: how often you showed up, out of the planned days in the last 30.
  A missed day takes one away, nothing starts over. *Take a break* pauses a habit, and those days
  don't count.
- **Statistics.** Open a habit for the last five weeks, each month and each weekday. Tap a day to
  tick it afterwards.
- **Stars.** Each ticked day puts a star in that person's jar; unticking takes it out again. Tap
  the jar for what went in and out. Deleting a habit keeps its stars.
- **Chores too.** Ticking a chore in [Cleaning](cleaning.md) puts its stars in your own jar.
- **Rewards.** Agree on something and its price, such as 20 stars for choosing the Friday film.
  With enough stars, *Use 20 stars* spends them. The reward stays, to be earned again.
- **Trophies.** Each reward claimed puts a trophy on that person's shelf, with its month. Give it
  a name of its own ("Cat Keeper"), or it gets the reward's. The shelf shows here and on the
  trophy shelf in Goals. *Undo* in the jar's list hands a reward back: the stars return and the
  trophy goes.

## Meditation, and other timed habits

*+ Habit*, then *Fill in a meditation*, or switch on *With a Start button* for any habit.

- **Start** opens a quiet page with the time left and a circle that breathes about six times a
  minute. A soft bell rings at the start and the end.
- **Steps**, if you like, such as 2 minutes of breathing, 5 of body scan and 3 of silence, with a
  bell between them. The habit then takes as long as its steps do together.
- **Or a guided recording:** a link to open from the quiet page. No bells ring through it.
- **It ticks itself.** The whole time counts as the target. Stopping early counts as a bad day once
  you have reached the minutes you set for one; before that nothing is ticked.
- **Close the page** and the time runs on; the button on Today shows what is left.

On Android the bells also ring with the phone locked, which needs notifications to be allowed for
TUDU. They follow the alarm volume, so they ring on a silent phone too. In a browser the page keeps
the screen on while it is open, because a phone that locks itself silences web pages.

## Without a connection

On Android, habits can be ticked without a connection; the ticks are sent when there is one.
Adding, changing and claiming need the server.

## API

`GET /api/habits` returns the whole family (people with their stars, habits, rewards, trophies),
and so does every change below.

`POST /api/family`, `PATCH/DELETE /api/family/{id}`, `GET /api/family/{id}/stars`,
`POST /api/habits`, `PATCH/DELETE /api/habits/{id}`, `GET /api/habits/{id}/stats`,
`PUT /api/habits/{id}/days/{YYYY-MM-DD}` with `{"level": "target" | "floor" | null}`,
`POST /api/rewards`, `PATCH/DELETE /api/rewards/{id}`, `POST /api/rewards/{id}/claim`,
`POST /api/trophies/{id}/undo`.

A timed habit has `minutes` (the sum of its `steps`, a list of `{"name", "minutes"}`, if it has
any), `floor_minutes` and `link`. `remind_at` is `"HH:MM"` by the clock of `remind_tz`, such as
`"Europe/Copenhagen"`.
