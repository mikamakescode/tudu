"""The plans and packing lists that come with TUDU, for the Gather tab.

A plan's tasks count in days from the first day of the event: -14 is two weeks before.
"""
from .i18n import N_

M = 30  # a month, near enough

PLANS: dict[str, dict] = {
    "birthday": {
        "name": N_("Birthday"), "icon": "🎂", "kind": "party",
        "parts": ["todo", "lists", "guests", "invite", "supplies", "budget", "menu", "programme", "notes"],
        "plan": [
            (-42, N_("Set the budget and the number of guests")), (-42, N_("Find a place, or decide on home")), (-35, N_("Write the guest list")),
            (-28, N_("Send the invitations")), (-21, N_("Plan food and drinks")), (-14, N_("Order the cake")), (-14, N_("Get decorations")),
            (-10, N_("Chase the last answers")), (-7, N_("Final headcount")), (-7, N_("Make a playlist")), (-3, N_("Shop for food and drinks")),
            (-1, N_("Tidy up and decorate")), (0, N_("Pick up the cake")), (3, N_("Say thank you for the presents")),
        ],
        "moments": [(N_("Guests arrive"), "start", 0), (N_("Food"), "start", 60), (N_("Cake and singing"), "start", 120)],
    },
    "dinner": {
        "name": N_("Dinner party"), "icon": "🍽️", "kind": "dinner",
        "parts": ["todo", "lists", "guests", "invite", "supplies", "menu", "notes"],
        "plan": [
            (-14, N_("Invite the guests")), (-10, N_("Ask about allergies")), (-7, N_("Plan the menu")), (-4, N_("Check plates, glasses and chairs")),
            (-2, N_("Shop for food and wine")), (-1, N_("Make what can be made ahead")), (0, N_("Set the table")), (0, N_("Chill the drinks")),
        ],
    },
    "wedding": {
        "name": N_("Wedding"), "icon": "💍", "kind": "celebration",
        "parts": ["todo", "lists", "guests", "invite", "supplies", "budget", "menu", "programme", "notes"],
        "plan": [
            (-12 * M, N_("Agree on the budget")), (-12 * M, N_("Write the first guest list")), (-12 * M, N_("Book the venue")), (-11 * M, N_("Book the ceremony")),
            (-10 * M, N_("Book a photographer")), (-9 * M, N_("Book the caterer")), (-9 * M, N_("Book music")), (-8 * M, N_("Choose the witnesses and ask them")),
            (-8 * M, N_("Send a save-the-date")), (-7 * M, N_("Find the outfits")), (-6 * M, N_("Order the rings")), (-5 * M, N_("Book the wedding night and the trip")),
            (-4 * M, N_("Sort out the paperwork")), (-3 * M, N_("Send the invitations")), (-3 * M, N_("Order flowers")), (-3 * M, N_("Order the cake")),
            (-2 * M, N_("Choose the menu with the caterer")), (-6 * 7, N_("Book hair and make-up")), (-6 * 7, N_("Outfit fitting")), (-28, N_("Chase the last answers")),
            (-21, N_("Make the seating plan")), (-14, N_("Give the caterer the final headcount")), (-14, N_("Write the day's programme and share it")),
            (-14, N_("Write the speech")), (-7, N_("Confirm times with everyone you booked")), (-7, N_("Pay what is left")), (-1, N_("Pack for the wedding night")),
            (-1, N_("Bring decorations to the venue")), (7, N_("Return what was borrowed or hired")), (21, N_("Send thank-you cards")),
        ],
        "costs": [N_("Venue"), N_("Food and drinks"), N_("Photographer"), N_("Music"), N_("Outfits"), N_("Rings"), N_("Flowers"), N_("Cake")],
        "moments": [(N_("Ceremony"), "start", 0), (N_("Congratulations and photos"), "start", 45), (N_("Dinner"), "start", 180), (N_("Cake"), "start", 360), (N_("First dance"), "start", 420)],
    },
    "bigday": {
        "name": N_("Confirmation or christening"), "icon": "🕊️", "kind": "celebration",
        "parts": ["todo", "lists", "guests", "invite", "supplies", "budget", "menu", "programme", "notes"],
        "plan": [
            (-10 * M, N_("Book the place")), (-9 * M, N_("Agree on the budget")), (-6 * M, N_("Book the caterer or a cook")), (-4 * M, N_("Write the guest list")),
            (-3 * M, N_("Find the outfit")), (-2 * M, N_("Send the invitations")), (-6 * 7, N_("Plan the menu")), (-28, N_("Order the cake")), (-28, N_("Write a speech or a song")),
            (-21, N_("Chase the last answers")), (-14, N_("Give the final headcount")), (-14, N_("Get decorations")), (-7, N_("Make the seating plan")), (-7, N_("Confirm times with everyone you booked")),
            (-1, N_("Set the tables and decorate")), (14, N_("Send thank-you cards")),
        ],
        "costs": [N_("Place"), N_("Food and drinks"), N_("Cake"), N_("Outfit"), N_("Decorations")],
        "moments": [(N_("Ceremony"), "start", 0), (N_("Lunch or dinner"), "start", 120), (N_("Speeches and songs"), "start", 180), (N_("Coffee and cake"), "start", 270)],
    },
    "holiday": {
        "name": N_("Christmas or another holiday"), "icon": "🎄", "kind": "celebration",
        "parts": ["todo", "lists", "guests", "invite", "supplies", "budget", "menu", "programme", "notes"],
        "plan": [
            (-42, N_("Agree on who hosts and who comes")), (-35, N_("Set a budget for presents and food")), (-28, N_("Make the present list")), (-21, N_("Buy the presents")),
            (-21, N_("Plan the menu and share out the dishes")), (-14, N_("Order the meat or fish")), (-10, N_("Decorate")), (-7, N_("Wrap the presents")),
            (-7, N_("Buy drinks and what keeps")), (-2, N_("Shop for fresh food")), (-1, N_("Cook what can be made ahead")), (0, N_("Set the table")),
        ],
    },
    "trip": {
        "name": N_("Holiday trip"), "icon": "🧳", "kind": "trip",
        "parts": ["todo", "lists", "trip", "programme", "packing", "budget", "split", "notes"],
        "plan": [
            (-4 * M, N_("Decide where to go and what it may cost")), (-3 * M, N_("Check passports and visas")), (-3 * M, N_("Book travel")), (-3 * M, N_("Book somewhere to stay")),
            (-2 * M, N_("Sort out travel insurance")), (-6 * 7, N_("Check vaccinations and medicine")), (-28, N_("Plan what to see")), (-21, N_("Find someone to look after the home and the pets")),
            (-14, N_("Book tables and tickets")), (-7, N_("Check in on travel times and bookings")), (-3, N_("Wash clothes for the trip")), (-1, N_("Pack")),
            (-1, N_("Check in online")), (0, N_("Water the plants, empty the fridge, lock up")),
        ],
        "costs": [N_("Travel"), N_("Stay"), N_("Food"), N_("Things to do")],
        "packing": "holiday",
    },
    "weekend": {
        "name": N_("Weekend away"), "icon": "🏕️", "kind": "trip",
        "parts": ["todo", "lists", "trip", "programme", "packing", "budget", "split", "notes"],
        "plan": [
            (-42, N_("Agree on the weekend")), (-35, N_("Book somewhere to stay")), (-28, N_("Sort out who drives, or the tickets")), (-10, N_("Share out the food and the cooking")),
            (-7, N_("Look at the weather and plan something for rain too")), (-1, N_("Pack")),
        ],
        "costs": [N_("Travel"), N_("Stay"), N_("Food")],
        "packing": "weekend",
    },
    "meetup": {
        "name": N_("Get-together"), "icon": "☕", "kind": "meetup",
        "parts": ["todo", "lists", "guests", "invite", "supplies", "notes"],
        "plan": [(-21, N_("Agree on a day")), (-14, N_("Choose a place")), (-14, N_("Tell everyone")), (-1, N_("Remind everyone"))],
    },
    "blank": {
        "name": N_("Something else"), "icon": "✨", "kind": "other",
        "parts": ["todo", "lists", "guests", "supplies", "programme", "notes"],
        "plan": [],
    },
}

_BASICS = [N_("Phone and charger"), N_("Wallet and cards"), N_("Keys"), N_("Underwear and socks"), N_("Nightwear"), N_("Toothbrush and toothpaste"), N_("Toiletries"), N_("Medicine")]

PACKING: dict[str, dict] = {
    "weekend": {"name": N_("Weekend"), "icon": "🎒", "items": [*_BASICS, N_("A change of clothes"), N_("Something warm"), N_("Rain jacket"), N_("Good shoes")]},
    "holiday": {"name": N_("Beach holiday"), "icon": "🏖️", "items": [
        *_BASICS, N_("Passport or ID"), N_("Tickets and bookings"), N_("Travel insurance card"), N_("Summer clothes"), N_("Something for the evening"), N_("Swimwear"), N_("Towel"),
        N_("Sun cream"), N_("Sunglasses"), N_("Sun hat"), N_("Sandals"), N_("Water bottle"), N_("Plug adapter"), N_("Something to read")]},
    "city": {"name": N_("City break"), "icon": "🏙️", "items": [
        *_BASICS, N_("Passport or ID"), N_("Tickets and bookings"), N_("Clothes for each day"), N_("Comfortable shoes"), N_("Small day bag"), N_("Umbrella"), N_("Power bank"), N_("Plug adapter")]},
    "camping": {"name": N_("Camping"), "icon": "⛺", "items": [
        *_BASICS, N_("Tent, pegs and mallet"), N_("Sleeping bag"), N_("Sleeping mat"), N_("Pillow"), N_("Torch and batteries"), N_("Stove and fuel"), N_("Pots, plates and cutlery"), N_("Matches or lighter"),
        N_("Cool box"), N_("Water container"), N_("First aid kit"), N_("Insect repellent"), N_("Rain clothes"), N_("Warm jumper"), N_("Rubbish bags"), N_("Folding chairs")]},
    "winter": {"name": N_("Ski and winter"), "icon": "⛷️", "items": [
        *_BASICS, N_("Passport or ID"), N_("Tickets and bookings"), N_("Thermal underwear"), N_("Ski jacket and trousers"), N_("Gloves"), N_("Hat and scarf"), N_("Warm socks"), N_("Goggles or sunglasses"),
        N_("Sun cream and lip balm"), N_("Helmet"), N_("Winter boots"), N_("Swimwear")]},
}
