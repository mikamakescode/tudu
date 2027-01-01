# Cleaning

The **Cleaning** tab (web and Android, the pail) holds your chores, room by room. Due chores also
show on **Today**, with the same checkboxes as tasks. The schedule is yours alone
unless you share a room or a chore. Switch the tab off in Settings and it leaves Today too.

- **Rooms to start from.** Kitchen, bathroom, cats and more come with common chores. Take away what
  you don't need and change how often. *Something else* starts an empty room.
- **Each chore has its own rhythm**, from every day to every two years, and counts from when it was
  **last done**. Three weeks late is still one chore, and doing it early starts the count over.
- **Spread out.** The chores a new room starts with get their first day on the emptiest days within
  their own rhythm, so they don't all land on today.
- **How fresh a room is.** The bar is full just after cleaning and runs down as the chores come due.
  Green is fresh, gold has something to do today, red has something late.
- **Move it to any day.** The little calendar beside a chore, in the tab and on the page of any day,
  moves its coming time: tomorrow, the weekend, next week or a day you pick, whether it's late, due
  today or not due for weeks. **Not today** (on Today) is the short way to tomorrow. After that it
  follows its rhythm again.
- **A time, just this once.** The clock button beside a chore in Today (or the chore itself in the tab)
  sets a time of day and how long it takes, for the coming time only. *Not today* takes them along to
  tomorrow. Once the chore is done they're gone, and the rhythm never changes. The length counts in
  the day's planned time.
- **Done early?** Ticking a chore on the page of a day to come marks it as done today.
- **Forgot to tick it?** Open the chore and pick the day. Tap a day there to take it away.
- **Stars.** A tick puts the chore's stars (1 unless you change it, 0 to 5) in your own jar, the one
  from [Habits](habits.md), where they are spent on rewards. Unticking takes them out again.
  Deleting a chore or a room keeps the stars it earned.

## Sharing

Nothing is shared until you choose to, and only with people who have an account on your Tudu.

- **A room**: press *Share* under it and pick who. They share all its chores, also those you add later.
- **A single chore**: open it and pick who. They don't see the rest of the room.
- Shared chores show in their own Cleaning tab and Today. They get a notification, if they have those on.
- **Done by one is done for everyone**, and the stars go to whoever did it. Tudu shows who that was.
  Only they, or the owner, can take the tick away.
- They can tick, move a chore's next time and give it a time (*Not today* counts for everyone). Only the owner can
  change, add, delete and share.
- Either side can stop. Stars already earned stay.

On Android, chores can be ticked without a connection; the ticks are sent when there is one.
Adding, changing and moving need the server.

## API

`GET /api/cleaning` returns all rooms with their chores (`due`, and `done`: the latest days) and the
stars in your jar, and so does every change below.

`GET /api/cleaning/ideas` (the ready-made rooms), `POST /api/cleaning/rooms` (with `chores` to start
with), `PATCH/DELETE /api/cleaning/rooms/{id}`, `POST /api/cleaning/chores`,
`PATCH/DELETE /api/cleaning/chores/{id}` (`due` moves the next time; `time`, as HH:MM, and
`minutes` are for the coming time only, null takes them away),
`PUT /api/cleaning/chores/{id}/days/{YYYY-MM-DD}` with `{"done": true | false}`.

Sharing: `PUT /api/cleaning/rooms/{id}/people` and `PUT /api/cleaning/chores/{id}/people` with
`{"user_ids": [2, 3]}` (everyone it is shared with; empty stops it), and
`DELETE /api/cleaning/rooms/{id}/people/me` to leave someone else's room. A room shared with you has
`owner` set, and `done_by` on a chore names who did it on the days that wasn't you.
