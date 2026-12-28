# Workouts

The **Workouts** tab (web and Android) holds your routines, the week they are planned on, and what
you did. Workouts due on a day also show on **Today**. Everything here belongs to one account;
nobody else sees it.

- **Routines.** Something you do again and again: strength, a run, a swim, VR, yoga, a YouTube
  class, the rebounder or something else. Each kind asks for what suits it: exercises with sets for
  strength, distance for running and swimming, a link to the video for classes. Put a routine on
  weekdays, or leave it without a fixed day and use *Do it now*.
- **On the day.** Open the workout and tick off the sets. Weights and repetitions are filled in from
  last time, and last time is written above them. A run or a swim takes a time and a distance, and
  shows the pace. *Done* with no set ticked counts them all as they stand.
- **Missed one?** For six days it is offered on Today and in the tab: do it today, move it to a day,
  or skip it. It goes by itself once the same routine comes round again. Starting on a missed
  workout puts it on today; *Another day* changes that.
- **Something extra** writes down a workout that wasn't planned.
- **Progress.** The best set of each exercise over time, and each kind of workout week by week. The
  same exercise name in two routines is the same exercise.
- **The rebounder** routine starts out with an easy ten-minute session: low jumps, a gentle bounce
  first and last. It follows
  [Healthline's advice for beginners](https://www.healthline.com/health/exercise-fitness/rebounding).
- **Suggest a plan** asks your own AI server (`TUDU_AI_URL`, the same one as for plants) for a week
  of routines, from the kinds, days and minutes you choose, your own words, and the last four weeks
  of workouts. If you like, also say what it is for, your level in each kind, how hard it may be,
  what equipment you have and what to go easy on (knees, back, shoulders, wrists, or low impact
  only). Your levels, equipment and what to go easy on are remembered for next time, in your
  account only. *Swap this one* asks for another idea in place of a single suggestion, of the same
  kind and on the same days. Nothing is added until you choose which ones to keep. For classes it
  gives a YouTube search, as models make up addresses of videos.

On Android, workouts can be opened and written without a connection; they are sent when there is
one. Changing routines, progress and suggestions need the server.

## API

`GET /api/workouts` returns the routines, the plan from four weeks back to four weeks ahead, the
workouts written in that time, and the last two times for each exercise and routine. So does every
change below.

`POST /api/workouts/routines` (a list), `PUT/DELETE /api/workouts/routines/{id}`,
`PUT/DELETE /api/workouts/log/{uid}`, `GET /api/workouts/progress`, `POST /api/workouts/suggest`,
`POST /api/workouts/suggest/swap`.

The uid of a planned workout is `{routine id}-{planned day}`, such as `3-2026-12-24`; for an extra
one the app makes its own. `PUT` sends the whole workout, so sending it twice changes nothing.
