"""Ready-made rooms with common chores: (chore, every so many days). A place to start; all can be changed."""

from .cleaning_models import ChoreFields, RoomIdea
from .i18n import N_

_ROOMS = [
    ("kitchen", N_("Kitchen"), "🍳", [
        (N_("Wipe the counters and table"), 1), (N_("Take out the bins"), 3), (N_("Wash the floor"), 7), (N_("Clean the sink and tap"), 7),
        (N_("Wipe the stove"), 7), (N_("Clear out the fridge"), 14), (N_("Descale the kettle and coffee maker"), 60),
        (N_("Clean the oven"), 90), (N_("Clean the extractor filter"), 90),
    ]),
    ("bathroom", N_("Bathroom"), "🛁", [
        (N_("Clean the toilet"), 7), (N_("Clean the sink and mirror"), 7), (N_("Change the towels"), 7), (N_("Wash the floor"), 7),
        (N_("Scrub the shower or bath"), 14), (N_("Clean the drain"), 30), (N_("Wash the bath mat"), 30),
    ]),
    ("living", N_("Living room"), "🛋️", [
        (N_("Tidy up"), 1), (N_("Vacuum"), 7), (N_("Dust the surfaces"), 14), (N_("Vacuum the sofa"), 30), (N_("Wash the blankets and covers"), 60),
        (N_("Clean the windows"), 90),
    ]),
    ("bedroom", N_("Bedroom"), "🛏️", [
        (N_("Vacuum"), 7), (N_("Change the bedding"), 14), (N_("Dust the surfaces"), 14), (N_("Vacuum under the bed"), 30),
        (N_("Air the duvets and pillows"), 30), (N_("Sort the wardrobe"), 180),
    ]),
    ("kids", N_("Children's room"), "🧸", [
        (N_("Tidy the toys"), 2), (N_("Vacuum"), 7), (N_("Change the bedding"), 14), (N_("Dust the shelves"), 14), (N_("Sort outgrown clothes"), 90),
    ]),
    ("hallway", N_("Hallway"), "🚪", [
        (N_("Tidy shoes and coats"), 3), (N_("Vacuum and shake the mats"), 7), (N_("Wash the floor"), 14), (N_("Wipe doors and handles"), 30),
    ]),
    ("laundry", N_("Laundry"), "🧺", [
        (N_("Wash clothes"), 3), (N_("Fold and put away"), 3), (N_("Run a hot empty wash"), 30), (N_("Clean the washing machine filter"), 60),
    ]),
    ("office", N_("Office"), "💻", [
        (N_("Clear the desk"), 7), (N_("Vacuum"), 7), (N_("Wipe the screen and keyboard"), 14), (N_("Sort the papers"), 30),
    ]),
    ("cats", N_("Cats"), "🐈", [
        (N_("Scoop the litter box"), 1), (N_("Wash the food and water bowls"), 2), (N_("Change all the litter and wash the box"), 14),
        (N_("Wash the cat beds and blankets"), 30),
    ]),
    ("outside", N_("Outside"), "🌿", [
        (N_("Sweep the doorstep"), 14), (N_("Wash the outdoor bins"), 60), (N_("Clean the garden furniture"), 90), (N_("Clear the gutters"), 180),
    ]),
]

IDEAS = [
    RoomIdea(kind=kind, name=name, icon=icon, chores=[ChoreFields(title=title, every_days=days) for title, days in chores])
    for kind, name, icon, chores in _ROOMS
]
