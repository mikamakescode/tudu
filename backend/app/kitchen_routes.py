"""The Kitchen tab: what's for dinner and one shopping list, both kept in PantryNanny.

One person connects their PantryNanny and chooses who else in Tudu uses it. Parties, projects
and SHTF put what they need on the same list (POST /api/kitchen/items).
"""

from datetime import timedelta
from uuid import UUID

from fastapi import APIRouter, Depends, HTTPException
from sqlmodel import Session, col, delete, select

from .auth import require_auth
from .habit_routes import Context as HabitContext
from .i18n import tr
from .kitchen_models import (
    Kitchen,
    Meal,
    MissingAsk,
    PantryConnection,
    PantryGuest,
    PantryLink,
    PantryLogin,
    PantryPeople,
    PantryPerson,
    ShopAdd,
    ShopChange,
    ShopItem,
)
from .models import User
from .pantry import Pantry, PantryError, amount_text, clean_url, plain, read_line, same_name

kitchen_api = APIRouter(prefix="/api/kitchen", dependencies=[Depends(require_auth)])

# The days the apps get, around today.
BACK, AHEAD = 7, 14
# Order of the meals within a day; anything else comes last.
SLOTS = ("breakfast", "lunch", "snack", "dinner")


class Context(HabitContext):
    def link(self) -> PantryLink | None:
        """Your own PantryNanny, or the one someone shares with you."""
        own = self.session.get(PantryLink, self.user.id)
        if own is not None:
            return own
        guest = self.session.get(PantryGuest, self.user.id)
        return self.session.get(PantryLink, guest.owner_id) if guest else None

    def pantry(self) -> Pantry:
        link = self.link()
        if link is None:
            raise HTTPException(409, tr("PantryNanny isn't connected. Connect it in Settings."))
        return Pantry(link.url, link.token)


def _meal(p: Pantry, m: dict) -> Meal:
    recipe = m.get("recipe_id")
    return Meal(
        id=m["id"], day=m["day"], slot=m["slot"],
        title=m.get("recipe_title") or m.get("title") or tr("Something"),
        url=f"{p.url}/recipes/{recipe}" if recipe else "",
        minutes=p.recipe_minutes(recipe) if recipe else None,
        note=m.get("note") or "", cooked=bool(m.get("cooked_at")), missing=m.get("missing_items") or [],
    )


def _item(i: dict) -> ShopItem:
    return ShopItem(
        id=i["id"], name=i["name"], amount=amount_text(i.get("quantity"), i.get("unit")),
        note=i.get("note") or "", store=i.get("store") or "", checked=i["checked"],
    )


def _kitchen(p: Pantry, c: Context, **extra) -> Kitchen:
    meals = [_meal(p, m) for m in p.meals(c.today - timedelta(days=BACK), BACK + AHEAD)]
    meals.sort(key=lambda m: (m.day, SLOTS.index(m.slot) if m.slot in SLOTS else len(SLOTS)))
    return Kitchen(connected=True, url=p.url, meals=meals, items=[_item(i) for i in p.shopping()], **extra)


def _refuse(e: PantryError) -> HTTPException:
    return HTTPException(e.status, str(e))


@kitchen_api.get("", response_model=Kitchen)
def kitchen(c: Context = Depends()):
    link = c.link()
    if link is None:
        return Kitchen()
    try:
        with Pantry(link.url, link.token) as p:
            return _kitchen(p, c)
    except PantryError as e:
        return Kitchen(connected=True, url=link.url, problem=str(e))


# ---------- The shopping list ----------

def _change(c: Context, work) -> Kitchen:
    """Make a change in PantryNanny and answer with everything as it is now."""
    with c.pantry() as p:
        try:
            return _kitchen(p, c, **(work(p) or {}))
        except PantryError as e:
            raise _refuse(e) from None


@kitchen_api.post("/items", response_model=Kitchen, status_code=201)
def add_items(body: ShopAdd, c: Context = Depends()):
    """Put things on the list. What is on it already, by name, isn't added twice."""
    def work(p: Pantry):
        waiting = {same_name(i["name"]) for i in p.shopping() if not i["checked"]}
        added, skipped = [], []
        for line in body.items:
            item = read_line(line.text, line.amount)
            if same_name(item["name"]) in waiting:
                skipped.append(item["name"])
                continue
            note = ", ".join(x for x in (item.pop("note"), plain(body.source)) if x)
            p.call("POST", "/shopping", json={**item, "note": note[:500] or None})
            waiting.add(same_name(item["name"]))
            added.append(item["name"])
        return {"added": added, "skipped": skipped}

    return _change(c, work)


@kitchen_api.post("/items/clear-checked", response_model=Kitchen)
def clear_checked(c: Context = Depends()):
    return _change(c, lambda p: p.call("POST", "/shopping/clear-checked") and None)


@kitchen_api.patch("/items/{item_id}", response_model=Kitchen)
def change_item(item_id: UUID, body: ShopChange, c: Context = Depends()):
    """Tick an item off, or write it differently ("3 l milk")."""
    def work(p: Pantry):
        path = f"/shopping/{item_id}"
        if body.text is not None:
            now = next((i for i in p.shopping() if i["id"] == str(item_id)), None)
            if now is None:
                raise PantryError(tr("That isn't in PantryNanny anymore"), 404)
            item = read_line(body.text)
            fields = {"name": item["name"], "quantity": item["quantity"], "unit": item["unit"]}
            p.call("PATCH", path, json=fields, headers={"If-Match": str(now["version"])})
        if body.checked is not None:
            p.call("PATCH", path, json={"checked": body.checked})

    return _change(c, work)


@kitchen_api.delete("/items/{item_id}", response_model=Kitchen)
def delete_item(item_id: UUID, c: Context = Depends()):
    return _change(c, lambda p: p.call("DELETE", f"/shopping/{item_id}"))


def _listed_for(p: Pantry) -> set[str]:
    """The recipes that things on the list are for: PantryNanny writes their names in the note."""
    return {same_name(x) for i in p.shopping() if not i["checked"] for x in (i.get("note") or "").split(",") if x.strip()}


def _by_recipe(meals: list[dict]) -> dict[str, list[dict]]:
    out: dict[str, list[dict]] = {}
    for m in meals:
        out.setdefault(m["recipe_id"], []).append(m)
    return out


def _servings(p: Pantry, recipe_id: str, meals: list[dict]) -> int | None:
    """How many to buy for when a recipe is planned more than once. None: as the recipe says."""
    if len(meals) == 1:
        return meals[0].get("servings")
    usual = p.call("GET", f"/recipes/{recipe_id}")["servings"]
    return min(100, sum(m.get("servings") or usual for m in meals))


@kitchen_api.post("/missing", response_model=Kitchen)
def add_missing(body: MissingAsk, c: Context = Depends()):
    """Put what the planned meals need, and the house lacks, on the list. PantryNanny works it out."""
    def work(p: Pantry):
        meals = [m for m in p.meals(body.start, body.days) if m.get("recipe_id")]
        if body.meal_id is not None:
            meals = [m for m in meals if m["id"] == str(body.meal_id)]
            if not meals:
                raise PantryError(tr("That isn't in PantryNanny anymore"), 404)
        else:
            meals = [m for m in meals if not m.get("cooked_at")]
            listed = _listed_for(p)
            fresh = [m for m in meals if same_name(m["recipe_title"] or "") not in listed]
            if len(fresh) == len(meals):
                # Best: PantryNanny adds up all the meals and takes off what is in the house once.
                done = p.call("POST", "/meal-plan/shopping", json=body.model_dump(mode="json", exclude={"meal_id"}))
                return {"added": done["added"], "skipped": done["skipped"]}
            # Some meals are on the list already. Asked for all of them, it would add those again.
            meals = fresh
        added, skipped = [], []
        for recipe_id, same in _by_recipe(meals).items():
            done = p.call("POST", f"/recipes/{recipe_id}/shopping", json={"servings": _servings(p, recipe_id, same)})
            added += [x for x in done["added"] if x not in added]
            skipped += done["skipped"]
        return {"added": added, "skipped": skipped}

    return _change(c, work)


# ---------- Connecting ----------

def _connection(c: Context) -> PantryConnection:
    link = c.link()
    if link is None:
        return PantryConnection()
    if link.user_id != c.user.id:
        owner = c.session.get(User, link.user_id)
        return PantryConnection(household=link.household, shared_by=owner.username if owner else "")
    guests = set(c.session.exec(select(PantryGuest.user_id).where(PantryGuest.owner_id == c.user.id)).all())
    own = set(c.session.exec(select(PantryLink.user_id)).all())
    people = c.session.exec(select(User).where(User.id != c.user.id).order_by(col(User.username))).all()
    return PantryConnection(
        url=link.url, username=link.username, household=link.household,
        people=[PantryPerson(id=u.id, username=u.username, shared=u.id in guests, own=u.id in own) for u in people],
    )


def _hand_back(link: PantryLink) -> None:
    """Log Tudu out of PantryNanny. If that can't be reached, forgetting the token has to do."""
    try:
        with Pantry(link.url, link.token) as p:
            p.call("POST", "/auth/logout")
    except PantryError:
        pass


@kitchen_api.get("/connection", response_model=PantryConnection)
def connection(c: Context = Depends()):
    return _connection(c)


@kitchen_api.post("/connection", response_model=PantryConnection)
def connect(body: PantryLogin, c: Context = Depends()):
    try:
        url = clean_url(body.url)
        with Pantry(url) as p:
            login = p.log_in(body.username.strip(), body.password)
    except PantryError as e:
        raise _refuse(e) from None
    old = c.session.get(PantryLink, c.user.id)
    if old is not None:
        _hand_back(old)
    link = old or PantryLink(user_id=c.user.id, url=url, token="")
    link.url, link.token = url, login["token"]
    link.username = body.username.strip()
    link.household = (((login.get("me") or {}).get("household") or {}).get("name") or "")[:200]
    c.session.add(link)
    c.session.commit()
    return _connection(c)


def _own(c: Context) -> PantryLink:
    link = c.session.get(PantryLink, c.user.id)
    if link is None:
        raise HTTPException(404, tr("You haven't connected PantryNanny"))
    return link


@kitchen_api.put("/connection/people", response_model=PantryConnection)
def share(body: PantryPeople, c: Context = Depends()):
    """Choose who else sees the dinners and uses the shopping list."""
    _own(c)
    wanted = set(c.session.exec(select(User.id).where(col(User.id).in_(body.user_ids), User.id != c.user.id)).all())
    for guest in c.session.exec(select(PantryGuest).where(PantryGuest.owner_id == c.user.id)).all():
        if guest.user_id not in wanted:
            c.session.delete(guest)
    for user_id in wanted:
        guest = c.session.get(PantryGuest, user_id)
        if guest is None:
            c.session.add(PantryGuest(user_id=user_id, owner_id=c.user.id))
        elif guest.owner_id != c.user.id:
            raise HTTPException(409, tr("Someone else already shares their PantryNanny with that person"))
    c.session.commit()
    return _connection(c)


@kitchen_api.delete("/connection", response_model=PantryConnection)
def disconnect(c: Context = Depends()):
    """Nothing is deleted in PantryNanny."""
    link = _own(c)
    _hand_back(link)
    forget_user_kitchen(c.session, c.user.id, guest=False)
    c.session.commit()
    return _connection(c)


def forget_user_kitchen(session: Session, user_id: int, guest: bool = True) -> None:
    session.exec(delete(PantryGuest).where(col(PantryGuest.owner_id) == user_id))
    if guest:
        session.exec(delete(PantryGuest).where(col(PantryGuest.user_id) == user_id))
    session.exec(delete(PantryLink).where(col(PantryLink.user_id) == user_id))
