import logging
import shutil
from collections.abc import Iterator
from pathlib import Path

from sqlalchemy import event, inspect, text
from sqlalchemy.engine import Engine, make_url
from sqlmodel import Session, SQLModel, create_engine

from .config import settings

log = logging.getLogger("tudu")

engine = None


def init_engine(url: str | None = None):
    global engine
    if url is None:
        settings.data_dir.mkdir(parents=True, exist_ok=True)
        url = settings.database_url
    options = {}
    if make_url(url).database not in (None, "", ":memory:"):
        # Never make a request wait for a connection. A calendar request keeps one while it reads the
        # calendars in TUDU through another (dav.py), so with a limit, enough of them at once each hold
        # one and wait for each other until they time out. Opening one more to a file costs next to nothing.
        options["max_overflow"] = -1
    engine = create_engine(url, connect_args={"check_same_thread": False}, **options)

    @event.listens_for(engine, "connect")
    def _sqlite_pragmas(dbapi_conn, _record):
        cur = dbapi_conn.cursor()
        cur.execute("PRAGMA foreign_keys=ON")
        cur.execute("PRAGMA journal_mode=WAL")
        cur.close()

    upgrade(engine)
    from . import goal_history
    from .auth import bootstrap

    with Session(engine) as session:
        bootstrap(session)
        goal_history.seed(session)
    return engine


def upgrade(engine: Engine) -> None:
    """Create new tables and add new columns to existing ones, keeping all data.

    SQLite can add columns in place, so an older database only gains the new
    (empty) columns. A copy of the database file is kept before the first change.
    """
    existing = inspect(engine)
    tables = set(existing.get_table_names())
    missing: list[tuple[str, object]] = []
    for table in SQLModel.metadata.sorted_tables:
        if table.name not in tables:
            continue
        have = {c["name"] for c in existing.get_columns(table.name)}
        missing += [(table.name, col) for col in table.columns if col.name not in have]

    if missing:
        _backup(engine)
    with engine.begin() as conn:
        for table_name, col in missing:
            col_type = col.type.compile(engine.dialect)
            sql = f'ALTER TABLE "{table_name}" ADD COLUMN "{col.name}" {col_type}'
            default = _default_sql(col)
            if default is not None:
                sql += f" NOT NULL DEFAULT {default}" if not col.nullable else f" DEFAULT {default}"
            log.info("Database upgrade: %s", sql)
            conn.execute(text(sql))
    SQLModel.metadata.create_all(engine)
    # create_all only indexes new tables; index columns added to old ones too.
    with engine.begin() as conn:
        for table_name, col in missing:
            if col.index:
                conn.execute(text(f'CREATE INDEX IF NOT EXISTS "ix_{table_name}_{col.name}" ON "{table_name}" ("{col.name}")'))
    _data_upgrades(engine)


def _data_upgrades(engine: Engine) -> None:
    """One-time changes to existing rows, counted with SQLite's user_version."""
    with engine.begin() as conn:
        version = conn.exec_driver_sql("PRAGMA user_version").scalar() or 0
        if version < 1:
            # Manual order now comes before time and priority in every list. Older
            # Android builds numbered every new task, which would have scrambled
            # lists, so start all top-level tasks unordered (subtasks keep theirs).
            if "task" in inspect(conn).get_table_names():
                conn.execute(text("UPDATE task SET sort_order = 0 WHERE parent_id IS NULL"))
            conn.exec_driver_sql("PRAGMA user_version = 1")
        if version < 2:
            # The Prepared tab is called SHTF now; so is the hidden project behind it.
            if "project" in inspect(conn).get_table_names():
                conn.execute(text("UPDATE project SET name = 'SHTF' WHERE kind = 'prepare' AND name = 'Preparedness'"))
            conn.exec_driver_sql("PRAGMA user_version = 2")
        if version < 3:
            # Events have checklists of their own now: switched on for the ones that were there before.
            if "gathering" in inspect(conn).get_table_names():
                conn.execute(text("UPDATE gathering SET parts = parts || ',lists' WHERE parts != '' AND parts NOT LIKE '%lists%'"))
            conn.exec_driver_sql("PRAGMA user_version = 3")


def _default_sql(col) -> str | None:
    default = col.default.arg if col.default is not None else None
    if callable(default):
        return None
    if isinstance(default, bool):
        return "1" if default else "0"
    if isinstance(default, (int, float)):
        return str(default)
    if isinstance(default, str):
        return "'" + default.replace("'", "''") + "'"
    # Non-null columns with no simple default still need one for existing rows.
    return None if col.nullable else "0"


def _backup(engine: Engine) -> None:
    db_path = engine.url.database
    if not db_path or db_path == ":memory:":
        return
    src = Path(db_path)
    if src.exists():
        dest = src.with_name(src.name + ".before-upgrade")
        with engine.connect() as conn:
            conn.exec_driver_sql("PRAGMA wal_checkpoint(TRUNCATE)")
        shutil.copy2(src, dest)
        log.info("Database upgrade: saved a copy at %s", dest)


def get_session() -> Iterator[Session]:
    with Session(engine) as session:
        yield session
