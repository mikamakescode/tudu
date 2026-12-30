"""Workouts: routines placed on days of the week, and what was done with them.

The plan isn't stored. It is worked out from the routines' weekdays, and a Workout row takes
over from the plan once something happens to that day's workout: started, done, moved to
another day or skipped.
"""

from collections import defaultdict
from datetime import date, timedelta

from fastapi import APIRouter, Depends, HTTPException, Path
from sqlmodel import Session, col, delete, select, update

from . import plants as ai
from . import workout_ai
from .auth import require_auth
from .db import get_session
from .i18n import tr
from .models import User
from .routes import LocalDate, _local_today
from .workout_models import (
    AboutMe,
    ExercisePoint,
    ExerciseProgress,
    KindProgress,
    KindWeek,
    LastTime,
    PlanItem,
    Progress,
    Routine,
    RoutineFields,
    RoutineRead,
    SuggestAsk,
    Suggestion,
    SwapAsk,
    Workout,
    WorkoutAbout,
    WorkoutFields,
    WorkoutRead,
    Workouts,
)

workouts_api = APIRouter(prefix="/api/workouts", dependencies=[Depends(require_auth)])

ONE = timedelta(days=1)
# The plan covers this many days back and ahead, and a missed workout is offered for this long.
WINDOW, MISSED = timedelta(days=28), timedelta(days=6)
WEEKS = 12


class Context:
    """What every endpoint here needs."""

    def __init__(
        self,
        session: Session = Depends(get_session),
        user: User = Depends(require_auth),
        x_local_date: str | None = LocalDate,
    ):
        self.session, self.user, self.today = session, user, _local_today(x_local_date)

    def routine(self, routine_id: int) -> Routine:
        row = self.session.get(Routine, routine_id)
        if row is None or row.user_id != self.user.id:
            raise HTTPException(404, tr("Routine not found"))
        return row

    def workout(self, uid: str) -> Workout | None:
        return self.session.exec(select(Workout).where(Workout.user_id == self.user.id, Workout.uid == uid)).first()

    def done(self) -> list[Workout]:
        """Everything done, oldest first."""
        return list(self.session.exec(
            select(Workout).where(Workout.user_id == self.user.id, Workout.status == "done").order_by(col(Workout.day), col(Workout.id))
        ).all())

    def about(self) -> AboutMe:
        row = self.session.get(WorkoutAbout, self.user.id)
        return AboutMe(**row.model_dump(exclude={"user_id"})) if row else AboutMe()

    def saved(self) -> Workouts:
        self.session.commit()
        return _everything(self)


# ---------- The plan ----------

def _plan(routines: list[Routine], rows: list[Workout], today: date) -> list[PlanItem]:
    first, last = today - WINDOW, today + WINDOW
    items = [PlanItem(**w.model_dump(include=set(PlanItem.model_fields))) for w in rows if first <= w.day <= last]
    taken = {w.uid for w in rows}
    for r in routines:
        for n in range((last - first).days + 1):
            day = first + ONE * n
            uid = f"{r.id}-{day}"
            if str(day.weekday()) in r.days and day >= r.planned_from and uid not in taken:
                items.append(PlanItem(uid=uid, routine_id=r.id, planned_day=day, day=day, status="planned", name=r.name, icon=r.icon, kind=r.kind))
    # The newest day, up to today, on which each routine was done or is still to do.
    newest: dict[int, date] = {}
    for i in items:
        if i.routine_id and i.day <= today and i.status != "skipped":
            newest[i.routine_id] = max(i.day, newest.get(i.routine_id, i.day))
    for i in items:
        open_ = i.status in ("planned", "started")
        i.missed = open_ and today - MISSED <= i.day < today and (i.routine_id is None or newest[i.routine_id] == i.day)
    return sorted(items, key=lambda i: (i.day, i.planned_day or i.day, i.uid))


def _key(name: str) -> str:
    return " ".join(name.lower().split())


def _done_sets(exercise: dict) -> list[dict]:
    return [s for s in exercise.get("sets") or [] if s.get("done")]


def _everything(c: Context) -> Workouts:
    routines = list(c.session.exec(select(Routine).where(Routine.user_id == c.user.id).order_by(col(Routine.id))).all())
    # Rows moved out of the window still hold their place in the plan.
    rows = list(c.session.exec(
        select(Workout).where(
            Workout.user_id == c.user.id,
            (col(Workout.day) >= c.today - WINDOW) | (col(Workout.planned_day) >= c.today - WINDOW),
        )
    ).all())
    exercises: dict[str, list[LastTime]] = defaultdict(list)
    by_routine: dict[str, list[LastTime]] = defaultdict(list)
    for w in reversed(c.done()):
        last = {"uid": w.uid, "day": w.day, "seconds": w.seconds, "metres": w.metres}
        if w.routine_id and len(by_routine[str(w.routine_id)]) < 2:
            by_routine[str(w.routine_id)].append(LastTime(**last))
        for e in w.exercises:
            sets, times = _done_sets(e), exercises[_key(e["name"])]
            if sets and len(times) < 2 and all(t.uid != w.uid for t in times):
                times.append(LastTime(**last, sets=sets))
    return Workouts(
        routines=[RoutineRead(**r.model_dump()) for r in routines],
        plan=_plan(routines, rows, c.today),
        workouts=[WorkoutRead(**w.model_dump()) for w in rows],
        last_exercises={k: v for k, v in exercises.items() if v},
        last_routines=by_routine,
        ai=ai.ai_configured(),
        about=c.about(),
    )


@workouts_api.get("", response_model=Workouts)
def everything(c: Context = Depends()):
    return _everything(c)


# ---------- Routines ----------

@workouts_api.post("/routines", response_model=Workouts, status_code=201)
def add_routines(body: list[RoutineFields], c: Context = Depends()):
    """Add one routine, or a whole suggested week of them."""
    if not 1 <= len(body) <= 20:
        raise HTTPException(422, tr("Send 1 to 20 routines"))
    for r in body:
        c.session.add(Routine(**r.model_dump(), user_id=c.user.id, planned_from=c.today))
    return c.saved()


@workouts_api.put("/routines/{routine_id}", response_model=Workouts)
def update_routine(routine_id: int, body: RoutineFields, c: Context = Depends()):
    routine = c.routine(routine_id)
    if body.days != routine.days:
        routine.planned_from = c.today
    routine.sqlmodel_update(body.model_dump())
    c.session.add(routine)
    return c.saved()


@workouts_api.delete("/routines/{routine_id}", response_model=Workouts)
def delete_routine(routine_id: int, c: Context = Depends()):
    """Deletes the routine and its plans. Workouts already done or begun stay in the history."""
    routine = c.routine(routine_id)
    mine = (col(Workout.user_id) == c.user.id) & (col(Workout.routine_id) == routine.id)
    c.session.exec(delete(Workout).where(mine, col(Workout.status).in_(("planned", "skipped"))))
    c.session.exec(update(Workout).where(mine).values(routine_id=None))
    c.session.delete(routine)
    return c.saved()


# ---------- Suggestions and progress ----------

def _history(c: Context) -> list[str]:
    """The last four weeks in a few words each, for the AI."""
    felt = ("", ", felt easy", ", felt right", ", felt hard")
    lines = []
    for w in [w for w in c.done() if w.day >= c.today - WINDOW][-30:]:
        parts = []
        if w.seconds:
            parts.append(f"{round(w.seconds / 60)} min")
        if w.metres:
            parts.append(f"{w.metres} m")
        for e in w.exercises:
            sets = _done_sets(e)
            if sets:
                parts.append(e["name"] + " " + ", ".join(
                    f"{s['seconds']} s" if e["measure"] == "time" else f"{s['reps']} x {s['weight']:g} kg" if s["weight"] else f"{s['reps']} reps"
                    for s in sets
                ))
        lines.append(f"- {w.day} {w.kind}, {w.name}: {'; '.join(parts) or 'done'}{felt[w.feeling]}")
    return lines


@workouts_api.post("/suggest", response_model=Suggestion)
async def suggest(body: SuggestAsk, c: Context = Depends()):
    """Ask the person's AI server for a week of routines. Saves none of them, only what they say
    about themselves, also when the AI doesn't answer."""
    if body.about is not None:
        c.session.merge(WorkoutAbout(user_id=c.user.id, **body.about.model_dump()))
        c.session.commit()
    try:
        return await workout_ai.suggest(body, c.about(), _history(c))
    except ai.AIError as e:
        raise HTTPException(502, str(e)) from None


@workouts_api.post("/suggest/swap", response_model=RoutineFields)
async def swap(body: SwapAsk, c: Context = Depends()):
    """Another idea for one routine of a suggested plan. Saves nothing."""
    if body.index >= len(body.routines):
        raise HTTPException(422, tr("There is no such routine in the plan"))
    try:
        return await workout_ai.swap(body, body.about or c.about(), _history(c))
    except ai.AIError as e:
        raise HTTPException(502, str(e)) from None


def _best(sets: list[dict]) -> dict:
    return max(sets, key=lambda s: (s["weight"], s["reps"], s["seconds"]))


@workouts_api.get("/progress", response_model=Progress)
def progress(c: Context = Depends()):
    """The best set of each exercise, day by day, and each kind of workout week by week."""
    exercises: dict[str, ExerciseProgress] = {}
    kinds: dict[str, KindProgress] = {}
    first = c.today - ONE * c.today.weekday() - ONE * 7 * (WEEKS - 1)
    for w in c.done():
        k = kinds.setdefault(w.kind, KindProgress(
            kind=w.kind, count=0, seconds=0, metres=0, weeks=[KindWeek(monday=first + ONE * 7 * n) for n in range(WEEKS)],
        ))
        week = (w.day - first).days // 7
        for total in [k] + ([k.weeks[week]] if 0 <= week < WEEKS else []):
            total.count += 1
            total.seconds += w.seconds
            total.metres += w.metres
        for e in w.exercises:
            sets = _done_sets(e)
            if not sets:
                continue
            p = exercises.setdefault(_key(e["name"]), ExerciseProgress(name=e["name"], measure=e["measure"], points=[]))
            if p.measure != e["measure"]:
                # Counted another way from now on, such as push-ups with a weight vest: start afresh.
                p.measure, p.points = e["measure"], []
            p.name = e["name"]
            best = _best(sets)
            point = ExercisePoint(day=w.day, weight=best["weight"], reps=best["reps"], seconds=best["seconds"])
            if p.points and p.points[-1].day == w.day:
                point = max(p.points.pop(), point, key=lambda x: (x.weight, x.reps, x.seconds))
            p.points.append(point)
    return Progress(
        # What was trained most recently comes first.
        exercises=sorted(exercises.values(), key=lambda p: p.points[-1].day, reverse=True),
        kinds=sorted(kinds.values(), key=lambda k: -k.count),
    )


# ---------- Workouts ----------

UID = Path(pattern=r"^[A-Za-z0-9-]{1,64}$")


@workouts_api.put("/log/{uid}", response_model=Workouts)
def write_workout(body: WorkoutFields, uid: str = UID, c: Context = Depends()):
    """Write a workout as it is now: started, done, moved (another day) or skipped."""
    if body.status in ("done", "started") and body.day > c.today:
        raise HTTPException(422, tr("That day hasn't come yet"))
    fields = body.model_dump()
    if body.routine_id is not None:
        routine = c.session.get(Routine, body.routine_id)
        if routine is None or routine.user_id != c.user.id:
            # Deleted while this was written offline: keep what was done all the same.
            fields["routine_id"] = None
    row = c.workout(uid) or Workout(uid=uid, user_id=c.user.id, day=body.day, name=body.name)
    row.sqlmodel_update(fields)
    c.session.add(row)
    return c.saved()


@workouts_api.delete("/log/{uid}", response_model=Workouts)
def delete_workout(uid: str = UID, c: Context = Depends()):
    """Forget what was written. A planned workout goes back to its day in the plan."""
    row = c.workout(uid)
    if row is not None:
        c.session.delete(row)
    return c.saved()


def forget_user_workouts(session: Session, user_id: int) -> None:
    for model in (Workout, Routine, WorkoutAbout):
        session.exec(delete(model).where(col(model.user_id) == user_id))
