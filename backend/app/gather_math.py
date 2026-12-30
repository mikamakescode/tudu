"""What Gather works out from its lists: who can't eat what, when to start cooking, what it all
costs, and who owes whom."""

from datetime import datetime, timedelta

from .i18n import tr
from .models import (
    CategoryTotal,
    CookingStep,
    DietClash,
    Gathering,
    GatheringCost,
    GatheringDish,
    GatheringGuest,
    GatheringSupply,
    GatheringTotals,
    Settlement,
)

# What each diet leaves out, besides the thing it is named after.
_AVOIDS = {
    "vegetarian": {"meat", "pork", "fish", "shellfish"},
    "vegan": {"meat", "pork", "fish", "shellfish", "milk", "egg"},
}


def clashes(dish: GatheringDish, guests: list[GatheringGuest]) -> list[DietClash]:
    has = [c for c in dish.contains.split(",") if c]
    out = []
    for guest in guests:
        if guest.reply == "no":
            continue
        diets = [d for d in guest.diet.split(",") if d]
        avoids = set().union(*({d} | _AVOIDS.get(d, set()) for d in diets))
        bad = [c for c in has if c in avoids]
        if bad:
            out.append(DietClash(name=guest.name, avoids=bad))
    return out


def cooking_plan(g: Gathering, dishes: list[GatheringDish]) -> list[CookingStep]:
    """Counted back from when the food is served: when to start on each dish, and when it goes on the heat."""
    served = g.serve_time or g.start_time
    # Any day will do; only the clock and the number of days before matter.
    noon = datetime(2000, 6, 15)
    table = datetime.combine(noon, datetime.strptime(served, "%H:%M").time()) if served else None
    steps = []

    def step(before: int, text: str, dish: GatheringDish) -> None:
        at = table - timedelta(minutes=before) if table else None
        steps.append(CookingStep(
            before_min=before, text=text, dish_id=dish.id,
            time=f"{at:%H:%M}" if at else None, days_before=(noon.date() - at.date()).days if at else 0,
        ))

    for d in dishes:
        prep, cook, rest = d.prep_min or 0, d.cook_min or 0, d.rest_min or 0
        if prep:
            step(prep + cook + rest, tr("Start on {title}", title=d.title), d)
        if cook:
            step(cook + rest, tr("Cook {title}", title=d.title), d)
        if rest:
            step(rest, tr("{title} is ready to rest or cool", title=d.title), d)
    return sorted(steps, key=lambda s: -s.before_min)


def totals(costs: list[GatheringCost], supplies: list[GatheringSupply]) -> GatheringTotals:
    by: dict[str, CategoryTotal] = {}

    def add(category: str, estimate: float | None, actual: float | None) -> None:
        t = by.setdefault(category, CategoryTotal(category=category))
        t.estimate += estimate or 0
        t.actual += actual or 0
        t.expected += actual if actual is not None else estimate or 0

    paid = 0.0
    for c in costs:
        add(c.category, c.estimate, c.actual)
        price = c.actual if c.actual is not None else c.estimate or 0
        paid += price if c.paid else (c.deposit or 0) if c.deposit_paid else 0
    # Something with a price and a tick has been bought.
    if any(s.cost for s in supplies):
        for s in supplies:
            add(tr("Things to get"), None, s.cost or 0)
            paid += (s.cost or 0) if s.done else 0
    return GatheringTotals(
        expected=round(sum(t.expected for t in by.values()), 2),
        paid=round(paid, 2),
        categories=[CategoryTotal(category=t.category, **{k: round(getattr(t, k), 2) for k in ("expected", "estimate", "actual")}) for t in by.values()],
    )


def settle(costs: list[GatheringCost], supplies: list[GatheringSupply], sharers: list[str]) -> list[Settlement]:
    """The payments that make everyone even, when what was paid is shared equally."""
    if len(sharers) < 2:
        return []
    # In hundredths, so nothing is lost to rounding.
    paid = dict.fromkeys(sharers, 0)
    for c in costs:
        amount = (c.actual if c.actual is not None else c.estimate) if c.paid else c.deposit if c.deposit_paid else None
        if c.paid_by in paid and amount:
            paid[c.paid_by] += round(amount * 100)
    for s in supplies:
        if s.paid_by in paid and s.cost:
            paid[s.paid_by] += round(s.cost * 100)
    each, left = divmod(sum(paid.values()), len(sharers))
    balance = {name: paid[name] - each - (1 if i < left else 0) for i, name in enumerate(sharers)}
    owed = sorted(((b, n) for n, b in balance.items() if b > 0), reverse=True)
    owes = sorted(((-b, n) for n, b in balance.items() if b < 0), reverse=True)
    out = []
    while owed and owes:
        (gets, to), (gives, frm) = owed[0], owes[0]
        amount = min(gets, gives)
        # Less than half a coin isn't worth a payment.
        if amount >= 50:
            out.append(Settlement(from_name=frm, to_name=to, amount=amount / 100))
        owed = sorted([(b, n) for b, n in [(gets - amount, to), *owed[1:]] if b > 0], reverse=True)
        owes = sorted([(b, n) for b, n in [(gives - amount, frm), *owes[1:]] if b > 0], reverse=True)
    return out
