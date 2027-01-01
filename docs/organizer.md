# Marcellus, the home organizer

The **Marcellus** tab (web and Android), named after a tidy octopus, knows where everything in the house is,
helps you work out where it could go, and takes the whole house through a clean-out. It is private to
your account. Switch the tab off in Settings if you don't need it.

## The home

- **Your house, cut open.** The attic sits under the roof, the basement in the ground, and the garage and shed
  stand outside. Tap a room to open it. Tudu goes by the room's name; choose another floor when adding
  or changing the room.
- **Arrange rooms** makes the house look like yours. Hold a room and drag it to its place, also to another
  floor, and drag its corner to change the size, or tap the room
  and type its width (2 to 6) and height (1 to 3). The room on the other side of the wall gives the space.
  Nothing changes before you press Save. A new room goes where there is space, until you move it.
- **Places inside places.** Start with a room (hallway, attic, basement), put a closet in it, a shelf in
  the closet and a box on the shelf, as deep as you like. Each has an icon, a note and pictures.
- **Write things down quickly.** *Drill, tape measure, picture hooks* becomes three things.
- **Where is…** finds things and places by name, by note and by where they are. The Android app keeps a
  copy on the phone, so it also finds things without a connection. Changes need the server.
- **Lent out.** Note who borrowed something; it stays on a list until you clear the name.
- **Deleting a place** never deletes what's in it. It moves up one place, or to *No place yet*.

## What goes in the same box, and where

Things without a place wait under *No place yet*. Press **Sort into boxes** and your own AI server groups
them into boxes and picks a spot for each box from the places you wrote down. It takes into account what
you told Tudu about a place: its size, and whether it is damp, cold in winter, hot in summer, hard to
reach, or out of reach of children and pets.

Nothing moves until you press *Do this*. Before that you can rename a box, leave things out, pick another
spot, or say that the things go straight into a place without a box. The same works for what is already
in a place, to sort a messy closet.

## Storage ideas

Open a place and press **Storage ideas**. Say what it may cost (*With what I have*, *A few cheap things*,
*Bigger changes too*) and what bothers you. Your AI looks at the size, what's in it and, if you like, your newest
picture of it. Keep an idea as a checkbox on the place, or make it a task.

## The overhaul

- **Plan them** spreads the rooms, and the closets and other spots in them, over the coming weeks. Each
  becomes a task on its day, *Go through: Hallway › Closet*. Ticking the task ticks the place, and the
  other way round.
- **Go through it**, on a place, takes you through the things in it: keep, donate, sell or toss. *Help me
  decide* asks your AI for an opinion. You choose.
- What leaves waits in a pile per way out. Tick it once it really is out of the house.
- The bar shows how far you are this year, and how much has left the house. Every new year starts afresh.

Sorting, ideas and *Help me decide* use the AI server set up for Plants ([how](plants.md)). Everything else
works without one.

## API

`GET /api/organizer` returns the whole home: `places`, `things`, `pictures`, `ideas`, how much is `gone` this
year and whether an `ai` is set up. Every change below answers with the same.

- `POST /api/organizer/places`, `PATCH/DELETE /api/organizer/places/{id}` (`name`, `icon`, `note`,
  `parent_id`, `width_cm`, `height_cm`, `depth_cm`, `floor` of a room: `attic`, `upstairs`, `ground`, `basement`, `outside`, and `traits`: `damp`, `cold`, `hot`, `far`, `safe`),
  `PUT /api/organizer/places/{id}/tidied` with `{"done": true | false}`
- `PUT /api/organizer/house` with `rooms`, each with `id`, `floor`, `at_col`, `at_row`, `wide` and `high`: where
  rooms are in the drawing, on floors that are 6 columns wide (a room is 2 to 6 wide and 1 to 3 rows high)
- `POST /api/organizer/things` (`names`, `place_id`, `leaving`), `PATCH/DELETE /api/organizer/things/{id}`
  (`name`, `note`, `place_id`, `lent_to`, `leaving`: `sell`, `give`, `toss` or empty)
- `POST /api/organizer/pack` with `thing_ids` and either `into` (a place) or a new box's `name`, `icon`,
  `note` and `parent_id`
- `POST /api/organizer/gone` (`thing_ids`, `gone`), `POST /api/organizer/plan` (`place_ids`, `start`,
  `every_days`)
- `POST /api/organizer/ideas`, `PATCH/DELETE /api/organizer/ideas/{id}`,
  `POST /api/organizer/places/{id}/pictures` (the picture itself), `GET/PATCH/DELETE /api/organizer/pictures/{id}`
- Asking the AI, which saves nothing: `POST /api/organizer/sort`, `/decide` and `/suggest`

Assistants connected through [MCP](api.md) can use `find_things` ("where is the drill?") and `put_thing`.
