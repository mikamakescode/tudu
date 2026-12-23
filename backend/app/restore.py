"""Look at the backups, test one, or put one back. Run it on the server:

    docker compose run --rm tudu python -m app.restore            list them
    docker compose run --rm tudu python -m app.restore --test     try out the newest; changes nothing
    docker compose run --rm tudu python -m app.restore <name>     put this one back (stop TUDU first)

What is there now is moved aside to a before-restore-... folder, never deleted.
"""

import shutil
import sqlite3
import sys
import tempfile
import zipfile
from datetime import datetime, timezone
from pathlib import Path

from . import backup
from .config import settings


def _in_use(database: Path) -> bool:
    """Whether TUDU is still running: it keeps the database open."""
    if not database.exists():
        return False
    con = sqlite3.connect(database, timeout=0.5)
    try:
        con.execute("PRAGMA locking_mode = EXCLUSIVE")
        con.execute("BEGIN EXCLUSIVE")
        con.execute("ROLLBACK")
        return False
    except sqlite3.OperationalError:
        return True
    except sqlite3.DatabaseError:  # damaged: a good reason to restore
        return False
    finally:
        con.close()


def _describe(counts: dict[str, int]) -> str:
    return ", ".join(f"{n} {what}" for n, what in (
        (counts["user"], "accounts"), (counts["task"], "tasks"), (counts["project"], "projects"),
        (counts["note"], "notes"), (counts["goal"], "goals"), (counts["files"], "pictures and files"),
    ))


def put_back(path: Path) -> Path:
    """Replace the data folder's contents with this backup. Returns where the old ones went."""
    data = settings.data_dir
    data.mkdir(parents=True, exist_ok=True)
    keep = {backup.folder().resolve()}
    with tempfile.TemporaryDirectory(dir=data, prefix=".restoring-") as tmp:
        # Unpack everything first, so a full disk is found out before anything is moved.
        with zipfile.ZipFile(path) as z:
            z.extractall(tmp)
        aside = data / f"before-restore-{datetime.now(timezone.utc):%Y%m%d-%H%M%S}"
        aside.mkdir()
        for item in list(data.iterdir()):
            if item.resolve() in keep or item.name.startswith(("before-restore-", ".restoring-")):
                continue
            shutil.move(item, aside / item.name)
        for item in list(Path(tmp).iterdir()):
            shutil.move(item, data / item.name)
    return aside


def main(args: list[str]) -> int:
    found = backup.all_backups()
    if not found:
        print(f"No backups in {backup.folder()}.")
        return 1
    if not args:
        print("Backups, newest first (times in UTC):")
        for p in found:
            print(f"  {p.name}   {backup.made_at(p):%d %b %Y %H:%M}   {p.stat().st_size / 1_000_000:.1f} MB")
        return 0
    test = args[0] == "--test"
    name = (args[1] if len(args) > 1 else found[0].name) if test else args[0]
    path = next((p for p in found if p.name == name), None)
    if path is None:
        print(f"There's no backup called {name}.")
        return 1
    try:
        counts = backup.check(path)
    except backup.BackupError as e:
        print(f"{name} can't be used: {e}. Nothing changed.")
        return 1
    print(f"{name} is good. In it: {_describe(counts)}.")
    if test:
        return 0
    if _in_use(settings.data_dir / backup.DB_NAME):
        print("TUDU is still running. Stop it first: docker compose stop tudu")
        return 1
    aside = put_back(path)
    print(f"Done. TUDU is back to how it was then. What was there before is in {aside}.")
    print("Start it again: docker compose up -d")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
