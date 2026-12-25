# Evening close

A guided look back at the day, in about two minutes. From 19:00, **Today** shows a card that opens it, on the web and
in the Android app. On Android a note also reminds you at that time, unless the day is already closed.

1. **Look back.** What you ticked off and where you've been. Tick the chores, habits and workouts you forgot, and say how
   the day was. The mood goes on the day's page in the Journal.
2. **Left over.** Every task still open, late ones too. Tick it after all, or give it tomorrow, another day or Someday.
   *Move all to tomorrow* does the whole list. Moves can be undone. Tasks that repeat, plant care and SHTF reminders
   have no Someday, because they need a date.
3. **Tomorrow.** Appointments, tasks, dinner, chores and workouts. Give tasks a rough time to see if it all fits.

*Close the day* ends it, and *Close and write in the Journal* opens the day's page. A day closed on one device is closed
on all of them. Nothing is moved unless you move it.

- **After midnight** it is still the evening of the day before, until four in the morning.
- **Too much for one day?** When a day's tasks take longer than a full day (6 hours unless you change it), Today and the
  evening close say so. Tasks without a time and appointments aren't counted.
- **Settings > Evening close** has the time, the size of a full day, and a way to turn the card off or open the evening
  close at any hour. The note is switched on or off on the phone itself.
- On Android a day can be closed without a connection. It is sent when there is one.

## API

`GET /api/me/evening` returns `evening_from` (`"HH:MM"`, or `""` for never), `full_day_min` and `closed_day`, the last
day that was closed. `PATCH` changes any of them. An older `closed_day` than the one kept is ignored.
