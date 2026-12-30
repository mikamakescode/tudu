"""Talks to PantryNanny, a separate app for the pantry, recipes, meal plan and shopping list.

Nothing from it is kept here: Tudu shows what PantryNanny has, and changes are made there.
Its API is described in docs/api-contract.md of https://github.com/icewall905/pantrynanny.
"""

import re
import time
from datetime import date
from typing import Any
from urllib.parse import urlsplit

import httpx

from .i18n import N_, tr

# Tests swap this for an httpx.MockTransport.
transport: httpx.BaseTransport | None = None

TIMEOUT = httpx.Timeout(12, connect=5)
UNREACHABLE = N_("Couldn't reach PantryNanny. Is it running?")
LOGIN_AGAIN = N_("PantryNanny wants you to log in again. Connect it again in Settings.")

# How long a recipe took to make rarely changes: remembered this long, by (address, recipe id).
KEEP_SEC = 3600
_minutes: dict[tuple[str, str], tuple[float, int | None]] = {}


class PantryError(Exception):
    """A problem to tell the person about. The status is Tudu's own answer: never 401, which
    would log them out of Tudu."""

    def __init__(self, message: str, status: int = 502):
        super().__init__(message)
        self.status = status


def clean_url(url: str) -> str:
    """The address of PantryNanny itself, from whatever page of it was pasted."""
    url = url.strip()
    if "://" not in url:
        url = "https://" + url
    try:
        parts = urlsplit(url)
        host = parts.hostname
        port = parts.port
    except ValueError:
        host = port = None
    if not host or parts.scheme not in ("http", "https"):
        raise PantryError(tr("That isn't a web address"), 422)
    host = f"[{host}]" if ":" in host else host
    return f"{parts.scheme}://{host}" + (f":{port}" if port else "")


class Pantry:
    def __init__(self, url: str, token: str = ""):
        self.url = url
        self.client = httpx.Client(
            base_url=url + "/api",
            headers={"Authorization": f"Bearer {token}"} if token else {},
            timeout=TIMEOUT,
            transport=transport,
        )

    def __enter__(self) -> "Pantry":
        return self

    def __exit__(self, *_) -> None:
        self.client.close()

    def call(self, method: str, path: str, **kwargs) -> Any:
        try:
            res = self.client.request(method, path, **kwargs)
        except (httpx.HTTPError, httpx.InvalidURL):
            raise PantryError(tr(UNREACHABLE)) from None
        if res.is_redirect:
            raise PantryError(tr("That address leads on to {get}. Use that one instead.", get=res.headers.get('location', 'another one')[:200]))
        if res.status_code == 401:
            raise PantryError(tr(LOGIN_AGAIN))
        if res.status_code == 404:
            raise PantryError(tr("That isn't in PantryNanny anymore"), 404)
        if res.status_code == 409:
            raise PantryError(tr("Someone changed that just now. Look again and retry."), 409)
        if res.status_code == 429:
            raise PantryError(tr("PantryNanny says: too many tries. Wait five minutes."))
        if res.status_code == 204:
            return None
        try:
            data = res.json()
        except ValueError:
            raise PantryError(tr("There doesn't seem to be a PantryNanny at that address")) from None
        if not res.is_success:
            detail = data.get("detail") if isinstance(data, dict) else None
            raise PantryError(tr("PantryNanny says: {detail}", detail=detail or res.status_code)[:300])
        return data

    def log_in(self, username: str, password: str) -> dict:
        """A token for Tudu, and who it belongs to. The password isn't kept."""
        try:
            data = self.call("POST", "/auth/token", json={
                "username": username, "password": password, "device_name": "Tudu", "platform": "tudu",
            })
        except PantryError as e:
            if str(e) == tr(LOGIN_AGAIN):
                raise PantryError(tr("PantryNanny doesn't know that user name and password"), 422) from None
            if e.status == 404:
                raise PantryError(tr("There doesn't seem to be a PantryNanny at that address")) from None
            raise
        if not isinstance(data, dict) or not data.get("token"):
            raise PantryError(tr("There doesn't seem to be a PantryNanny at that address"))
        return data

    def meals(self, start: date, days: int) -> list[dict]:
        return self.call("GET", "/meal-plan", params={"start": start.isoformat(), "days": days})

    def shopping(self) -> list[dict]:
        return self.call("GET", "/shopping")

    def recipe_minutes(self, recipe_id: str) -> int | None:
        key = (self.url, recipe_id)
        now = time.monotonic()
        known = _minutes.get(key)
        if known and now - known[0] < KEEP_SEC:
            return known[1]
        try:
            minutes = self.call("GET", f"/recipes/{recipe_id}").get("minutes")
        except PantryError:
            return None
        if len(_minutes) > 500:
            _minutes.clear()
        _minutes[key] = (now, minutes)
        return minutes


# ---------- "2 l milk" ----------

# What people write, and what PantryNanny calls it.
UNITS = {
    "kg": "kg", "g": "g", "gr": "g", "l": "l", "dl": "dl", "cl": "cl", "ml": "ml",
    "pcs": "pcs", "stk": "pcs", "x": "pcs", "pk": "pkg", "pkg": "pkg", "pakke": "pkg", "pakker": "pkg",
}
_NUMBER = r"(\d{1,6}(?:[.,]\d{1,3})?)"
_UNIT = "(" + "|".join(sorted(UNITS, key=len, reverse=True)) + r")\.?"
_LINE = re.compile(rf"^{_NUMBER}(?:\s*{_UNIT})?\s+(\S.*)$", re.I)
_AMOUNT = re.compile(rf"^{_NUMBER}(?:\s*{_UNIT})?$", re.I)
# Tudu's own painted emoji are ":name:" in text, which means nothing in PantryNanny.
_OWN_EMOJI = re.compile(r"\s*:[a-z0-9_]{1,29}:")


def plain(text: str) -> str:
    return " ".join(_OWN_EMOJI.sub("", text).split())


def _measure(number: str, unit: str | None) -> dict:
    return {"quantity": float(number.replace(",", ".")), "unit": UNITS[unit.lower()] if unit else None}


def read_line(text: str, amount: str = "") -> dict:
    """What to send for a line such as "2 l milk", or "milk" with the amount "2 l" beside it.
    An amount PantryNanny can't count, such as "a handful", goes in the note."""
    name = plain(text) or text.strip()
    amount = plain(amount)
    out: dict[str, Any] = {"quantity": 1.0, "unit": None, "note": ""}
    if amount:
        m = _AMOUNT.match(amount)
        if m and float(m[1].replace(",", ".")) > 0:
            out.update(_measure(m[1], m[2]))
        else:
            out["note"] = amount
    else:
        m = _LINE.match(name)
        if m and float(m[1].replace(",", ".")) > 0:
            out.update(_measure(m[1], m[2]))
            name = m[3]
    return {"name": name[:200].strip(), **out}


def amount_text(quantity: float | None, unit: str | None) -> str:
    """2 and "l" -> "2 l". One of something needs no number."""
    if quantity is None:
        return ""
    number = f"{quantity:.3f}".rstrip("0").rstrip(".")
    if unit in (None, "", "pcs"):
        return "" if number == "1" else number
    return f"{number} {unit}"


def same_name(name: str) -> str:
    return " ".join(name.casefold().split())
