"""Working out the next date of a repeating task."""

import calendar
from datetime import date, timedelta


def _add_months(d: date, months: int) -> date:
    m = d.month - 1 + months
    year, month = d.year + m // 12, m % 12 + 1
    # The 31st becomes the last day of shorter months.
    return date(year, month, min(d.day, calendar.monthrange(year, month)[1]))


def step(d: date, rule: str, every: int = 1) -> date:
    if rule == "daily":
        return d + timedelta(days=every)
    if rule == "weekdays":
        d += timedelta(days=1)
        while d.weekday() >= 5:
            d += timedelta(days=1)
        return d
    if rule == "weekly":
        return d + timedelta(weeks=every)
    if rule == "monthly":
        return _add_months(d, every)
    if rule == "yearly":
        return _add_months(d, 12 * every)
    raise ValueError(f"Unknown repeat rule: {rule}")


def next_due(base: date, rule: str, every: int, today: date) -> date:
    """The next date after `base`, skipping dates that have already passed.

    So a daily task ticked off three days late comes back tomorrow, not three times.
    """
    if rule in ("daily", "weekly"):
        days = every * (7 if rule == "weekly" else 1)
        n = max(1, (today - base).days // days + 1)
        return base + timedelta(days=n * days)
    if rule == "weekdays":
        return step(max(base, today), rule)
    # Monthly and yearly steps are counted from the original date, so a task on
    # the 31st stays on the last day of each month instead of drifting to the 28th.
    months = every * (12 if rule == "yearly" else 1)
    if rule not in ("monthly", "yearly"):
        raise ValueError(f"Unknown repeat rule: {rule}")
    n = 1
    while (nxt := _add_months(base, months * n)) <= today:
        n += 1
    return nxt
