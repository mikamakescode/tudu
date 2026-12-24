# Cleaning

The **Cleaning** tab (web and Android, the pail) holds your chores, room by room. Due chores also
show on **Today**, where they can be ticked. The schedule belongs to your account only. Switch the
tab off in Settings and it leaves Today too.

- **Rooms to start from.** Kitchen, bathroom, cats and more come with common chores. Take away what
  you don't need and change how often. *Something else* starts an empty room.
- **Each chore has its own rhythm**, from every day to every two years, and counts from when it was
  **last done**. Three weeks late is still one chore, and doing it early starts the count over.
- **Spread out.** The chores a new room starts with get their first day on the emptiest days within
  their own rhythm, so they don't all land on today.
- **How fresh a room is.** The bar is full just after cleaning and runs down as the chores come due.
  Green is fresh, gold has something to do today, red has something late.
- **Not today** (on Today) moves a chore to tomorrow. Open a chore in the tab to pick another day.
  After that it follows its rhythm again.
- **Forgot to tick it?** Open the chore and pick the day. Tap a day there to take it away.
- **Stars.** A tick puts the chore's stars (1 unless you change it, 0 to 5) in your own jar, the one
  from [Habits](habits.md), where they are spent on rewards. Unticking takes them out again.
  Deleting a chore or a room keeps the stars it earned.

On Android, chores can be ticked without a connection; the ticks are sent when there is one.
Adding, changing and *Not today* need the server.

## API

`GET /api/cleaning` returns all rooms with their chores (`due`, and `done`: the latest days) and the
stars in your jar, and so does every change below.

`GET /api/cleaning/ideas` (the ready-made rooms), `POST /api/cleaning/rooms` (with `chores` to start
with), `PATCH/DELETE /api/cleaning/rooms/{id}`, `POST /api/cleaning/chores`,
`PATCH/DELETE /api/cleaning/chores/{id}` (`due` moves the next time),
`PUT /api/cleaning/chores/{id}/days/{YYYY-MM-DD}` with `{"done": true | false}`.
