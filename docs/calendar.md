# Calendar

Your appointments live in TUDU, on your own server. Everyone with an account has a calendar from the start,
and can make more. TUDU is also a CalDAV server, so the calendar app on your phone or computer can show and
change the same appointments (see [Phones and other calendar apps](#phones-and-other-calendar-apps)).
If you'd rather keep them in Nextcloud, or are coming from there, see [Nextcloud](#nextcloud).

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

The Android app has **Day**, **Month** and **Agenda** in its Calendar, and Week as a tab of its own. In Day, swipe
for the day before or after, tap an empty time to add, and hold an appointment to drag it (or its bottom edge).
Search, filter and selecting several are on the web only.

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
- **In the Android app** you fill in the form yourself. It has an icon, repeats, reminders, colour, tags, status,
  priority, travel time, a meeting link and a web page. Attached files, checklists, projects, time zones, plans and
  free times are on the web; whatever an appointment has of those stays when you change it on the phone.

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
them as notifications in the browser with **Snooze 10 min** and **Dismiss**. You can also get a **morning agenda** and a
**week ahead** message on Mondays. Reminders set in another calendar app arrive too.

The Android app sets the same reminders in the phone itself, so they ring without a connection too, with **In 10 min**
to snooze. Appointments without reminders of their own use **Remind me before appointments** in the app's Settings.
It picks up changes made elsewhere about every 15 minutes, and knows about the coming five weeks or so.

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

## Phones and other calendar apps

In **Settings → Calendar → Phones and other calendar apps**, give the phone or program a name and press
**Make a password**. TUDU shows the address, your user name and a password to type into it. The password is shown
once, opens your calendars and nothing else, and **Disconnect** cuts that one app off.

- **The TUDU app** needs none of this: it shows your calendars as soon as you're logged in.
- **Android**: [DAVx⁵](https://www.davx5.com/) brings your calendars into any calendar app on the phone. Add an
  account, choose "Login with URL and user name", and tick the calendars.
- **iPhone, iPad**: Settings → Apps → Calendar → Calendar Accounts → Add Account → Other → Add CalDAV Account.
- **Mac**: Calendar → Add Account → Other CalDAV Account → Manual.
- **Thunderbird**: New Calendar → On the Network.
- **Home Assistant**: the CalDAV integration.

The address is your TUDU address followed by `/dav/`. Apps also find it from the server's name alone. The app has
to be able to reach that address: if TUDU only works at home, so does this.

You also see the calendars other people here share with you, and the appointments they invited you to. You can
change those in a calendar whose owner lets you; the rest is read only, and private appointments show as "Busy".
A reminder your phone adds to an appointment in someone else's calendar isn't kept. Something deleted in another app goes to TUDU's
**Recently deleted** too. Tasks aren't sent to calendar apps, only appointments.

A reverse proxy in front of TUDU must let through the methods CalDAV uses (`PROPFIND`, `REPORT` and so on).
Traefik, Caddy and nginx do by default.

## Nextcloud

**Moving from Nextcloud**: in **Settings → Calendar**, connect your Nextcloud calendar if it isn't already (with
an app password from Nextcloud's *Personal settings → Security*), press **Choose calendars**, tick the ones you
want and press **Copy to Tudu**. From then on TUDU uses its own copy.

- Nothing changes in Nextcloud: the calendars there stay as they were.
- Calendars keep their names and colours. Sharing and invitations made in TUDU, and Recently deleted, come along.
- Sharing made inside Nextcloud doesn't: share the calendar again in TUDU.
- **Bring over what's new** (under *Nextcloud*) copies appointments added in Nextcloud since. It doesn't touch
  what is already in TUDU. **Use Nextcloud again** goes back; both keep what they have.

**Staying with Nextcloud** works as before: TUDU reads and writes the appointments there and keeps no copy. Phones
then connect to Nextcloud, not to TUDU. For the first account, the login can also be in `.env`
(`TUDU_CALDAV_URL`, `TUDU_CALDAV_USER`, `TUDU_CALDAV_PASSWORD`, `TUDU_CALDAV_CALENDARS`).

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
When you save, the guests get an email with the appointment. They also hear about changes and cancellations.

With a [guest site](guest-site.md), the email has a link to a page where the guest taps **I'm coming**,
**Maybe** or **I can't come**, without an account. The answer shows next to their name under **Guests**, and in
your calendar apps too, and browsers with notifications turned on get a message. Each guest has a link of their
own, which shows the appointment's title, time, place and notes, but not who else is invited. It works until 30
days after the appointment, and stops at once when you take the guest off the list or delete the appointment.
An answer to a repeating appointment is for all its repeats.

Without an email account to send from, or to use another app: open the saved appointment on the web and press
**Copy link** next to a guest, and send it yourself.

Gmail, Outlook and Apple Mail also show buttons of their own to answer. Those send you an email instead, and
don't show in TUDU.

TUDU needs an email account to send from. Put it in `.env`, next to `docker-compose.yml`, and start TUDU again:

```
TUDU_SMTP_HOST=smtp.example.com
TUDU_SMTP_PORT=587
TUDU_SMTP_USER=you@example.com
TUDU_SMTP_PASSWORD=the-password
TUDU_SMTP_FROM=you@example.com
```

Many providers (Gmail for one) want an app password here instead of your normal one. Then fill in your own address
in **Settings → Calendar → Inviting people by email** and press **Send me a test**. Appointments added in another
calendar app don't send emails from TUDU.

If your calendars are still in Nextcloud, Nextcloud sends the emails, and the answers show next to the guests'
names. It needs your email address (*Personal settings → Personal info*) and an email server (*Administration
settings → Basic settings*).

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
the people who may see each calendar. They see it in their TUDU calendar (web and Android). For each person,
choose what they can do:

- **only look** (what everyone starts with), or
- **also add and change**: they can add, change and delete appointments in it, on the web, in the Android app
  and in the calendar app on their phone.

It stays your calendar. Only you can invite people to its appointments, set their reminders, make them
private, or rename, delete and share the calendar. Private appointments show to the others as "Busy" (unless
they are invited), and they can't change those. What they delete goes in your bin, so you can put it back.

Tap a person again to stop sharing. They can also **Remove** the calendar themselves, in Settings on the web.
An appointment can't be moved between your own calendars and someone else's; open it and press **Duplicate**.

## Subscribe to a calendar address

In **Settings → Calendar → Subscribed calendars**, paste an ICS or webcal address, for example a
school's or club's calendar, a Google Calendar "secret address in iCal format", or a holidays calendar.
TUDU reads it every ten minutes. It is read only.
