# TUDU

TUDU is a calm, paper-planner style to-do app for planning your days, weeks, tasks and projects.

It runs as a self-hosted web app you can open in any browser, with a native Android app that syncs with it.

## Features
- Today view as your daily page, with a Done section for finished tasks, and Someday at the bottom for the ones without a date
- Switch off the tabs you don't use, in Settings
- Week view with drag-and-drop planning
- Your own calendars, kept in TUDU and open to any calendar app over CalDAV (or on top of Nextcloud, if you prefer; copying from there takes one button): Day (drag to move), Week, Month, Year and Agenda views; repeats, several reminders sent as notifications, travel time, checklists, tags, colours, time zones; type, say or paste an appointment; plans for things you do often; invite people by email or right in TUDU, share calendars and subscribe to calendar addresses ([how](docs/calendar.md))
- Projects to group related tasks, each with its own emoji if you like, and a choice of where its tasks show up (Today, Week and Calendar; Someday too; or only in the project). A project page also holds its date and time, notes, ideas, a materials list to tick off, and pictures
- Goals with steps or a number to reach, and a trophy shelf for the ones you've achieved ([how](docs/goals.md))
- Habits for the whole family, with a target and a bad-day floor, stars, rewards and trophies ([how](docs/habits.md))
- Meditation as a habit: a quiet timer with bells, steps and a reminder ([how](docs/habits.md#meditation-and-other-timed-habits))
- Workouts: strength, running, yoga, classes and more on the days you pick, with last time's weights beside each set, progress, and plans suggested by your own AI ([how](docs/workouts.md))
- Kitchen: tonight's dinner in Today and one shopping list, both from [PantryNanny](https://github.com/icewall905/pantrynanny); parties, projects and SHTF can put things on the list too ([how](docs/kitchen.md))
- Cleaning: chores by room, each with its own rhythm counted from when you last did it, with ready-made chores to start from; due ones show up in Today and earn stars ([how](docs/cleaning.md))
- Marcellus, the home organizer: where everything in the house is, what goes in the same box and where that box goes, storage ideas from your own AI, and a clean-out of the whole house with what to donate, sell or toss ([how](docs/organizer.md))
- A helper in Today for when the day slides: running late, fit in what's left, or say it in your own words to your own AI; it suggests, you pick ([how](docs/day-helper.md))
- Evening close: a two-minute look back that ticks what you forgot, moves unfinished tasks and shows what tomorrow holds, with a word when a day gets too full ([how](docs/evening.md))
- Gather: plan parties, dinners and trips from templates that date themselves: invitations guests answer without an account, menu and cooking plan, budget and bookings, trips, packing lists and splitting the costs, each switched on or off per event ([how](docs/gather.md))
- Wishes: wish lists you share with a link or with others on your TUDU; people reserve a gift, without needing an account, and you never find out what ([how](docs/wishes.md))
- Notes: private Markdown pages with checklists you tick on the page, [[links]] between notes, #tags, notebooks and a + task button; share one to read or to write in together, with both people's changes kept ([how](docs/notes.md))
- Chat: an Everyone room for all the people on your TUDU, plus rooms for the people you pick ([how](docs/chat.md))
- Recurring tasks, quick add and a built-in timer
- Themes: Light, Dark or Auto (follows your device), Botanical, Analogue (an old diary), Black (all black with grey), Steampunk (black with brass), Moonstone (midnight blue with silver), Stargazer (a starry night with a full moon and blossom), Goose, Cat and Christmas (a garland and a small companion in the corner, light or dark like your device), Hummingbird (summer flowers on deep teal with two hummingbirds), Spring (an embroidered border of flowers and small animals on black linen), Summer (a stained-glass border with poppies, daisies, a swallow, a dragonfly and a frog), Beach (a mosaic of sea glass and pebbles with beach roses, a tern, a crab and a starfish), Fall (a medieval manuscript border with a hedgehog knight, a giant snail, a fox and an owl), Snow (a garland of glass leaves and silver twigs, with a stoat and a sparrow), Winter Village (a snowy village in cut paper at dusk), Cozy Winter (a knitted border with cocoa, books and candles on a blanket), Winter Greenhouse (an old greenhouse with string lights, an orange tree and an armchair), Gingerbread (a gingerbread town with icing and sugar windows), Under the Snow (a mouse and a hedgehog in their burrows under a snowy forest floor), Blue Porcelain (white porcelain painted in cobalt blue and gold, always light) and New Year's Eve (fireworks and golden glitter), plus your own highlighter colour
- Multiple users: the admin adds accounts, and each person's data is kept separate
- Android app with Today, calendar and Projects widgets and a morning summary
- Plants: add a plant with a photo, get Best and Good enough care plans from your own AI, and its watering and care land on your calendar, grouped into watering rounds (forgot to tick one off? note it later from the calendar's +), plus plant ideas that suit your rooms and pets ([how](docs/plants.md))
- SHTF: the Danish authorities' crisis preparedness checklist, with reminders for best-before dates ([how](docs/prepare.md))
- English, Danish, Spanish, Italian and Japanese, with an Oops button that always leads back to English ([how](docs/languages.md))
- Automatic backups every night, each one checked, with a command to put one back ([how](docs/backup.md))
- API keys and an MCP endpoint, so an AI assistant or a script can use your TUDU ([how](docs/api.md))

## Getting the Android app
Install it with Obtainium using this repository's GitHub releases.

## Self-hosting
TUDU runs with Docker Compose (FastAPI + SQLite backend, Svelte frontend).

## License
GPL-3.0
