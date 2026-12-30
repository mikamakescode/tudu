"""A copy of everything, made every night, and kept for a few weeks.

One backup is one zip file: the database plus the pictures and files in the data folder.
Each is opened and checked before it counts. `python -m app.restore` puts one back
(see docs/backup.md).
"""

import asyncio
import logging
import os
import re
import shutil
import sqlite3
import tempfile
import threading
import zipfile
from datetime import datetime, timedelta, timezone
from pathlib import Path

from fastapi import APIRouter, Depends, HTTPException
from fastapi.responses import FileResponse
from sqlmodel import Session, SQLModel, select

from . import db, push
from .auth import require_admin
from .config import settings
from .i18n import tr
from .models import User

log = logging.getLogger("tudu")

DB_NAME = "tudu.db"
KEEP_DAYS, KEEP_WEEKS = 7, 4
CHECK_EVERY_SEC = 15 * 60
# Not before this hour (UTC), so the copy is made in the night in Europe.
FROM_HOUR = 2
# Files that can be fetched again, or that belong to the database and are copied with it.
SKIP = {"aspca-cats.json"}

_NAME = re.compile(r"^tudu-(\d{8}-\d{6})\.zip$")
_lock = threading.Lock()
# Why the last attempt failed; empty when it went well.
last_error = ""
_warned_on: str | None = None


class BackupError(Exception):
    pass


class BackupRead(SQLModel):
    name: str
    made_at: datetime
    size: int


class BackupStatus(SQLModel):
    backups: list[BackupRead]
    error: str


def _now() -> datetime:
    return datetime.now(timezone.utc)


def folder() -> Path:
    return settings.backup_dir or settings.data_dir / "backups"


def made_at(path: Path) -> datetime:
    return datetime.strptime(_NAME.match(path.name).group(1), "%Y%m%d-%H%M%S").replace(tzinfo=timezone.utc)


def all_backups() -> list[Path]:
    """Newest first."""
    try:
        found = [p for p in folder().iterdir() if _NAME.match(p.name)]
    except FileNotFoundError:
        return []
    return sorted(found, key=lambda p: p.name, reverse=True)


def _files() -> list[Path]:
    """Pictures and other files in the data folder, without the database and the backups."""
    root, skip_dir = settings.data_dir, folder().resolve()
    out = []
    for base, dirs, names in os.walk(root):
        here = Path(base)
        dirs[:] = [d for d in dirs if (here / d).resolve() != skip_dir and not d.startswith("before-restore-")]
        for n in names:
            if here == root and (n in SKIP or ".db" in n):
                continue
            out.append(here / n)
    return out


def _count(con: sqlite3.Connection, table: str) -> int:
    try:
        return con.execute(f'SELECT count(*) FROM "{table}"').fetchone()[0]
    except sqlite3.OperationalError:  # a backup from before this table existed
        return 0


def check(path: Path) -> dict[str, int]:
    """Open a backup as a restore would. Returns how much is in it, or raises BackupError."""
    try:
        with zipfile.ZipFile(path) as z, tempfile.TemporaryDirectory(dir=path.parent) as tmp:
            bad = z.testzip()
            if bad:
                raise BackupError(tr("{bad} in it is damaged", bad=bad))
            z.extract(DB_NAME, tmp)
            con = sqlite3.connect(Path(tmp) / DB_NAME)
            try:
                result = con.execute("PRAGMA integrity_check").fetchone()[0]
                if result != "ok":
                    raise BackupError(tr("the database in it is damaged: {result}", result=result))
                counts = {t: _count(con, t) for t in ("user", "task", "project", "note", "goal")}
            finally:
                con.close()
            counts["files"] = len(z.namelist()) - 1
    except (zipfile.BadZipFile, KeyError, sqlite3.DatabaseError, OSError) as e:
        raise BackupError(tr("it can't be opened: {n}", n=e)) from e
    if not counts["user"]:
        raise BackupError(tr("there are no accounts in it"))
    return counts


def make() -> Path:
    """Make a backup now, check it, and tidy up old ones."""
    global last_error
    with _lock:
        try:
            path = _make()
        except (BackupError, OSError, sqlite3.Error, zipfile.BadZipFile) as e:
            last_error = str(e)
            log.error("Backup failed: %s", e)
            raise BackupError(last_error) from e
        last_error = ""
        prune()
        log.info("Backup made: %s", path)
        return path


def _make() -> Path:
    out = folder()
    out.mkdir(parents=True, exist_ok=True)
    files = _files()
    source = Path(db.engine.url.database)
    size = source.stat().st_size
    # The copy of the database, the zip, and the database once more while checking.
    need = 3 * size + sum(f.stat().st_size for f in files if f.exists())
    if shutil.disk_usage(out).free < need:
        raise BackupError(tr("Not enough free space: a backup needs up to {need} MB", need=need // 1000000 + 1))
    final = out / f"tudu-{_now():%Y%m%d-%H%M%S}.zip"
    with tempfile.TemporaryDirectory(dir=out, prefix=".making-") as tmp:
        copy, part = Path(tmp) / DB_NAME, Path(tmp) / "part.zip"
        # SQLite's own backup: a whole copy, even while people are using TUDU.
        src, dst = sqlite3.connect(source), sqlite3.connect(copy)
        try:
            src.backup(dst)
        finally:
            dst.close()
            src.close()
        # It holds everyone's data and passwords, so only the owner of the files may read it.
        os.close(os.open(part, os.O_CREAT | os.O_WRONLY, 0o600))
        with zipfile.ZipFile(part, "w", zipfile.ZIP_DEFLATED, compresslevel=6, strict_timestamps=False) as z:
            z.write(copy, DB_NAME)
            for f in files:
                try:
                    # Pictures don't get smaller, so they are stored as they are.
                    z.write(f, f.relative_to(settings.data_dir).as_posix(), zipfile.ZIP_STORED)
                except FileNotFoundError:
                    pass  # deleted a moment ago
        check(part)
        part.replace(final)
    return final


def prune() -> None:
    """Keep the newest of each of the last 7 days that have one, and of the last 4 weeks."""
    days: dict = {}
    weeks: dict = {}
    for p in all_backups():
        d = made_at(p).date()
        days.setdefault(d, p)
        weeks.setdefault(d.isocalendar()[:2], p)
    keep = set(list(days.values())[:KEEP_DAYS]) | set(list(weeks.values())[:KEEP_WEEKS])
    for p in all_backups():
        if p not in keep:
            p.unlink(missing_ok=True)


def is_due(now: datetime) -> bool:
    newest = next(iter(all_backups()), None)
    if newest is None:
        return True
    made = made_at(newest)
    return now - made >= timedelta(days=1) or (made.date() < now.date() and now.hour >= FROM_HOUR)


def run_if_due() -> None:
    global _warned_on
    now = _now()
    if not is_due(now):
        return
    try:
        make()
    except BackupError as e:
        # Tell the admins once a day; TUDU keeps trying.
        if _warned_on != now.date().isoformat():
            _warned_on = now.date().isoformat()
            why = str(e)[:200]
            with Session(db.engine) as session:
                for user in session.exec(select(User).where(User.is_admin == True)).all():  # noqa: E712
                    push.send_to(session, user.id, lambda: {
                        "title": tr("Last night's backup didn't work"), "body": why,
                        "tag": "backup", "url": "#/settings/backups",
                    })


async def run_forever() -> None:
    while True:
        try:
            await asyncio.to_thread(run_if_due)
        except Exception:
            log.exception("Backup check failed")
        await asyncio.sleep(CHECK_EVERY_SEC)


# ---------- Settings > Backups, for admins ----------

backup_api = APIRouter(prefix="/api/backups", dependencies=[Depends(require_admin)])


@backup_api.get("", response_model=BackupStatus)
def list_backups():
    return BackupStatus(
        backups=[BackupRead(name=p.name, made_at=made_at(p), size=p.stat().st_size) for p in all_backups()],
        error=last_error,
    )


@backup_api.post("", response_model=BackupStatus, status_code=201)
def back_up_now():
    try:
        make()
    except BackupError as e:
        raise HTTPException(507, tr("The backup didn't work. {n}", n=e))
    return list_backups()


@backup_api.get("/{name}")
def download_backup(name: str):
    path = next((p for p in all_backups() if p.name == name), None)
    if path is None:
        raise HTTPException(404, tr("That backup is gone"))
    return FileResponse(path, media_type="application/zip", filename=name, headers={"Cache-Control": "no-store"})
