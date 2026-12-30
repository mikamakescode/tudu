"""The richer parts of an appointment, kept as standard iCalendar properties.

Everything here is stored in the appointment itself (in Nextcloud or any CalDAV
server), so other calendar apps see the same thing, and TUDU never keeps a
second copy. Where iCalendar has a standard property it is used:

- repeat rule: RRULE (RFC 5545)
- reminders: VALARM with a relative TRIGGER
- status: STATUS (TENTATIVE, CONFIRMED, CANCELLED); "done" is X-TUDU-DONE
- priority: PRIORITY (1 high, 5 medium, 9 low)
- private: CLASS:PRIVATE
- colour: COLOR (RFC 7986, a CSS colour name)
- categories / tags: CATEGORIES
- web page: URL; video meeting: CONFERENCE (RFC 7986)
- attachments: ATTACH (links)

and TUDU's own X- properties for what iCalendar has no word for (icon, travel
time, the project it belongs to). Other apps keep X- properties untouched.
"""

from __future__ import annotations

import re
from calendar import monthrange
from collections.abc import Callable
from datetime import date, datetime, time as dtime, timedelta, timezone
from urllib.parse import urlsplit
from zoneinfo import ZoneInfo

import icalendar

from .i18n import N_, tr


class PropError(ValueError):
    """A value the person typed that can't be stored. The message is shown to them."""


# The colours offered in the editor. COLOR holds CSS colour names (RFC 7986),
# which browsers and Nextcloud both understand.
COLORS = {
    "tomato": "#ff6347",
    "orange": "#ffa500",
    "goldenrod": "#daa520",
    "olivedrab": "#6b8e23",
    "seagreen": "#2e8b57",
    "teal": "#008080",
    "steelblue": "#4682b4",
    "slateblue": "#6a5acd",
    "mediumorchid": "#ba55d3",
    "palevioletred": "#db7093",
    "sienna": "#a0522d",
    "slategray": "#708090",
}

STATUSES = ("confirmed", "tentative", "cancelled", "done")
# PRIORITY 1-9 in iCalendar; TUDU tasks use 0 (none) to 3 (high).
_PRIO_OUT = {3: 1, 2: 5, 1: 9}
ALARM_KINDS = ("remind", "prep", "leave")
FREQS = ("DAILY", "WEEKLY", "MONTHLY", "YEARLY")
WEEKDAYS = ("MO", "TU", "WE", "TH", "FR", "SA", "SU")
_EMOJI_MAX = 32  # an emoji, or "my:<id>" for an own painted one


def _url(value: str, what: str) -> str:
    v = value.strip()
    if not v:
        return ""
    if not re.match(r"^[a-z][a-z0-9+.-]*:", v, re.I):
        v = "https://" + v
    parts = urlsplit(v)
    if parts.scheme.lower() not in ("http", "https") or not parts.netloc:
        raise PropError(tr("The {what} must be a web address (https://…).", what=tr(what)))
    if len(v) > 2000:
        raise PropError(tr("The {what} is too long.", what=tr(what)))
    return v


def color_hex(name: str) -> str:
    """The hex value of a COLOR, for drawing it. Unknown names are left to the browser."""
    n = name.strip().lower()
    if n in COLORS:
        return COLORS[n]
    if re.fullmatch(r"#[0-9a-f]{6}", n) or re.fullmatch(r"[a-z]{3,30}", n):
        return n
    return ""


# ---------- Repeat rules ----------


def check_rrule(text: str) -> str:
    """Validate a repeat rule (the part after RRULE:) and return it tidied up. Empty means no repeat."""
    text = text.strip()
    if text.upper().startswith("RRULE:"):
        text = text[6:]
    if not text:
        return ""
    try:
        rule = icalendar.vRecur.from_ical(text)
    except Exception as e:
        raise PropError(tr("TUDU could not read that repeat rule.")) from e
    freq = (rule.get("FREQ") or [""])[0]
    if str(freq).upper() not in FREQS:
        raise PropError(tr("A repeat must be daily, weekly, monthly or yearly."))
    interval = (rule.get("INTERVAL") or [1])[0]
    if not 1 <= int(interval) <= 999:
        raise PropError(tr("Repeat every 1 to 999 days, weeks, months or years."))
    if rule.get("COUNT") and rule.get("UNTIL"):
        raise PropError(tr("A repeat ends either after a number of times or on a date, not both."))
    if rule.get("COUNT") and not 1 <= int(rule["COUNT"][0]) <= 5000:
        raise PropError(tr("A repeat can happen at most 5000 times."))
    for d in rule.get("BYDAY") or []:
        if not re.fullmatch(r"[+-]?\d{0,2}(MO|TU|WE|TH|FR|SA|SU)", str(d).upper()):
            raise PropError(tr("Unknown weekday in the repeat rule."))
    return rule.to_ical().decode()


def _fit_until(rule: icalendar.vRecur, start) -> icalendar.vRecur:
    """UNTIL must be the same kind of value as the start: a date, or a UTC date-time."""
    until = (rule.get("UNTIL") or [None])[0]
    if until is None:
        return rule
    if isinstance(start, datetime):
        if not isinstance(until, datetime):
            # Up to the end of that day, where the appointment is.
            tz = start.tzinfo or timezone.utc
            until = datetime.combine(until, dtime(23, 59, 59), tz)
        elif until.tzinfo is None:
            until = until.replace(tzinfo=start.tzinfo or timezone.utc)
        rule["UNTIL"] = [until.astimezone(timezone.utc)]
    elif isinstance(until, datetime):
        rule["UNTIL"] = [until.date()]
    return rule


def set_rrule(ev: icalendar.Event, text: str) -> None:
    ev.pop("RRULE", None)
    text = check_rrule(text)
    if not text:
        ev.pop("EXDATE", None)
        ev.pop("RDATE", None)
        return
    rule = icalendar.vRecur.from_ical(text)
    ev.add("rrule", _fit_until(rule, ev["DTSTART"].dt))


def end_series_before(ev: icalendar.Event, when) -> None:
    """Make a repeating appointment stop just before one of its repeats ("this and following")."""
    rule = ev.get("RRULE")
    if rule is None:
        return
    rule = icalendar.vRecur(dict(rule))
    rule.pop("COUNT", None)
    if isinstance(when, datetime):
        rule["UNTIL"] = [(when - timedelta(seconds=1)).astimezone(timezone.utc)]
    else:
        rule["UNTIL"] = [when - timedelta(days=1)]
    ev.pop("RRULE", None)
    ev.add("rrule", rule)


_NO_MOVE = "TUDU can't move this repeat pattern to another day. Change the pattern in your calendar app instead."


def _month_index(d: date) -> int:
    return d.year * 12 + d.month - 1


def _nth_weekday(month: int, weekday: int, n: int) -> date:
    """The nth such weekday of a month (see _month_index), or the last one when n is -1."""
    year, m = divmod(month, 12)
    first = date(year, m + 1, 1)
    days = monthrange(year, m + 1)[1]
    day = 1 + (weekday - first.weekday()) % 7
    return date(year, m + 1, day + 7 * ((days - day) // 7 if n == -1 else n - 1))


def move_rule(ev: icalendar.Event, was: date, now: date) -> Callable[[date], date]:
    """Move a repeat rule along when one of its repeats goes from one day to another.

    "Every Tuesday" with a repeat dragged to Wednesday becomes "every Wednesday"; without this the
    rule would keep putting the repeats on Tuesdays. Returns where each of the old days ends up.
    """
    n = (now - was).days

    def by_days(d: date) -> date:
        return d + timedelta(days=n)

    text = rrule_text(ev)
    if not n or not text:
        return by_days
    rule = dict(part.split("=", 1) for part in text.upper().split(";") if "=" in part)
    byday = [d for d in rule.get("BYDAY", "").split(",") if d]
    monthday = [d for d in rule.get("BYMONTHDAY", "").split(",") if d]
    months = [m for m in rule.get("BYMONTH", "").split(",") if m]
    move = by_days
    if rule.get("BYWEEKNO") or rule.get("BYYEARDAY") or (byday and monthday) or (len(months) > 1 and now.month != was.month):
        raise PropError(_NO_MOVE)

    def turned(d: str) -> str:
        return WEEKDAYS[(WEEKDAYS.index(d) + n) % 7]

    if monthday:
        if len(monthday) > 1 or rule["FREQ"] not in ("MONTHLY", "YEARLY"):
            raise PropError(_NO_MOVE)
        rule["BYMONTHDAY"] = str(now.day)
    elif byday and not rule.get("BYSETPOS") and all(d in WEEKDAYS for d in byday):
        rule["BYDAY"] = ",".join(turned(d) for d in byday)
        if int(rule.get("INTERVAL", 1)) > 1:
            # "Every other week" depends on which day a week starts.
            rule["WKST"] = turned(rule.get("WKST", "MO"))
    elif byday:
        # The second Tuesday, or the last one: written as 2TU, or as TU with BYSETPOS=2.
        found = re.fullmatch(r"([+-]?\d+)?([A-Z]{2})", byday[0])
        position = rule.get("BYSETPOS") or (found and found[1])
        if len(byday) > 1 or not found or not position or "," in position or (rule["FREQ"] != "MONTHLY" and not months):
            raise PropError(_NO_MOVE)
        is_last = (now + timedelta(days=7)).month != now.month
        nth = (now.day - 1) // 7 + 1
        nth = -1 if nth == 5 or (int(position) < 0 and is_last) else nth
        weekday, later = now.weekday(), _month_index(now) - _month_index(was)
        if rule.get("BYSETPOS"):
            rule["BYDAY"], rule["BYSETPOS"] = WEEKDAYS[weekday], str(nth)
        else:
            rule["BYDAY"] = f"{nth}{WEEKDAYS[weekday]}"

        def move(d: date) -> date:
            return _nth_weekday(_month_index(d) + later, weekday, nth)

    if months and now.month != was.month:
        rule["BYMONTH"] = str(now.month)
    ev.pop("RRULE", None)
    ev.add("rrule", icalendar.vRecur.from_ical(";".join(f"{k}={v}" for k, v in rule.items())))
    return move


def move_until(ev: icalendar.Event, days: int, shift: timedelta, tz) -> None:
    """Move the end of a repeat along with its times, so the last repeat isn't lost."""
    rule = ev.get("RRULE")
    until = (rule.get("UNTIL") or [None])[0] if rule is not None else None
    if until is None:
        return
    rule = icalendar.vRecur(dict(rule))
    if isinstance(until, datetime):
        local = until.astimezone(tz or timezone.utc) if until.tzinfo else until
        # "Until the end of that day" stays the end of a day.
        until = local + (timedelta(days=days) if local.time() >= dtime(23, 59) else shift)
    else:
        until += timedelta(days=days)
    rule["UNTIL"] = [until]
    ev.pop("RRULE", None)
    ev.add("rrule", _fit_until(rule, ev["DTSTART"].dt))


def rrule_text(ev) -> str:
    rule = ev.get("RRULE")
    if rule is None:
        return ""
    if isinstance(rule, list):
        rule = rule[0]
    try:
        return rule.to_ical().decode()
    except Exception:
        return ""


def exdates(ev) -> list[str]:
    out = []
    for prop in ev.get("EXDATE") if isinstance(ev.get("EXDATE"), list) else ([ev["EXDATE"]] if ev.get("EXDATE") else []):
        for d in getattr(prop, "dts", []):
            out.append(d.dt.isoformat())
    return sorted(out)


# ---------- Reminders ----------


def check_alarms(alarms: list[dict]) -> list[dict]:
    out = []
    for a in alarms[:20]:
        kind = str(a.get("kind") or "remind")
        if kind not in ALARM_KINDS:
            raise PropError(tr("Unknown kind of reminder."))
        try:
            minutes = int(a.get("minutes", 0))
        except (TypeError, ValueError) as e:
            raise PropError(tr("A reminder needs a number of minutes.")) from e
        if not 0 <= minutes <= 60 * 24 * 90:
            raise PropError(tr("Reminders can be from 0 minutes to 90 days before."))
        note = str(a.get("note") or "").strip()[:200]
        item = {"kind": kind, "minutes": minutes, "note": note}
        if item not in out:
            out.append(item)
    return out


def set_alarms(ev: icalendar.Event, alarms: list[dict], title: str, travel_before: int) -> None:
    """Replace the reminders TUDU manages. Reminders other apps added (e.g. email ones) are kept."""
    keep = [c for c in ev.subcomponents if c.name == "VALARM" and str(c.get("ACTION", "")).upper() != "DISPLAY"]
    ev.subcomponents = [c for c in ev.subcomponents if c.name != "VALARM"] + keep
    for a in check_alarms(alarms):
        al = icalendar.Alarm()
        al.add("action", "DISPLAY")
        before = a["minutes"] + (travel_before if a["kind"] == "leave" else 0)
        al.add("trigger", timedelta(minutes=-before))
        text = {
            "remind": title,
            "prep": tr("Get ready: {title}", title=title),
            "leave": tr("Time to leave: {title}", title=title),
        }[a["kind"]]
        if a["note"]:
            text += f" ({a['note']})"
        al.add("description", text)
        al.add("x-tudu-kind", a["kind"])
        al.add("x-tudu-minutes", str(a["minutes"]))
        if a["note"]:
            al.add("x-tudu-note", a["note"])
        ev.add_component(al)


def read_alarms(ev) -> list[dict]:
    out = []
    for al in ev.subcomponents:
        if al.name != "VALARM" or str(al.get("ACTION", "")).upper() != "DISPLAY":
            continue
        trig = al.get("TRIGGER")
        if trig is None or not isinstance(trig.dt, timedelta):
            continue  # reminders at a fixed time are rare; leave them to other apps
        if str(trig.params.get("RELATED", "START")).upper() != "START":
            continue
        before = int(-trig.dt.total_seconds() // 60)
        kind = str(al.get("X-TUDU-KIND", "remind"))
        if kind not in ALARM_KINDS:
            kind = "remind"
        minutes = int(str(al.get("X-TUDU-MINUTES", before))) if kind == "leave" else before
        out.append({"kind": kind, "minutes": max(0, minutes), "note": str(al.get("X-TUDU-NOTE", "")), "before": before})
    return sorted(out, key=lambda a: -a["before"])


# ---------- Everything else ----------


def _set(ev, key: str, value) -> None:
    ev.pop(key, None)
    if value not in (None, "", []):
        ev.add(key.lower(), value)


def apply_extra(ev: icalendar.Event, data) -> None:
    """Write the optional fields the app sent. A field left as None keeps what is there."""
    if data.status is not None:
        if data.status not in STATUSES:
            raise PropError(tr("Unknown status."))
        ev.pop("X-TUDU-DONE", None)
        _set(ev, "STATUS", "CONFIRMED" if data.status == "done" else data.status.upper())
        if data.status == "done":
            ev.add("x-tudu-done", "TRUE")
    if data.priority is not None:
        _set(ev, "PRIORITY", _PRIO_OUT.get(int(data.priority)))
    if data.private is not None:
        _set(ev, "CLASS", "PRIVATE" if data.private else None)
    if data.color is not None:
        c = data.color.strip().lower()
        if c and not color_hex(c):
            raise PropError(tr("Unknown colour."))
        _set(ev, "COLOR", c)
    if data.categories is not None:
        cats = []
        for c in data.categories:
            c = str(c).strip().replace(",", " ")[:60]
            if c and c.lower() not in (x.lower() for x in cats):
                cats.append(c)
        ev.pop("CATEGORIES", None)
        if cats:
            ev.add("categories", cats[:30])
    if data.url is not None:
        _set(ev, "URL", _url(data.url, N_("web address")))
    if data.meeting is not None:
        ev.pop("CONFERENCE", None)
        m = _url(data.meeting, N_("meeting link"))
        if m:
            ev.add("conference", icalendar.vUri(m), parameters={"VALUE": "URI", "FEATURE": "VIDEO"})
    if data.icon is not None:
        _set(ev, "X-TUDU-ICON", data.icon.strip()[:_EMOJI_MAX])
    if data.travel_before is not None:
        _set(ev, "X-TUDU-TRAVEL-BEFORE", str(int(data.travel_before)) if data.travel_before else None)
        ev.pop("X-APPLE-TRAVEL-DURATION", None)
        if data.travel_before:
            ev.add("x-apple-travel-duration", timedelta(minutes=int(data.travel_before)))
    if data.travel_after is not None:
        _set(ev, "X-TUDU-TRAVEL-AFTER", str(int(data.travel_after)) if data.travel_after else None)
    if data.project_id is not None:
        _set(ev, "X-TUDU-PROJECT", str(int(data.project_id)) if data.project_id else None)
    if data.attachments is not None:
        ev.pop("ATTACH", None)
        for link in data.attachments[:30]:
            u = _url(str(link.get("url", "")), N_("attachment link"))
            if not u:
                continue
            params = {"VALUE": "URI"}
            name = str(link.get("name") or "").strip()[:200]
            if name:
                params["FILENAME"] = name
            ev.add("attach", icalendar.vUri(u), parameters=params)
    if data.rrule is not None:
        set_rrule(ev, data.rrule)
    title = str(ev.get("SUMMARY", "")).strip() or tr("Appointment")
    travel = int(str(ev.get("X-TUDU-TRAVEL-BEFORE", "0")) or 0)
    if data.alarms is not None:
        set_alarms(ev, data.alarms, title, travel)
    elif data.travel_before is not None or data.title is not None:
        # Keep reminder texts and "time to leave" in step with the title and travel time.
        current = read_alarms(ev)
        if current:
            set_alarms(ev, current, title, travel)


def _prio_in(v) -> int:
    try:
        p = int(v)
    except (TypeError, ValueError):
        return 0
    if p == 0:
        return 0
    return 3 if p <= 4 else 2 if p == 5 else 1


def _int(v) -> int:
    try:
        return max(0, int(str(v)))
    except (TypeError, ValueError):
        return 0


def _cats(ev) -> list[str]:
    raw = ev.get("CATEGORIES")
    if raw is None:
        return []
    out: list[str] = []
    for item in raw if isinstance(raw, list) else [raw]:
        for c in getattr(item, "cats", None) or str(item).split(","):
            c = str(c).strip()
            if c and c not in out:
                out.append(c)
    return out


def _attachments(ev) -> list[dict]:
    raw = ev.get("ATTACH")
    out = []
    for a in raw if isinstance(raw, list) else ([raw] if raw is not None else []):
        url = str(a)
        if not url.lower().startswith(("http://", "https://")):
            continue  # files embedded in the appointment are not shown
        params = getattr(a, "params", {})
        name = str(params.get("FILENAME") or params.get("X-FILENAME") or "") or url.rstrip("/").split("/")[-1][:80]
        out.append({"url": url, "name": name})
    return out


def read_extra(ev, master=None) -> dict:
    """The optional fields of one appointment, for the app."""
    status = str(ev.get("STATUS", "")).lower() or "confirmed"
    if str(ev.get("X-TUDU-DONE", "")).upper() == "TRUE":
        status = "done"
    if status not in STATUSES:
        status = "confirmed"
    color = str(ev.get("COLOR", "")).strip().lower()
    conf = ev.get("CONFERENCE")
    if isinstance(conf, list):
        conf = conf[0] if conf else None
    project = str(ev.get("X-TUDU-PROJECT", "")).strip()
    rule_from = master if master is not None else ev
    dtstart = ev.get("DTSTART")
    tz = ""
    if dtstart is not None and isinstance(dtstart.dt, datetime):
        tz = str(dtstart.params.get("TZID", "")) or getattr(dtstart.dt.tzinfo, "key", "") or ""
    return {
        "status": status,
        "priority": _prio_in(ev.get("PRIORITY")),
        "private": str(ev.get("CLASS", "")).upper() in ("PRIVATE", "CONFIDENTIAL"),
        "color_name": color,
        "event_color": color_hex(color) if color else "",
        "categories": _cats(ev),
        "url": str(ev.get("URL", "")).strip(),
        "meeting": str(conf).strip() if conf is not None else "",
        "icon": str(ev.get("X-TUDU-ICON", "")).strip(),
        "travel_before": _int(ev.get("X-TUDU-TRAVEL-BEFORE", 0)),
        "travel_after": _int(ev.get("X-TUDU-TRAVEL-AFTER", 0)),
        "project_id": int(project) if project.isdigit() else None,
        "attachments": _attachments(ev),
        "alarms": [{k: a[k] for k in ("kind", "minutes", "note")} for a in read_alarms(ev)],
        "rrule": rrule_text(rule_from),
        "exdates": exdates(rule_from) if master is not None or ev.get("RRULE") else [],
        "tz": tz,
        "related": str(ev.get("RELATED-TO", "")).strip(),
    }


def zone_ok(name: str) -> bool:
    try:
        ZoneInfo(name)
        return True
    except Exception:
        return False


__all__ = [
    "PropError", "COLORS", "STATUSES", "check_rrule", "set_rrule", "end_series_before",
    "move_rule", "move_until", "apply_extra", "read_extra", "read_alarms", "check_alarms", "color_hex", "zone_ok",
]

