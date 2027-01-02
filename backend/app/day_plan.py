"""Sums for the helper in Today: moving what is left of a day, and fitting it in around the appointments.

No AI is needed here, which is on purpose: small models are bad at adding up times.
Times are minutes after midnight, in the person's own time.
"""

from dataclasses import dataclass, replace
from datetime import date, timedelta

DAY = 24 * 60
# How long something takes when nobody said.
USUAL = 30
# Nothing is planned later than this, unless the person says so.
BEDTIME = 22 * 60


@dataclass(frozen=True)
class When:
    """When something is: a day (None: someday), a time and how many minutes it takes."""
    day: date | None = None
    time: int | None = None
    minutes: int | None = None

    @property
    def length(self) -> int:
        return self.minutes or USUAL

    @property
    def span(self) -> tuple[int, int]:
        start = self.time or 0
        return start, start + self.length


@dataclass
class Item:
    """A task or a cleaning chore that is still to do."""
    kind: str
    id: int
    title: str
    when: When
    priority: int = 0
    # Repeats, or belongs to a plant or a best-before date: it always needs a day.
    needs_day: bool = False
    # Being done right now, so it stays where it is.
    running: bool = False
    # Minutes already spent on it.
    spent: int = 0
    # Anything more the AI should know.
    about: str = ""

    @property
    def code(self) -> str:
        return ("C" if self.kind == "chore" else "T") + str(self.id)


Span = tuple[int, int]
Plan = dict[str, When]


def minutes(clock: str) -> int:
    h, m = clock.split(":")
    return int(h) * 60 + int(m)


def clock(at: int) -> str:
    return f"{at // 60:02d}:{at % 60:02d}"


def _up(at: int) -> int:
    """To the next five minutes: 14:32 is an odd time to plan something."""
    return -(-at // 5) * 5


def overlaps(a: Span, b: Span) -> bool:
    return a[0] < b[1] and b[0] < a[1]


def _free(start: int, length: int, taken: list[Span]) -> int:
    """The first moment from start on with this many minutes free."""
    for span in sorted(taken):
        if overlaps((start, start + length), span):
            start = _up(span[1])
    return start


def later(items: list[Item], by: int, day: date, now: int, taken: list[Span], since: int = 0) -> Plan:
    """Everything with a time on this day, `by` minutes later, keeping the order and clear of the appointments.

    now is the time on that day before which nothing can be planned: 0 for a day to come.
    What no longer fits before midnight goes to the next day.
    """
    plan: Plan = {}
    was_until = until = 0
    timed = [i for i in items if i.when.day == day and i.when.time is not None and not i.running and i.when.time >= since]
    for item in sorted(timed, key=lambda i: i.when.time):
        old = item.when.span
        start = max(old[0] + by, _up(now), 0)
        if old[0] >= was_until:
            start = max(start, until)
        # An appointment it was planned during anyway is no reason to move it further.
        start = _free(start, item.when.length, [s for s in taken if not overlaps(s, old)])
        was_until = max(was_until, old[1])
        if start + item.when.length > DAY:
            plan[item.code] = replace(item.when, day=day + timedelta(days=1))
            continue
        until = max(until, start + item.when.length)
        plan[item.code] = replace(item.when, time=start)
    return plan


def fit(items: list[Item], day: date, now: int, taken: list[Span], until: int = BEDTIME, order: list[str] | None = None,
        since: int = 0, fixed: frozenset[str] = frozenset(), in_order: bool = False) -> Plan:
    """Give what is left a time in what is free of the day, and the next day to what doesn't fit.

    What has a time still to come stays put. order has the codes to place, the first first;
    without it: what was missed, then late and loose tasks by priority. Chores only if they had a time.
    Nothing is placed before since. What is in fixed was given its time by the person: it stays, also before
    since. in_order keeps to the order: nothing goes into a gap before what comes ahead of it.
    """
    taken = list(taken)
    pinned = sorted(i.when.time for i in items if i.code in fixed and i.when.day == day and i.when.time is not None)
    todo = [i for i in items if i.when.day is not None and i.when.day <= day] if order is None else items
    loose = []
    ends: dict[str, int] = {}
    for item in todo:
        ahead = item.when.day == day and item.when.time is not None and item.when.time >= now
        if item.running:
            taken.append((now, now + max(item.when.length - item.spent, 5)))
        elif item.code in fixed:
            if item.when.day == day and item.when.time is not None:
                start, end = item.when.span
                if item.when.minutes is None:
                    # Nobody said how long it takes, so the next thing they gave a time shows when it is over.
                    end = min([end, *(t for t in pinned if t > start)])
                taken.append((start, end))
                ends[item.code] = end
        elif ahead and (order is None or item.code not in order):
            taken.append(item.when.span)
        elif order is None:
            if item.kind == "task" or item.when.time is not None:
                loose.append(item)
        elif item.code in order:
            loose.append(item)
    if order is None:
        loose.sort(key=lambda i: (i.when.day != day or i.when.time is None, i.when.time or 0 if i.when.day == day else 0, -i.priority))
    else:
        loose.sort(key=lambda i: order.index(i.code))
    plan: Plan = {}
    after = _up(max(now, since))
    for item in loose:
        if in_order and order is not None:
            after = max([after, *(_up(ends[c]) for c in order[:order.index(item.code)] if c in ends)])
        start = _free(after, item.when.length, taken)
        if start + item.when.length > until:
            # What was only pulled in from later or someday stays there.
            if item.when.day is not None and item.when.day <= day:
                plan[item.code] = replace(item.when, day=day + timedelta(days=1))
        else:
            plan[item.code] = replace(item.when, day=day, time=start)
            taken.append((start, start + item.when.length))
            ends[item.code] = start + item.when.length
    return plan


def next_day(items: list[Item], day: date) -> Plan:
    """Everything still open on this day or before, to the day after."""
    return {i.code: replace(i.when, day=day + timedelta(days=1)) for i in items if i.when.day is not None and i.when.day <= day and not i.running}
