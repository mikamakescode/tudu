# Calendar

Your appointments live in your Nextcloud calendar. TUDU reads and writes them there directly
(it never keeps a copy), so they stay the same in Nextcloud, on your phone's calendar app and in TUDU.
Everything TUDU adds to an appointment is stored as standard calendar data (repeat rules, reminders,
status, colour, tags, links), so other calendar apps keep it and mostly understand it.

## Views

- **Day**: a timeline with the current-time line. Drag an appointment to move it, drag its bottom edge to
  change its length (on a phone: hold it first). Click an empty time to add one there. Each move can be undone.
- **Week**, **Month**, **Year** and **Agenda** (7 days up to a year). Week numbers and the first day of the
  week are in Settings → Weeks and working hours, together with your working hours (shaded in Day view, and
  used for "Find a free time").
- **Search** finds appointments six months back and ahead. **Filter** by tag, status or guest.
- **Select several** to move, re-tag, change status or delete many at once.
- Week and Agenda show **Where the time goes**: hours per calendar and per tag.

## Adding an appointment

- **Type it** at the top of the editor: "Lunch with Bo tomorrow 12:30 at Café Noir",
  "Dentist next Tuesday 2-3pm remind me 1h before", "Yoga every Monday 18:00 for 90 min #health".
  **Fill in** puts it in the form. The 🎙️ button lets you say it (where the browser supports it: Chrome,
  Edge, Safari).
- **✨** finds appointments in pasted text, an email, a booking confirmation or a picture, using your own AI
  server (see below). An `.ics` invitation is read directly, without the AI.
- **Start from a plan**: a saved appointment or a sequence (see Plans).
- The editor shows the basics first; **Repeat**, **Reminders**, **Checklist**, **Travel time**,
  **Links and files**, **Colour, tags and status**, **Guests** and **Calendar, project and time zone** open
  when you need them. It warns about clashes and suggests free times.

## Repeats and changes

Repeat daily, weekly (on chosen days), monthly (same date, the 2nd Tuesday, the last Friday) or yearly,
every N, until a date or for a number of times. When you change or delete a repeating appointment, choose
**this one**, **this and the following** or **all**, on the web and in the app. Moving a repeat to another day
moves the others by as much ("every Tuesday" becomes "every Wednesday"). Repeats you changed on their own
earlier get the new change too, and keep the rest of what is special about them. Deleted appointments go to **Recently deleted**
(Settings → Calendar) for 30 days, and Undo brings one back straight away.

## Reminders and notifications

Each appointment can have several reminders: a plain reminder, **time to get ready**, and **time to leave**
(which counts the travel time). With notifications turned on in Settings → Notifications, TUDU sends
them as notifications with **Snooze 10 min** and **Dismiss**. You can also get a **morning agenda** and a
**week ahead** message on Mondays. Reminders set in Nextcloud or another calendar app arrive too.

## Checklists, tasks and projects

- An appointment's **checklist** is made of ordinary tasks (with a day, e.g. "2 days before"), so they show in
  Today and Week too, and the appointment shows how many are done.
- A task's menu has **Turn into → Appointment** or **Project**. **Save for later** turns an appointment back
  into an undated task under Someday, at the bottom of Today.
- Projects can have a **deadline**, and tasks can be **milestones**; both show in Today, Week and the Calendar.
- Tasks can repeat **N times a week** on any days; the next one is spread over what's left of the week.

## Plans

Settings → Plans keeps reusable appointments and sequences, e.g. "Holiday: check passport 7 days before,
pack the day before, leave at 9:00 on the day". Pick a plan in the editor, pick the day, and every step lands
on its own day. **Save as plan** in the editor saves the appointment you're looking at.

## Your calendars

Settings → Calendar lists your own calendars: add, rename, recolour, delete, **export** one as an `.ics` file
or **import** an `.ics` file into one. Show or hide calendars with the chips at the top of the Calendar.

## AI (optional)

Reading appointments from text and pictures uses the same self-hosted AI as Plants
(`TUDU_AI_URL`, `TUDU_AI_MODEL`, see [plants.md](plants.md#connect-your-own-ai)). Without it, everything
else works, including typing appointments in plain words and reading `.ics` invitations.

# Sharing, subscriptions and invitations

## Add a task or an appointment to a day

Press **+** on a day in the Calendar (or **New…** at the top) and pick **Task** or **Appointment**.
A task gets that day as its date, and an optional time. Week view now lists the day's tasks under its
appointments. On Android, the **+** next to the picked day does the same, and the "Add a task" line under
the day adds a task straight away.

## Invite people

In the appointment editor, type an email address under **Guests** and press **Invite** (or Enter).
When you save, TUDU writes the guests into the appointment in your Nextcloud calendar, and **Nextcloud
sends the invitation emails**. Guests' answers (going, not going, maybe) show next to their names.

For this to work:

- Your Nextcloud account needs an email address: *Personal settings → Personal info → Email*.
- Nextcloud must be able to send email: *Administration settings → Basic settings → Email server*.

Invitations someone else sent you show their guest list, but only the sender can change it.

People with an account on your TUDU don't need an email address: see the next section.

## Invite people on your TUDU

Open an appointment (or make a new one) and tap people under **Guests → In TUDU** (**Guests in Tudu** on
Android). When you save, it shows in their own calendar. They see all of that appointment, also when it is
private, but nothing else in your calendar, and they can't change it. A repeating appointment is shared
with all its repeats.

They answer **Going**, **Maybe** or **Not going**, at the top of their Calendar or in the appointment, and
you see the answers under Guests. **Take it off my calendar** counts as not going. Browsers with
notifications turned on get a message about invitations and answers straight away; the Android app looks
for them about every 15 minutes.

The people you invite don't need a calendar of their own.

## Share your calendars with other people on your TUDU

Press **Share** in the Calendar (also in **Settings → Calendar → Share your calendars** on the web) and tap
the people who may see each calendar. They see it in their TUDU calendar (web and Android), read only. Tap
a person again to stop sharing. They can also **Remove** it themselves, in Settings on the web. Private
appointments show to them as "Busy", unless they are invited.

This works even if the other person has no Nextcloud of their own. Calendars someone shared with you
inside Nextcloud show up by themselves too, as part of your own calendars.

## Subscribe to a calendar address

In **Settings → Calendar → Subscribed calendars**, paste an ICS or webcal address, for example someone's
public Nextcloud calendar link, a Google Calendar "secret address in iCal format", or a holidays calendar.
TUDU reads it every ten minutes. It is read only. Calendars you subscribed to in Nextcloud show up by
themselves.
