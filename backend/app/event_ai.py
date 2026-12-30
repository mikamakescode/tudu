"""Find appointments in pasted text, an email, an invitation or a screenshot.

An .ics invitation is read directly. Anything else goes to the self-hosted AI
server (TUDU_AI_URL; pictures use TUDU_AI_VISION_MODEL when set). Nothing is
saved here: the app shows what was found and the person adds what they want.
"""

import re
from datetime import date, datetime
from typing import Any

import icalendar

from . import plants as ai
from .config import settings
from .i18n import tr

PROMPT = """You find calendar appointments in text or pictures (emails, invitations, tickets, booking confirmations, chat messages, posters).
Today is {today} ({weekday}); the person's time zone is {tz}. Resolve relative dates ("next Friday", "tomorrow") from today.
Answer with JSON only:
{{"events": [{{"title": "short title", "date": "YYYY-MM-DD", "start": "HH:MM or empty if all day/unknown",
  "end": "HH:MM or empty", "end_date": "YYYY-MM-DD if it ends on a later day, else empty",
  "location": "address or place, else empty", "notes": "short useful details (booking refs, what to bring), else empty",
  "url": "a link to join or details, else empty", "guests": ["email addresses of other people invited"]}}]}}
Only include appointments that are really there, with a date. Use the times as written (local time at the event).
If nothing has a date, answer {{"events": []}}."""

_DATE = re.compile(r"^\d{4}-\d{2}-\d{2}$")
_TIME = re.compile(r"^([01]?\d|2[0-3])[:.]([0-5]\d)$")
_EMAIL = re.compile(r"^[^@\s<>]+@[^@\s<>]+\.[^@\s<>]+$")


def _text(v: Any, limit: int) -> str:
    return re.sub(r"\s+", " ", str(v or "")).strip()[:limit] if not isinstance(v, (dict, list)) else ""


def _day(v: Any) -> str:
    s = _text(v, 10)
    if not _DATE.match(s):
        return ""
    try:
        date.fromisoformat(s)
    except ValueError:
        return ""
    return s


def _clock(v: Any) -> str:
    m = _TIME.match(_text(v, 5))
    return f"{int(m.group(1)):02d}:{m.group(2)}" if m else ""


def clean(raw: Any) -> list[dict[str, Any]]:
    items = raw.get("events") if isinstance(raw, dict) else raw
    if not isinstance(items, list):
        return []
    out = []
    for it in items[:20]:
        if not isinstance(it, dict):
            continue
        title, day = _text(it.get("title"), 200), _day(it.get("date"))
        if not title or not day:
            continue
        start, end = _clock(it.get("start")), _clock(it.get("end"))
        end_date = _day(it.get("end_date")) or day
        if end_date < day:
            end_date = day
        if not start:
            end = ""
        elif end and end_date == day and end <= start:
            end = ""
        url = _text(it.get("url"), 500)
        guests = it.get("guests") if isinstance(it.get("guests"), list) else []
        out.append({
            "title": title,
            "date": day,
            "start": start,
            "end": end,
            "end_date": end_date,
            "location": _text(it.get("location"), 300),
            "notes": str(it.get("notes") or "").strip()[:2000] if isinstance(it.get("notes"), str) else "",
            "url": url if url.startswith(("https://", "http://")) else "",
            "guests": [g for g in (_text(x, 200).lower() for x in guests) if _EMAIL.match(g)][:30],
        })
    return out


def from_ics(text: str) -> list[dict[str, Any]]:
    """Appointments in an .ics invitation, without asking the AI."""
    try:
        cal = icalendar.Calendar.from_ical(text)
    except Exception:
        return []
    out = []
    for ev in cal.walk("VEVENT"):
        s = ev.get("DTSTART")
        if not s:
            continue
        s = s.dt
        e = ev.get("DTEND").dt if ev.get("DTEND") else None
        item: dict[str, Any] = {
            "title": str(ev.get("SUMMARY") or tr("Appointment"))[:200],
            "location": str(ev.get("LOCATION") or "")[:300],
            "notes": str(ev.get("DESCRIPTION") or "")[:2000],
            "url": str(ev.get("URL") or "")[:500],
            "guests": [],
        }
        att = ev.get("ATTENDEE")
        for a in att if isinstance(att, list) else [att] if att else []:
            mail = str(a).removeprefix("mailto:").removeprefix("MAILTO:").lower()
            if _EMAIL.match(mail):
                item["guests"].append(mail)
        if isinstance(s, datetime):
            # Keep the wall-clock time of the event's own zone and say which zone it is.
            item.update(date=s.date().isoformat(), start=s.strftime("%H:%M"), end_date=s.date().isoformat(), end="")
            zone = getattr(s.tzinfo, "key", None) or (str(s.tzinfo) if s.tzinfo else "")
            if zone:
                item["timezone"] = "UTC" if zone in ("UTC", "tzutc()") else zone
            if isinstance(e, datetime):
                if e.tzinfo and s.tzinfo:
                    e = e.astimezone(s.tzinfo)
                item.update(end_date=e.date().isoformat(), end=e.strftime("%H:%M"))
        else:
            item.update(date=s.isoformat(), start="", end="", end_date=s.isoformat())
            if isinstance(e, date) and not isinstance(e, datetime) and e > s:
                from datetime import timedelta
                item["end_date"] = (e - timedelta(days=1)).isoformat()
        out.append(item)
    return out[:50]


async def extract(text: str, image: str, today: str, tz: str) -> list[dict[str, Any]]:
    if "BEGIN:VCALENDAR" in text:
        found = from_ics(text)
        if found:
            return found
    if not ai.ai_configured():
        raise ai.AIError(tr("No AI server is set up. Add TUDU_AI_URL to the .env file to read appointments from text and pictures."))
    try:
        day = date.fromisoformat(today)
    except ValueError:
        day = date.today()
    system = PROMPT.format(today=day.isoformat(), weekday=day.strftime("%A"), tz=tz or "UTC")
    content: Any = text.strip() or "Find the appointments in this picture."
    model = None
    if image:
        content = [{"type": "text", "text": content}, {"type": "image_url", "image_url": {"url": image}}]
        model = settings.ai_vision_model or None
    answer = await ai.chat([{"role": "system", "content": system}, {"role": "user", "content": content}], model=model, translate=False)
    return clean(ai._parse_json(answer))
