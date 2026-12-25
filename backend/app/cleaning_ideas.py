"""Ready-made rooms with common chores: (chore, every so many days). A place to start; all can be changed."""

from .cleaning_models import ChoreFields, RoomIdea

_ROOMS = [
    ("kitchen", "Kitchen", "🍳", [
        ("Wipe the counters and table", 1), ("Take out the bins", 3), ("Wash the floor", 7), ("Clean the sink and tap", 7),
        ("Wipe the stove", 7), ("Clear out the fridge", 14), ("Descale the kettle and coffee maker", 60),
        ("Clean the oven", 90), ("Clean the extractor filter", 90),
    ]),
    ("bathroom", "Bathroom", "🛁", [
        ("Clean the toilet", 7), ("Clean the sink and mirror", 7), ("Change the towels", 7), ("Wash the floor", 7),
        ("Scrub the shower or bath", 14), ("Clean the drain", 30), ("Wash the bath mat", 30),
    ]),
    ("living", "Living room", "🛋️", [
        ("Tidy up", 1), ("Vacuum", 7), ("Dust the surfaces", 14), ("Vacuum the sofa", 30), ("Wash the blankets and covers", 60),
        ("Clean the windows", 90),
    ]),
    ("bedroom", "Bedroom", "🛏️", [
        ("Vacuum", 7), ("Change the bedding", 14), ("Dust the surfaces", 14), ("Vacuum under the bed", 30),
        ("Air the duvets and pillows", 30), ("Sort the wardrobe", 180),
    ]),
    ("kids", "Children's room", "🧸", [
        ("Tidy the toys", 2), ("Vacuum", 7), ("Change the bedding", 14), ("Dust the shelves", 14), ("Sort outgrown clothes", 90),
    ]),
    ("hallway", "Hallway", "🚪", [
        ("Tidy shoes and coats", 3), ("Vacuum and shake the mats", 7), ("Wash the floor", 14), ("Wipe doors and handles", 30),
    ]),
    ("laundry", "Laundry", "🧺", [
        ("Wash clothes", 3), ("Fold and put away", 3), ("Run a hot empty wash", 30), ("Clean the washing machine filter", 60),
    ]),
    ("office", "Office", "💻", [
        ("Clear the desk", 7), ("Vacuum", 7), ("Wipe the screen and keyboard", 14), ("Sort the papers", 30),
    ]),
    ("cats", "Cats", "🐈", [
        ("Scoop the litter box", 1), ("Wash the food and water bowls", 2), ("Change all the litter and wash the box", 14),
        ("Wash the cat beds and blankets", 30),
    ]),
    ("outside", "Outside", "🌿", [
        ("Sweep the doorstep", 14), ("Wash the outdoor bins", 60), ("Clean the garden furniture", 90), ("Clear the gutters", 180),
    ]),
]

IDEAS = [
    RoomIdea(kind=kind, name=name, icon=icon, chores=[ChoreFields(title=title, every_days=days) for title, days in chores])
    for kind, name, icon, chores in _ROOMS
]
