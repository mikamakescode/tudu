"""Habits, and the stars, rewards and trophies that come with them.

A habit belongs to someone in the family (Person), who needs no account. Each day it is
ticked, for the target or for the bad-day floor, puts one star in that person's jar. Stars
are spent on rewards; each reward also leaves a trophy, which stays.

There are no streaks: "24 of 30 days" goes down a little after a missed day, never to zero.
"""

from datetime import date, timedelta
from threading import Lock

from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy import func
from sqlmodel import Session, col, delete, select, update

from .auth import require_auth
from .db import get_session
from .habit_models import (
    Family,
    Habit,
    HabitBreak,
    HabitCreate,
    HabitDay,
    HabitDaySet,
    HabitRead,
    HabitStats,
    HabitUpdate,
    MonthRate,
    Person,
    PersonFields,
    PersonRead,
    PersonUpdate,
    Rate,
    Reward,
    RewardCreate,
    RewardRead,
    RewardUpdate,
    Star,
    StarRead,
    Trophy,
    TrophyRead,
)
from .i18n import N_, renamed, shown, tr
from .models import User
from .routes import LocalDate, _local_today

habits_api = APIRouter(prefix="/api", dependencies=[Depends(require_auth)])

WINDOW, RECENT = 30, 100
ONE = timedelta(days=1)


# ---------- Counting ----------

class Counter:
    """Counts the days one habit was planned and done."""

    def __init__(self, habit: Habit, done: dict[date, str], breaks: list[HabitBreak], today: date):
        self.habit, self.done, self.breaks, self.today = habit, done, breaks, today

    def _open(self, day: date) -> bool:
        h = self.habit
        if day in self.done:
            return True
        if day < h.started_on or (h.paused_on and day >= h.paused_on):
            return False
        return not any(b.first <= day <= b.last for b in self.breaks)

    def rate(self, first: date, last: date, weekday: int | None = None) -> Rate:
        first, last = max(first, self.habit.started_on), min(last, self.today)
        days = [first + ONE * n for n in range((last - first).days + 1)]
        if weekday is not None:
            days = [d for d in days if d.weekday() == weekday]
        shown = sum(d in self.done for d in days)
        days = [d for d in days if self._open(d)]
        if self.habit.per_week:
            # 3 times a week over 30 days is 13 times.
            due = round(len(days) * self.habit.per_week / 7) if weekday is None else 0
        else:
            due = sum(str(d.weekday()) in self.habit.days for d in days)
        if weekday is None or not self.habit.per_week:
            due = max(due, shown)  # extra days are welcome, but it never says "8 of 7"
        return Rate(shown=shown, due=due)

    def wanted(self) -> bool:
        """Planned for today, and not done yet. "3 times a week" is over once it was done three times."""
        if self.today in self.done or not self._open(self.today):
            return False
        if not self.habit.per_week:
            return str(self.today.weekday()) in self.habit.days
        monday = self.today - ONE * self.today.weekday()
        return sum(monday <= d <= self.today for d in self.done) < self.habit.per_week


def _done(session: Session, habit: Habit) -> dict[date, str]:
    return dict(session.exec(select(HabitDay.day, HabitDay.level).where(HabitDay.habit_id == habit.id)).all())


def _counter(session: Session, habit: Habit, today: date) -> Counter:
    breaks = session.exec(select(HabitBreak).where(HabitBreak.habit_id == habit.id)).all()
    return Counter(habit, _done(session, habit), list(breaks), today)


# ---------- Everything at once ----------

_making_me = Lock()
ME = N_("Me")


def _me(session: Session, user: User) -> None:
    """Everyone starts with themselves in the family."""
    mine = select(Person.id).where(Person.user_id == user.id, Person.is_me == True)  # noqa: E712
    if session.exec(mine).first() is None:
        # An app asks for habits and cleaning at the same moment; only one of them makes the person.
        with _making_me:
            session.rollback()
            if session.exec(mine).first() is None:
                session.add(Person(user_id=user.id, name=ME, is_me=True))
                session.commit()


def _family(session: Session, user: User, today: date) -> Family:
    _me(session, user)
    jars = dict(session.exec(
        select(Star.person_id, func.sum(Star.amount)).where(Star.user_id == user.id).group_by(Star.person_id)
    ).all())
    people = session.exec(
        select(Person).where(Person.user_id == user.id).order_by(col(Person.is_me).desc(), col(Person.sort_order), col(Person.id))
    ).all()
    habits = []
    for h in session.exec(select(Habit).where(Habit.user_id == user.id).order_by(col(Habit.sort_order), col(Habit.id))).all():
        c = _counter(session, h, today)
        since = today - ONE * RECENT
        habits.append(HabitRead(
            **h.model_dump(), paused=h.paused_on is not None, rate=c.rate(today - ONE * (WINDOW - 1), today),
            recent={d.isoformat(): level for d, level in sorted(c.done.items()) if d > since},
        ))
    rewards = session.exec(select(Reward).where(Reward.user_id == user.id).order_by(col(Reward.price), col(Reward.id))).all()
    trophies = session.exec(select(Trophy).where(Trophy.user_id == user.id).order_by(col(Trophy.day).desc(), col(Trophy.id).desc())).all()
    return Family(
        people=[PersonRead(**p.model_dump() | {"name": shown(p.name, ME)}, stars=int(jars.get(p.id) or 0)) for p in people],
        habits=habits,
        rewards=[RewardRead(**r.model_dump()) for r in rewards],
        trophies=[TrophyRead(**t.model_dump()) for t in trophies],
    )


class Context:
    """What every endpoint here needs."""

    def __init__(
        self,
        session: Session = Depends(get_session),
        user: User = Depends(require_auth),
        x_local_date: str | None = LocalDate,
    ):
        self.session, self.user, self.today = session, user, _local_today(x_local_date)

    def get(self, model, row_id: int, what: str):
        row = self.session.get(model, row_id)
        if row is None or row.user_id != self.user.id:
            raise HTTPException(404, tr("{what} not found", what=tr(what)))
        return row

    def saved(self) -> Family:
        self.session.commit()
        return _family(self.session, self.user, self.today)


@habits_api.get("/habits", response_model=Family)
def family(c: Context = Depends()):
    return _family(c.session, c.user, c.today)


# ---------- People ----------

@habits_api.post("/family", response_model=Family, status_code=201)
def add_person(body: PersonFields, c: Context = Depends()):
    c.session.add(Person(**body.model_dump(), user_id=c.user.id))
    return c.saved()


@habits_api.patch("/family/{person_id}", response_model=Family)
def update_person(person_id: int, body: PersonUpdate, c: Context = Depends()):
    person = c.get(Person, person_id, N_("Person"))
    changes = body.model_dump(exclude_none=True)
    if "name" in changes:
        changes["name"] = renamed(changes["name"], person.name, ME)
    person.sqlmodel_update(changes)
    c.session.add(person)
    return c.saved()


@habits_api.delete("/family/{person_id}", response_model=Family)
def remove_person(person_id: int, c: Context = Depends()):
    """Removes someone with everything of theirs: habits, stars, rewards and trophies."""
    person = c.get(Person, person_id, N_("Person"))
    if person.is_me:
        raise HTTPException(409, tr("You can't remove yourself"))
    habits = select(Habit.id).where(Habit.person_id == person.id)
    for model in (HabitDay, HabitBreak):
        c.session.exec(delete(model).where(col(model.habit_id).in_(habits)))
    for model in (Habit, Star, Reward, Trophy):
        c.session.exec(delete(model).where(col(model.person_id) == person.id))
    c.session.delete(person)
    return c.saved()


# ---------- Habits ----------

def _sum_steps(habit: Habit) -> None:
    """A habit with steps takes as long as they do together."""
    if habit.steps:
        habit.minutes = sum(step["minutes"] for step in habit.steps)


@habits_api.post("/habits", response_model=Family, status_code=201)
def add_habit(body: HabitCreate, c: Context = Depends()):
    c.get(Person, body.person_id, "Person")
    last = c.session.exec(select(func.max(Habit.sort_order)).where(Habit.user_id == c.user.id)).one()
    habit = Habit(**body.model_dump(), user_id=c.user.id, started_on=c.today, sort_order=(last or 0) + 1)
    _sum_steps(habit)
    c.session.add(habit)
    return c.saved()


@habits_api.patch("/habits/{habit_id}", response_model=Family)
def update_habit(habit_id: int, body: HabitUpdate, c: Context = Depends()):
    habit = c.get(Habit, habit_id, N_("Habit"))
    changes = body.model_dump(exclude_none=True)
    paused = changes.pop("paused", None)
    if changes.get("remind_at", habit.remind_at) != habit.remind_at:
        habit.reminded_on = None
    habit.sqlmodel_update(changes)
    _sum_steps(habit)
    if paused and habit.paused_on is None:
        habit.paused_on = c.today
    elif paused is False and habit.paused_on is not None:
        if habit.paused_on < c.today:
            c.session.add(HabitBreak(user_id=c.user.id, habit_id=habit.id, first=habit.paused_on, last=c.today - ONE))
        habit.paused_on = None
    c.session.add(habit)
    return c.saved()


@habits_api.delete("/habits/{habit_id}", response_model=Family)
def delete_habit(habit_id: int, c: Context = Depends()):
    """Deletes the habit and its days. The stars it earned stay in the jar."""
    habit = c.get(Habit, habit_id, N_("Habit"))
    c.session.exec(update(Star).where(col(Star.habit_id) == habit.id).values(habit_id=None))
    for model in (HabitDay, HabitBreak):
        c.session.exec(delete(model).where(col(model.habit_id) == habit.id))
    c.session.delete(habit)
    return c.saved()


@habits_api.put("/habits/{habit_id}/days/{day}", response_model=Family)
def set_day(habit_id: int, day: date, body: HabitDaySet, c: Context = Depends()):
    """Tick a day for the target or the floor, or untick it. Sending the same again changes nothing."""
    habit = c.get(Habit, habit_id, N_("Habit"))
    if day > c.today:
        raise HTTPException(422, tr("That day hasn't come yet"))
    if day < c.today - timedelta(days=366):
        raise HTTPException(422, tr("That's more than a year ago"))
    row = c.session.exec(select(HabitDay).where(HabitDay.habit_id == habit.id, HabitDay.day == day)).first()
    if body.level is None:
        if row is not None:
            c.session.delete(row)
            c.session.exec(delete(Star).where(col(Star.habit_id) == habit.id, col(Star.day) == day))
    elif row is not None:
        row.level = body.level
        c.session.add(row)
    else:
        c.session.add(HabitDay(user_id=c.user.id, habit_id=habit.id, day=day, level=body.level))
        c.session.add(Star(user_id=c.user.id, person_id=habit.person_id, amount=1, day=day, text=habit.title, habit_id=habit.id))
        if day < habit.started_on:
            habit.started_on = day
            c.session.add(habit)
    return c.saved()


@habits_api.get("/habits/{habit_id}/stats", response_model=HabitStats)
def habit_stats(habit_id: int, c: Context = Depends()):
    habit = c.get(Habit, habit_id, N_("Habit"))
    counter = _counter(c.session, habit, c.today)
    months = []
    first = c.today.replace(day=1)
    for _ in range(12):
        if (first + timedelta(days=31)).replace(day=1) <= habit.started_on:
            break
        last = (first + timedelta(days=31)).replace(day=1) - ONE
        months.append(MonthRate(month=f"{first:%Y-%m}", **counter.rate(first, last).model_dump()))
        first = (first - ONE).replace(day=1)
    year = c.today - timedelta(days=364)
    return HabitStats(
        total=len(counter.done),
        target=sum(level == "target" for level in counter.done.values()),
        months=months[::-1],
        weekdays=[counter.rate(year, c.today, weekday=n) for n in range(7)],
    )


# ---------- Stars, rewards and trophies ----------

@habits_api.get("/family/{person_id}/stars", response_model=list[StarRead])
def star_list(person_id: int, c: Context = Depends()):
    """What went in and out of the jar, newest first."""
    person = c.get(Person, person_id, N_("Person"))
    rows = c.session.exec(
        select(Star).where(Star.person_id == person.id).order_by(col(Star.day).desc(), col(Star.id).desc()).limit(200)
    ).all()
    return [StarRead(**s.model_dump()) for s in rows]


@habits_api.post("/rewards", response_model=Family, status_code=201)
def add_reward(body: RewardCreate, c: Context = Depends()):
    c.get(Person, body.person_id, "Person")
    c.session.add(Reward(**body.model_dump(), user_id=c.user.id))
    return c.saved()


@habits_api.patch("/rewards/{reward_id}", response_model=Family)
def update_reward(reward_id: int, body: RewardUpdate, c: Context = Depends()):
    reward = c.get(Reward, reward_id, N_("Reward"))
    reward.sqlmodel_update(body.model_dump(exclude_none=True))
    c.session.add(reward)
    return c.saved()


@habits_api.delete("/rewards/{reward_id}", response_model=Family)
def delete_reward(reward_id: int, c: Context = Depends()):
    c.session.delete(c.get(Reward, reward_id, N_("Reward")))
    return c.saved()


@habits_api.post("/rewards/{reward_id}/claim", response_model=Family, status_code=201)
def claim_reward(reward_id: int, c: Context = Depends()):
    """Spend the stars on it. The trophy goes on the shelf, and the reward can be earned again."""
    reward = c.get(Reward, reward_id, N_("Reward"))
    jar = c.session.exec(select(func.sum(Star.amount)).where(Star.person_id == reward.person_id)).one() or 0
    if jar < reward.price:
        short = reward.price - jar
        raise HTTPException(409, tr("1 more star to go") if short == 1 else tr("{n} more stars to go", n=short))
    trophy = Trophy(
        user_id=c.user.id, person_id=reward.person_id, title=reward.trophy or reward.title,
        icon=reward.icon, reward=reward.title, day=c.today,
    )
    c.session.add(trophy)
    c.session.flush()
    c.session.add(Star(
        user_id=c.user.id, person_id=reward.person_id, amount=-reward.price, day=c.today, text=reward.title, trophy_id=trophy.id,
    ))
    return c.saved()


@habits_api.post("/trophies/{trophy_id}/undo", response_model=Family)
def undo_claim(trophy_id: int, c: Context = Depends()):
    """Hand the reward back: the stars return to the jar and the trophy goes."""
    trophy = c.get(Trophy, trophy_id, N_("Trophy"))
    c.session.exec(delete(Star).where(col(Star.trophy_id) == trophy.id))
    c.session.delete(trophy)
    return c.saved()


def forget_user_habits(session: Session, user_id: int) -> None:
    for model in (HabitDay, HabitBreak, Star, Trophy, Reward, Habit, Person):
        session.exec(delete(model).where(col(model.user_id) == user_id))
