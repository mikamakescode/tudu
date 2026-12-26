"""The plans and packing lists that come with TUDU, for the Gather tab.

A plan's tasks count in days from the first day of the event: -14 is two weeks before.
"""

M = 30  # a month, near enough

PLANS: dict[str, dict] = {
    "birthday": {
        "name": "Birthday", "icon": "🎂", "kind": "party",
        "parts": ["todo", "lists", "guests", "invite", "supplies", "budget", "menu", "programme", "notes"],
        "plan": [
            (-42, "Set the budget and the number of guests"), (-42, "Find a place, or decide on home"), (-35, "Write the guest list"),
            (-28, "Send the invitations"), (-21, "Plan food and drinks"), (-14, "Order the cake"), (-14, "Get decorations"),
            (-10, "Chase the last answers"), (-7, "Final headcount"), (-7, "Make a playlist"), (-3, "Shop for food and drinks"),
            (-1, "Tidy up and decorate"), (0, "Pick up the cake"), (3, "Say thank you for the presents"),
        ],
        "moments": [("Guests arrive", "start", 0), ("Food", "start", 60), ("Cake and singing", "start", 120)],
    },
    "dinner": {
        "name": "Dinner party", "icon": "🍽️", "kind": "dinner",
        "parts": ["todo", "lists", "guests", "invite", "supplies", "menu", "notes"],
        "plan": [
            (-14, "Invite the guests"), (-10, "Ask about allergies"), (-7, "Plan the menu"), (-4, "Check plates, glasses and chairs"),
            (-2, "Shop for food and wine"), (-1, "Make what can be made ahead"), (0, "Set the table"), (0, "Chill the drinks"),
        ],
    },
    "wedding": {
        "name": "Wedding", "icon": "💍", "kind": "celebration",
        "parts": ["todo", "lists", "guests", "invite", "supplies", "budget", "menu", "programme", "notes"],
        "plan": [
            (-12 * M, "Agree on the budget"), (-12 * M, "Write the first guest list"), (-12 * M, "Book the venue"), (-11 * M, "Book the ceremony"),
            (-10 * M, "Book a photographer"), (-9 * M, "Book the caterer"), (-9 * M, "Book music"), (-8 * M, "Choose the witnesses and ask them"),
            (-8 * M, "Send a save-the-date"), (-7 * M, "Find the outfits"), (-6 * M, "Order the rings"), (-5 * M, "Book the wedding night and the trip"),
            (-4 * M, "Sort out the paperwork"), (-3 * M, "Send the invitations"), (-3 * M, "Order flowers"), (-3 * M, "Order the cake"),
            (-2 * M, "Choose the menu with the caterer"), (-6 * 7, "Book hair and make-up"), (-6 * 7, "Outfit fitting"), (-28, "Chase the last answers"),
            (-21, "Make the seating plan"), (-14, "Give the caterer the final headcount"), (-14, "Write the day's programme and share it"),
            (-14, "Write the speech"), (-7, "Confirm times with everyone you booked"), (-7, "Pay what is left"), (-1, "Pack for the wedding night"),
            (-1, "Bring decorations to the venue"), (7, "Return what was borrowed or hired"), (21, "Send thank-you cards"),
        ],
        "costs": ["Venue", "Food and drinks", "Photographer", "Music", "Outfits", "Rings", "Flowers", "Cake"],
        "moments": [("Ceremony", "start", 0), ("Congratulations and photos", "start", 45), ("Dinner", "start", 180), ("Cake", "start", 360), ("First dance", "start", 420)],
    },
    "bigday": {
        "name": "Confirmation or christening", "icon": "🕊️", "kind": "celebration",
        "parts": ["todo", "lists", "guests", "invite", "supplies", "budget", "menu", "programme", "notes"],
        "plan": [
            (-10 * M, "Book the place"), (-9 * M, "Agree on the budget"), (-6 * M, "Book the caterer or a cook"), (-4 * M, "Write the guest list"),
            (-3 * M, "Find the outfit"), (-2 * M, "Send the invitations"), (-6 * 7, "Plan the menu"), (-28, "Order the cake"), (-28, "Write a speech or a song"),
            (-21, "Chase the last answers"), (-14, "Give the final headcount"), (-14, "Get decorations"), (-7, "Make the seating plan"), (-7, "Confirm times with everyone you booked"),
            (-1, "Set the tables and decorate"), (14, "Send thank-you cards"),
        ],
        "costs": ["Place", "Food and drinks", "Cake", "Outfit", "Decorations"],
        "moments": [("Ceremony", "start", 0), ("Lunch or dinner", "start", 120), ("Speeches and songs", "start", 180), ("Coffee and cake", "start", 270)],
    },
    "holiday": {
        "name": "Christmas or another holiday", "icon": "🎄", "kind": "celebration",
        "parts": ["todo", "lists", "guests", "invite", "supplies", "budget", "menu", "programme", "notes"],
        "plan": [
            (-42, "Agree on who hosts and who comes"), (-35, "Set a budget for presents and food"), (-28, "Make the present list"), (-21, "Buy the presents"),
            (-21, "Plan the menu and share out the dishes"), (-14, "Order the meat or fish"), (-10, "Decorate"), (-7, "Wrap the presents"),
            (-7, "Buy drinks and what keeps"), (-2, "Shop for fresh food"), (-1, "Cook what can be made ahead"), (0, "Set the table"),
        ],
    },
    "trip": {
        "name": "Holiday trip", "icon": "🧳", "kind": "trip",
        "parts": ["todo", "lists", "trip", "programme", "packing", "budget", "split", "notes"],
        "plan": [
            (-4 * M, "Decide where to go and what it may cost"), (-3 * M, "Check passports and visas"), (-3 * M, "Book travel"), (-3 * M, "Book somewhere to stay"),
            (-2 * M, "Sort out travel insurance"), (-6 * 7, "Check vaccinations and medicine"), (-28, "Plan what to see"), (-21, "Find someone to look after the home and the pets"),
            (-14, "Book tables and tickets"), (-7, "Check in on travel times and bookings"), (-3, "Wash clothes for the trip"), (-1, "Pack"),
            (-1, "Check in online"), (0, "Water the plants, empty the fridge, lock up"),
        ],
        "costs": ["Travel", "Stay", "Food", "Things to do"],
        "packing": "holiday",
    },
    "weekend": {
        "name": "Weekend away", "icon": "🏕️", "kind": "trip",
        "parts": ["todo", "lists", "trip", "programme", "packing", "budget", "split", "notes"],
        "plan": [
            (-42, "Agree on the weekend"), (-35, "Book somewhere to stay"), (-28, "Sort out who drives, or the tickets"), (-10, "Share out the food and the cooking"),
            (-7, "Look at the weather and plan something for rain too"), (-1, "Pack"),
        ],
        "costs": ["Travel", "Stay", "Food"],
        "packing": "weekend",
    },
    "meetup": {
        "name": "Get-together", "icon": "☕", "kind": "meetup",
        "parts": ["todo", "lists", "guests", "invite", "supplies", "notes"],
        "plan": [(-21, "Agree on a day"), (-14, "Choose a place"), (-14, "Tell everyone"), (-1, "Remind everyone")],
    },
    "blank": {
        "name": "Something else", "icon": "✨", "kind": "other",
        "parts": ["todo", "lists", "guests", "supplies", "programme", "notes"],
        "plan": [],
    },
}

_BASICS = ["Phone and charger", "Wallet and cards", "Keys", "Underwear and socks", "Nightwear", "Toothbrush and toothpaste", "Toiletries", "Medicine"]

PACKING: dict[str, dict] = {
    "weekend": {"name": "Weekend", "icon": "🎒", "items": [*_BASICS, "A change of clothes", "Something warm", "Rain jacket", "Good shoes"]},
    "holiday": {"name": "Beach holiday", "icon": "🏖️", "items": [
        *_BASICS, "Passport or ID", "Tickets and bookings", "Travel insurance card", "Summer clothes", "Something for the evening", "Swimwear", "Towel",
        "Sun cream", "Sunglasses", "Sun hat", "Sandals", "Water bottle", "Plug adapter", "Something to read"]},
    "city": {"name": "City break", "icon": "🏙️", "items": [
        *_BASICS, "Passport or ID", "Tickets and bookings", "Clothes for each day", "Comfortable shoes", "Small day bag", "Umbrella", "Power bank", "Plug adapter"]},
    "camping": {"name": "Camping", "icon": "⛺", "items": [
        *_BASICS, "Tent, pegs and mallet", "Sleeping bag", "Sleeping mat", "Pillow", "Torch and batteries", "Stove and fuel", "Pots, plates and cutlery", "Matches or lighter",
        "Cool box", "Water container", "First aid kit", "Insect repellent", "Rain clothes", "Warm jumper", "Rubbish bags", "Folding chairs"]},
    "winter": {"name": "Ski and winter", "icon": "⛷️", "items": [
        *_BASICS, "Passport or ID", "Tickets and bookings", "Thermal underwear", "Ski jacket and trousers", "Gloves", "Hat and scarf", "Warm socks", "Goggles or sunglasses",
        "Sun cream and lip balm", "Helmet", "Winter boots", "Swimwear"]},
}
