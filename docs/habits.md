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
