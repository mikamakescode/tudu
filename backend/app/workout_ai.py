"""Workout plans suggested by the person's own AI server.

Nothing is saved here: the app shows the suggested routines and the person adds the ones
they like. The answer is checked field by field, as a small model may leave things out.
"""

from typing import Any, get_args
from urllib.parse import quote_plus

from . import plants as ai
from .workout_models import Exercise, Kind, Measure, RoutineFields, SuggestAsk, Suggestion

DAY_NAMES = ("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
KIND_NAMES = {
    "strength": "strength training",
    "run": "running",
    "swim": "swimming",
    "vr": "VR games such as Beat Saber",
    "yoga": "yoga",
    "video": "follow-along classes on YouTube",
    "rebounder": "rebounder (mini trampoline)",
    "other": "something else",
}

PROMPT = """You plan a week of workouts for one person. Answer with JSON only:
{"summary": "two or three plain sentences: how the week fits together and how to build up",
 "routines": [{"name": "short name, such as Strength A", "kind": "%s",
   "days": [weekday numbers, 0 = Monday to 6 = Sunday], "minutes": 30, "metres": 0,
   "search": "for yoga and video only: words to search YouTube with, else empty",
   "note": "one or two short sentences on how to do it",
   "exercises": [{"name": "Goblet squat", "measure": "weight|reps|time", "sets": 3, "reps": 10, "seconds": 0, "note": "short tip"}]}]}
Rules:
- Use only the kinds of workout and only the weekdays the person asks for. Every routine fits in the minutes given.
- Leave easy days between hard ones: no strength for the same muscles two days in a row.
- strength: 4 to 6 exercises. measure is "weight" with a load, "reps" for body weight, "time" for holds (then seconds, no reps).
- rebounder: 4 to 8 steps with measure "time", starting and ending with a gentle bounce with the feet on the mat.
- run and swim: metres if a distance suits, and say in the note when to walk or rest. No exercises.
- vr, yoga and video: minutes only, no exercises.
- Never write links, and never suggest weights in kilos: the person finds those out.
- Assume a beginner in anything the history doesn't show, and start easier than they could manage.
- Respect every injury, limit and lack of equipment the person mentions. Give no medical advice.""" % "|".join(get_args(Kind))


def _exercise(raw: Any) -> Exercise | None:
    if not isinstance(raw, dict):
        return None
    name = ai._text(raw.get("name"), 80)
    if not name:
        return None
    seconds = ai._int(raw.get("seconds"), 0, 7200, 0)
    reps = ai._int(raw.get("reps"), 0, 1000, 0)
    measure = raw.get("measure")
    if measure not in get_args(Measure):
        measure = "time" if seconds and not reps else "reps"
    if measure == "time":
        reps, seconds = 0, seconds or 30
    else:
        reps, seconds = reps or 10, 0
    return Exercise(
        name=name, measure=measure, sets=ai._int(raw.get("sets"), 1, 20, 1 if measure == "time" else 3),
        reps=reps, seconds=seconds, note=ai._text(raw.get("note"), 300),
    )


def clean(raw: Any, ask: SuggestAsk) -> Suggestion:
    raw = raw if isinstance(raw, dict) else {}
    items = raw.get("routines") if isinstance(raw.get("routines"), list) else []
    routines = []
    for it in items[:14]:
        if not isinstance(it, dict):
            continue
        name, kind = ai._text(it.get("name"), 80), it.get("kind")
        if not name or kind not in get_args(Kind) or (ask.kinds and kind not in ask.kinds):
            continue
        days = it.get("days") if isinstance(it.get("days"), list) else []
        search = ai._text(it.get("search"), 120) if kind in ("yoga", "video") else ""
        exercises = it.get("exercises") if isinstance(it.get("exercises"), list) else []
        routines.append(RoutineFields(
            name=name,
            kind=kind,
            days="".join(d for d in ask.days if d in {str(x) for x in days}),
            minutes=min(ai._int(it.get("minutes"), 0, 1440, ask.minutes), ask.minutes),
            metres=ai._int(it.get("metres"), 0, 100_000, 0) if kind in ("run", "swim") else 0,
            # A search, not a video: a model makes up addresses of videos that don't exist.
            link=f"https://www.youtube.com/results?search_query={quote_plus(search)}" if search else "",
            note=ai._text(it.get("note"), 1000),
            exercises=[e for e in map(_exercise, exercises[:20]) if e] if kind in ("strength", "rebounder", "other") else [],
        ))
    if not routines:
        raise ai.AIError("The AI didn't come up with a plan this time. Try again, or say it another way.")
    return Suggestion(summary=ai._text(raw.get("summary"), 800), routines=routines)


async def suggest(ask: SuggestAsk, history: list[str]) -> Suggestion:
    kinds = [KIND_NAMES[k] + f" ({k})" for k in ask.kinds] or ["whatever suits"]
    text = "\n".join([
        "Kinds of workout: " + ", ".join(kinds),
        "Days: " + ", ".join(f"{DAY_NAMES[int(d)]} ({d})" for d in ask.days),
        f"Time for each workout: {ask.minutes} minutes",
        "In their own words: " + (ask.wishes.strip() or "nothing more"),
        "Done in the last weeks:",
        *(history or ["nothing written down yet"]),
    ])
    answer = await ai.chat([{"role": "system", "content": PROMPT}, {"role": "user", "content": text}])
    return clean(ai._parse_json(answer), ask)
