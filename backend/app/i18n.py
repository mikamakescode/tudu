"""Tudu's languages on the server: error messages, notifications, emails and ready-made lists.

The English text is the key, as in the web page and the Android app, and they all share the
translations in frontend/src/i18n/<language>.json (`npm run i18n` in frontend checks them).

The apps say which language they show in the X-Tudu-Language header. Without one (scripts,
assistants) it's English. What the server sends by itself follows the person's own language.
"""

import json
import os
from collections.abc import Iterator
from contextlib import contextmanager
from contextvars import ContextVar
from datetime import date
from functools import cache
from pathlib import Path

LANGUAGES = {"en": "English", "da": "Danish", "es": "Spanish", "it": "Italian", "ja": "Japanese"}

_current: ContextVar[str] = ContextVar("tudu_language", default="en")


def _folder() -> Path:
    if os.environ.get("TUDU_I18N_DIR"):
        return Path(os.environ["TUDU_I18N_DIR"])
    return Path(__file__).resolve().parents[2] / "frontend" / "src" / "i18n"


@cache
def _words(lang: str) -> dict[str, str]:
    try:
        return json.loads((_folder() / f"{lang}.json").read_text(encoding="utf-8"))
    except (OSError, ValueError):
        return {}


def language() -> str:
    return _current.get()


@contextmanager
def use(lang: str | None) -> Iterator[None]:
    """Everything inside is in this language, say that of the person a notification goes to."""
    token = _current.set(lang if lang in LANGUAGES else "en")
    try:
        yield
    finally:
        _current.reset(token)


def speak(lang: str | None) -> None:
    """From here on in this language, for a job that goes from person to person."""
    _current.set(lang if lang in LANGUAGES else "en")


def tr(text: str, **names) -> str:
    """The text in the current language, with {names} filled in. What follows ## in a key only tells two meanings apart."""
    lang = _current.get()
    out = _words(lang).get(text) if lang != "en" else None
    if out is None:
        out = text.partition("##")[0]
    for name, value in names.items():
        out = out.replace("{" + name + "}", str(value))
    return out


def shown(name: str, ready_made: str) -> str:
    """A name Tudu made up itself ("Everyone", "Me"), translated until someone gives it a name of their own."""
    return tr(name) if name == ready_made else name


def renamed(new: str | None, old: str, ready_made: str) -> str:
    """The name to keep after an edit: sending the translated ready-made name back isn't a rename."""
    new = (new or "").strip()
    return old if not new or (old == ready_made and new == tr(old)) else new


def N_(text: str) -> str:
    """Marks a text in a ready-made list, which is translated with tr() when it's sent."""
    return text


_DAYS = [N_("Monday"), N_("Tuesday"), N_("Wednesday"), N_("Thursday"), N_("Friday"), N_("Saturday"), N_("Sunday")]
_MONTHS = [
    N_("January"), N_("February"), N_("March"), N_("April"), N_("May"), N_("June"),
    N_("July"), N_("August"), N_("September"), N_("October"), N_("November"), N_("December"),
]

_SHORT = [
    N_("Jan"), N_("Feb"), N_("Mar"), N_("Apr"), N_("May##short"), N_("Jun"),
    N_("Jul"), N_("Aug"), N_("Sep"), N_("Oct"), N_("Nov"), N_("Dec"),
]


def weekday(d: date) -> str:
    return tr(_DAYS[d.weekday()])


def long_date(d: date, year: bool = False) -> str:
    """"Friday 5 June", or "Friday 5 June 2026"."""
    names = {"weekday": weekday(d), "day": d.day, "month": tr(_MONTHS[d.month - 1])}
    return tr("{weekday} {day} {month} {year}", **names, year=d.year) if year else tr("{weekday} {day} {month}", **names)


def short_date(d: date) -> str:
    """"5 Jun 2026"."""
    return tr("{day} {month} {year}", day=d.day, month=tr(_SHORT[d.month - 1]), year=d.year)


def everything(data):
    """A ready-made list or dict with all its texts translated."""
    if isinstance(data, str):
        return tr(data) if data else data
    if isinstance(data, dict):
        return {k: everything(v) for k, v in data.items()}
    if isinstance(data, list):
        return [everything(v) for v in data]
    return data


def for_ai() -> str:
    """What to add to the AI's instructions, so it answers in the person's language."""
    lang = _current.get()
    if lang == "en":
        return ""
    return (
        f"\n\nThe person uses the planner in {LANGUAGES[lang]}. Write everything they will read in {LANGUAGES[lang]}, unless they "
        "write to you in another language. Keep JSON keys, ids, dates, botanical names and the fixed values you were "
        "told to choose from exactly as given, in English."
    )


class LanguageMiddleware:
    """Takes the language of each request from its X-Tudu-Language header."""

    def __init__(self, app):
        self.app = app

    async def __call__(self, scope, receive, send):
        if scope["type"] != "http":
            return await self.app(scope, receive, send)
        lang = next((v.decode("latin-1") for k, v in scope["headers"] if k == b"x-tudu-language"), "en")
        with use(lang):
            await self.app(scope, receive, send)
