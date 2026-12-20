# Goals

The **Goals** tab (web and Android, the trophy) holds the bigger things you're working towards.

- **Steps to tick off**: a goal's steps are ordinary tasks. Give a step a day and it shows up in
  Today, Week and the Calendar like any task; tick it there and the goal moves on. Any task can
  become a step from the task editor ("A step towards"). Steps stay out of the Inbox.
- **Count a project's tasks**: link a project and its tasks count as steps too.
- **A number to reach**: for goals such as "Read 24 books" or "Save 10 000 kr". Add amounts as
  you go (on the day they happened); the list keeps what was added and when.
- **Target date**: shows as a flag on that day in Today, Week and the Calendar.
- **Achieved**: puts the goal on the trophy shelf. When every step is ticked off, or the number
  is reached, TUDU asks if you want to call it achieved. **Set aside** hides a goal without
  deleting it.
- **Delete** removes the goal and its steps, or keeps the steps as ordinary tasks.

Each goal has an emoji, chosen from the same picker as projects.

## Project emoji

Projects can have an emoji instead of the coloured dot: on the web, the button left of
*New project name* or *Add emoji* on a project page; on Android, *Rename, emoji or colour* in a
project's menu. The picker has every emoji in Emojipedia's groups (Smileys & Emotion, People &
Body, Animals & Nature, Food & Drink, Activities, Travel & Places, Objects, Symbols, Flags),
up to Unicode Emoji 18, with search. Emoji the device's font can't draw yet are left out.
The list comes from [emojibase-data](https://github.com/milesj/emojibase) 18.0 (MIT).

## Plant care for an earlier day

Watered on Tuesday but forgot to tick it off? Press **+** on a day in the Calendar (or **New…**)
and choose **Plant care**: pick what was done, the day, and the plants. If that care is on the
calendar, it's ticked off and the next one counts on from the day you picked. Older notes only
go in the plant's log.

## API

`GET/POST /api/goals`, `GET/PATCH/DELETE /api/goals/{id}` (`?keep_steps=true` on delete),
`GET/POST /api/goals/{id}/entries`, `DELETE /api/goals/{id}/entries/{entry}`. Tasks take
`goal_id`; projects take `icon`; `POST /api/plants/{id}/log` takes `day`.
