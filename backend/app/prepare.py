"""The home preparedness checklist and guide.

Everything here comes from the Danish authorities' pamphlet "Forberedt på kriser – For dig og
fællesskabet" (Styrelsen for Samfundssikkerhed, 2026, ISBN 978-87-85665-01-0), translated into
English. Nothing is added: each line notes the pamphlet page it comes from. More at kriseinformation.dk.

Quantities are per person for the three days the authorities recommend a household can manage on
its own; the apps multiply them by the number of people in the household.
"""

from typing import Any

from .i18n import N_

SOURCE = {
    "title": "Forberedt på kriser – For dig og fællesskabet",
    "publisher": "Styrelsen for Samfundssikkerhed",
    "year": 2026,
    "isbn": "978-87-85665-01-0",
    "links": [
        {"title": N_("kriseinformation.dk – the authorities' crisis information"), "url": "https://www.kriseinformation.dk"},
        {"title": "borger.dk – Forberedt på kriser", "url": "https://www.borger.dk/politi-retsvaesen-forsvar/Forsvar-og-beredskab/forberedt-paa-kriser"},
    ],
}

INTRO = N_(
    "The authorities recommend that you and your household can manage on your own for three days (72 hours). "
    "Use the checklist to see what you already have and what you're missing. You don't need to buy everything "
    "at once: start with the most important."
)


def _i(key: str, title: str, detail: str = "", per_person: float | None = None, unit: str = "",
       hint: str = "", page: int = 4) -> dict[str, Any]:
    return {"key": key, "title": title, "detail": detail, "per_person": per_person, "unit": unit,
            "hint": hint, "page": page}


# Sections in checklist order. "pets" only shows for households with pets.
SECTIONS: list[dict[str, Any]] = [
    {
        "key": "water", "title": N_("Drinking water"), "icon": "💧",
        "intro": N_("You should have 3 litres of water per person per day. Remember water for pets too."),
        "items": [
            _i("water", N_("Drinking water"), N_(
                "3 litres per person per day (9 litres per person). Tap water keeps for several months in a closed "
                "bottle or container. Store bought bottled water cool and dark, follow its best-before date and "
                "replace it as you go. Only use containers approved for food."
            ), per_person=9, unit="L", page=6),
        ],
    },
    {
        "key": "food", "title": N_("Food"), "icon": "🥫",
        "intro": N_(
            "Choose food that keeps outside the fridge or freezer, is easy to prepare or can be eaten without "
            "cooking, and suits your family's needs, allergies and diets. Chocolate, biscuits or other things you "
            "like can be part of it too. Store it dry, dark and cool; use from it as you go and fill up again so "
            "nothing gets too old."
        ),
        "items": [
            _i("food", N_("Food for three days"), N_(
                "Keeps outside the fridge or freezer, and is easy to prepare or can be eaten without cooking."
            ), page=6),
            _i("cooking", N_("A way to cook without power or mains gas"), N_(
                "For example a camping stove (stormkøkken) or an outdoor grill. Never use a grill, camping stove or "
                "anything else that gives off smoke or carbon monoxide indoors, or in fully or partly closed rooms: "
                "it can cause serious smoke or carbon monoxide poisoning."
            ), page=7),
        ],
    },
    {
        "key": "foodlist", "title": N_("Suggested food for three days"), "icon": "🥣",
        "intro": N_(
            "The Danish Veterinary and Food Administration's (Fødevarestyrelsen) suggestion for one person for "
            "three days. The amounts here are for your whole household."
        ),
        "items": [
            _i("crispbread", N_("Crispbread"), per_person=500, unit="g", hint=N_("about 2 packs per person"), page=7),
            _i("tinned-fish", N_("Tinned ready-to-eat meat and fish"), N_("Such as mackerel in tomato."),
               per_person=300, unit="g", hint=N_("about 3 tins of fish per person"), page=7),
            _i("tinned-pulses", N_("Tinned ready-to-eat pulses"), N_("Such as chickpeas and kidney beans."),
               per_person=300, unit="g", hint=N_("1–2 tins per person"), page=7),
            _i("tinned-veg", N_("Tinned ready-to-eat vegetables"), N_("Such as tomatoes and other vegetables."),
               per_person=1500, unit="g", hint=N_("3–4 tins per person"), page=7),
            _i("pasta", N_("Pasta or couscous"), per_person=500, unit="g", hint=N_("about 1 pack per person"), page=7),
            _i("oats", N_("Oats or other grains (gryn)"), per_person=500, unit="g", hint=N_("½ pack of oats per person"), page=7),
            _i("nuts", N_("Nuts or peanut butter"), per_person=100, unit="g", hint=N_("a small bag per person"), page=7),
            _i("oil", N_("Vegetable oil or pesto"), page=7),
            _i("sweet", N_("A little dried fruit, jam or honey"), N_("Such as raisins."), page=7),
            _i("milk", N_("Milk powder, long-life milk or plant drink (optional)"), page=7),
        ],
    },
    {
        "key": "medicine", "title": N_("Medicine, iodine tablets and first aid"), "icon": "💊",
        "intro": N_("Have medicine, a first aid kit and care products for three days. Medicine you take regularly: for seven days."),
        "items": [
            _i("medicine", N_("Medicine"), N_("If it's medicine you take regularly, have enough for seven days."), page=8),
            _i("care", N_("Necessary care products"), page=4),
            _i("firstaid", N_("First aid kit"), N_(
                "It could hold plasters, over-the-counter painkillers, compresses and other dressings, a "
                "thermometer, and things to clean and disinfect wounds. If you have a car, keep a first aid kit "
                "in the car too."
            ), page=8),
            _i("iodine", N_("Iodine tablets"), N_(
                "For people under 40, and for pregnant and breastfeeding women. Medicinal iodine tablets are sold "
                "over the counter at pharmacies. In a nuclear accident, follow the authorities' instructions: the "
                "most important advice is to stay indoors."
            ), page=8),
        ],
    },
    {
        "key": "hygiene", "title": N_("Hygiene and toilet"), "icon": "🧻",
        "intro": N_("Have extra of the hygiene products your household needs."),
        "items": [
            _i("toiletpaper", N_("Toilet paper"), page=4),
            _i("sanitiser", N_("Hand sanitiser"), page=4),
            _i("wipes", N_("Wet wipes"), page=4),
            _i("sanitary", N_("Nappies, pads, tampons and other hygiene products you need"), page=4),
            _i("bags", N_("Strong rubbish bags for faeces"), N_("For when the toilet can't be flushed: see the guide below."), page=4),
            _i("toothbrush", N_("Toothbrush, toothpaste and so on"), page=8),
        ],
    },
    {
        "key": "heat", "title": N_("Heat"), "icon": "🧣",
        "intro": "",
        "items": [
            _i("blankets", N_("Blankets and duvets"), page=4),
            _i("clothes", N_("Warm clothes"), page=4),
        ],
    },
    {
        "key": "power", "title": N_("Emergency power and light"), "icon": "🔦",
        "intro": N_("Charge power banks and other rechargeable batteries regularly, so they're ready when you need them."),
        "items": [
            _i("powerbank", N_("Power bank or battery pack"), N_("Keeps your mobile phone going in a power cut."), page=9),
            _i("torch", N_("Torch"), page=4),
            _i("batteries", N_("Extra batteries"), page=4),
            _i("candles", N_("Candles and matches (optional)"), N_(
                "Candles and other heat sources must stand steady, away from curtains, blankets and anything else "
                "that burns, and never be left alone."
            ), page=9),
        ],
    },
    {
        "key": "payment", "title": N_("Payment"), "icon": "💳",
        "intro": N_("Have more than one way to pay."),
        "items": [
            _i("cards", N_("At least two physical payment cards of different brands"), N_(
                "For example Dankort, Visa or Mastercard. Remember the PIN codes: offline card payments mostly only "
                "work with a PIN."
            ), page=10),
            _i("cash", N_("Cash in coins and small notes"), N_("For example 250 kr per person in the household."),
               per_person=250, unit="kr", page=10),
            _i("mobilepay", N_("A way to pay on your phone that can make bank transfers"), N_("For example mobile banking."), page=5),
        ],
    },
    {
        "key": "comms", "title": N_("Communication"), "icon": "📻",
        "intro": "",
        "items": [
            _i("radio", N_("FM radio with batteries, a hand crank or solar cells"), N_(
                "A car radio works too. DR sends emergency messages on P4 on the FM band: find your P4 channel on "
                "kriseinformation.dk before a crisis, and note it under Your numbers."
            ), page=14),
            _i("numbers", N_("List of important phone numbers"), N_("Fill in Your numbers below."), page=5),
            _i("agreements", N_("Agreements with your closest"), N_("What your plans are, and how you can best help each other in a crisis."), page=5),
        ],
    },
    {
        "key": "pets", "title": N_("Pets"), "icon": "🐾", "pets_only": True,
        "intro": "",
        "items": [
            _i("petfood", N_("Food and water for your pets"), page=5),
            _i("petmeds", N_("Any medicine they need"), page=5),
            _i("petother", N_("Other things they need"), page=5),
        ],
    },
    {
        "key": "needs", "title": N_("Think about special needs"), "icon": "🤝",
        "intro": N_("Tick these off once you've thought them through."),
        "items": [
            _i("help", N_("Who can you help, and who can you get help from during a crisis?"), page=5),
            _i("others", N_("Do you have children, older people or others around you who need help?"), page=5),
            _i("info", N_("Do you know anyone who finds it hard to receive or understand information from the authorities?"), page=5),
            _i("risk", N_("Do you or your family live in an area at risk, for example of flooding?"), page=5),
            _i("transport", N_("What will you or your family do if your normal ways of getting around stop or change?"), page=5),
            _i("writedown", N_("Write down the most important information"), N_(
                "For example contact details of relatives and helpers, an up-to-date list of medicine with doses and "
                "what it's for, any aids, special needs for communication, illness or care, and important phone "
                "numbers. Keep it somewhere easy to find, keep it up to date, and tell the right people where it is."
            ), page=12),
        ],
    },
]

ITEMS: dict[str, tuple[dict, dict]] = {i["key"]: (s, i) for s in SECTIONS for i in s["items"]}


# What to do when..., from the pamphlet's guidance pages.
GUIDE: list[dict[str, Any]] = [
    {"key": "warnings", "title": N_("When the authorities warn you"), "page": 14, "lines": [
        N_("In acute, life-threatening situations (toxic smoke, chemical spills, air raid alarm, storms, floods) the "
        "authorities can warn you through S!RENEN on your mobile phone, the physical warning sirens, and emergency "
        "messages on DR, TV 2 and the TV 2 regions."),
        N_("S!RENEN: if you're in a danger area you get a message on your phone saying what is happening, where, and "
        "what to do. Always follow the instructions in the message."),
        N_("If you can't reach DR or TV 2 online or on TV, listen to DR on an FM radio: emergency messages go out on "
        "P4 on the FM band and are repeated at intervals."),
    ]},
    {"key": "sirens", "title": N_("The warning sirens' three signals"), "page": 15, "lines": [
        N_("1. Go indoors: the tone rises fast and falls slowly, four times, 45 seconds in all. Go inside and get "
        "information from DR, TV 2 or the TV 2 regions."),
        N_("2. Air raid alarm: fast falling tones of about one second each, 45 seconds in all, repeated. Take cover at once."),
        N_("3. All clear: one long tone of 45 seconds. The acute danger is over."),
    ]},
    {"key": "airalarm", "title": N_("Air raid alarm"), "page": 16, "lines": [
        N_("Your phone will say: “Myndighederne advarer: Luftalarm. Søg straks dækning.” (The authorities warn: "
        "air raid alarm. Take cover at once.)"),
        N_("Indoors: go to the middle of the building, behind as many walls as possible (two if you can), away from "
        "windows, glass and doors."),
        N_("Outdoors: go inside if you can within a few minutes. If not: keep away from cars, things that burn and "
        "windows; take cover behind a solid wall or in a ditch; lie on the ground and protect your head."),
        N_("Stay in safety until the all clear comes through S!RENEN, the sirens or an emergency message on DR, TV 2 "
        "or the TV 2 regions. Your phone will say: “Myndighederne afvarsler luftalarm. Du kan nu forlade dit "
        "tilflugtssted.” (You can now leave your shelter.)"),
    ]},
    {"key": "power", "title": N_("If the power goes"), "page": 9, "lines": [
        N_("A power bank or battery pack keeps your mobile phone charged."),
        N_("Have several sources of power and light: power bank or battery pack, torch, extra batteries, and maybe "
        "candles and matches."),
        N_("Charge power banks and rechargeable batteries regularly. Read about generators and electric cars as "
        "emergency power on kriseinformation.dk."),
    ]},
    {"key": "heat", "title": N_("If the heating goes"), "page": 9, "lines": [
        N_("Use blankets, duvets and warm clothes."),
        N_("If it stays cold for a long time, keep mostly to one room: it helps hold the heat."),
        N_("Candles and other heat sources must stand steady, away from curtains, blankets and anything that burns, "
        "and be watched."),
    ]},
    {"key": "cooking", "title": N_("If you need to cook"), "page": 7, "lines": [
        N_("Make sure you can cook without power or mains gas, for example on a camping stove or an outdoor grill."),
        N_("Never use a grill, camping stove or anything else that gives off smoke or carbon monoxide indoors or in "
        "fully or partly closed rooms. It can cause serious smoke or carbon monoxide poisoning."),
    ]},
    {"key": "toilet", "title": N_("If the toilet doesn't work"), "page": 9, "lines": [
        N_("A power cut can mean waste water can't be pumped away. If you can't flush:"),
        N_("1. Stretch a strong rubbish bag, like the ones you use for general waste, over the toilet bowl or a bucket."),
        N_("2. Put some toilet paper or a sanitary pad in the bag to soak up liquid."),
        N_("3. Use the bag for faeces. You can pee in the toilet without flushing, but don't put toilet paper in it."),
        N_("4. Close the bag well and throw it out with the general waste."),
        N_("5. Mind the hygiene: wash hands with soap if you can, otherwise use sanitiser."),
        N_("In a block with a rubbish chute, don't use the chute: carry the bag down to the container. Follow any local "
        "guidance from your municipality or water company."),
    ]},
    {"key": "payment", "title": N_("If your usual ways to pay don't work"), "page": 10, "lines": [
        N_("Have physical payment cards, cash, and a way to pay on your phone that can make bank transfers."),
        N_("Every household should have at least two physical cards of different brands (Dankort, Visa, Mastercard). "
        "Remember the PIN codes: offline card payments mostly only work with a PIN."),
        N_("Keep a little cash too, for example 250 kr per person in the household."),
    ]},
    {"key": "safe", "title": N_("Telling others you're safe"), "page": 21, "lines": [
        N_("Send a text message, for example by SMS, WhatsApp, Messenger or Signal."),
        N_("Avoid video calls and big files like videos or photos: they load the phone network and make it harder for "
        "others to reach their closest."),
    ]},
    {"key": "misinfo", "title": N_("Rumours and false stories"), "page": 18, "lines": [
        N_("Keep informed through reliable sources, such as DR, TV 2 and the TV 2 regions."),
        N_("1. Stop: give yourself time to think critically about what you read and hear."),
        N_("2. Think before you share: can you stand by it, and who gains if you share it?"),
        N_("3. Check the source: who sent it, where does it come from, and can it be found outside social media?"),
    ]},
]

NUMBERS: list[dict[str, str]] = [
    {"name": N_("Emergency: ambulance, police, fire"), "number": "112", "note": N_("Only in an acute emergency, so the line stays free for life-saving calls.")},
    {"name": N_("Police, not urgent"), "number": "114", "note": ""},
    {"name": N_("Out-of-hours doctor, Capital Region (Hovedstaden)"), "number": "1813", "note": ""},
    {"name": N_("Out-of-hours doctor, Region Zealand (Sjælland)"), "number": "1818", "note": ""},
    {"name": N_("Out-of-hours doctor, North Denmark (Nordjylland)"), "number": "70 15 03 00", "note": ""},
    {"name": N_("Out-of-hours doctor, Central Denmark (Midtjylland)"), "number": "70 11 31 31", "note": ""},
    {"name": N_("Out-of-hours doctor, Southern Denmark (Syddanmark)"), "number": "70 11 07 07", "note": ""},
    {"name": N_("Cyber hotline for digital safety"), "number": "33 37 00 37", "note": ""},
]

# Suggested labels for the person's own numbers (from the pamphlet's fill-in page).
OWN_NUMBERS = [N_("My doctor"), N_("Family / friend"), N_("Neighbour")]
