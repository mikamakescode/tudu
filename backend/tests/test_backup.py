import sqlite3
import zipfile
from datetime import datetime, timedelta, timezone

import pytest

from app import backup, db, restore
from app.config import settings


def _task(client, title):
    r = client.post("/api/tasks", json={"title": title})
    assert r.status_code == 201


@pytest.fixture
def picture(tmp_path):
    f = tmp_path / "plants" / "1-1.img"
    f.parent.mkdir()
    f.write_bytes(b"a picture")
    return f


def test_backup_holds_the_database_and_files(client, picture):
    _task(client, "Feed the cats")
    r = client.post("/api/backups")
    assert r.status_code == 201
    (b,) = r.json()["backups"]
    path = backup.folder() / b["name"]
    assert path.stat().st_mode & 0o077 == 0
    assert sorted(zipfile.ZipFile(path).namelist()) == ["plants/1-1.img", "tudu.db"]
    assert backup.check(path)["task"] == 1
    assert client.get(f"/api/backups/{b['name']}").content[:2] == b"PK"
    # The next one doesn't include the first, and takes its place: only the newest of a day is kept.
    assert "backups" not in " ".join(zipfile.ZipFile(backup.make()).namelist())
    assert client.get("/api/backups/test.db").status_code == 404


def test_only_a_logged_in_admin(client):
    client.post("/api/users", json={"username": "sam", "password": "secret1"})
    token = client.post("/api/login", json={"username": "sam", "password": "secret1"}).json()["token"]
    assert client.get("/api/backups", headers={"Authorization": f"Bearer {token}"}).status_code == 403
    key = client.post("/api/me/api-keys", json={"name": "script"}).json()["key"]
    assert client.get("/api/backups", headers={"Authorization": f"Bearer {key}"}).status_code == 403


def test_restore_brings_everything_back(client, picture, tmp_path, capsys):
    _task(client, "Before")
    name = backup.make().name
    _task(client, "After")
    picture.write_bytes(b"changed")
    db.engine.dispose()
    # The app's database is called tudu.db; the test client's isn't.
    for f in tmp_path.glob("test.db*"):
        f.rename(tmp_path / f.name.replace("test", "tudu"))

    assert restore.main(["--test"]) == 0
    assert "1 tasks" in capsys.readouterr().out
    assert picture.read_bytes() == b"changed"

    assert restore.main([name]) == 0
    titles = [t for (t,) in sqlite3.connect(tmp_path / "tudu.db").execute("SELECT title FROM task")]
    assert titles == ["Before"]
    assert picture.read_bytes() == b"a picture"
    (aside,) = tmp_path.glob("before-restore-*")
    old = [t for (t,) in sqlite3.connect(aside / "tudu.db").execute("SELECT title FROM task ORDER BY id")]
    assert old == ["Before", "After"]
    assert [p.name for p in backup.all_backups()] == [name]


def test_restore_waits_until_tudu_is_stopped(client, tmp_path, capsys):
    name = backup.make().name
    live = db.init_engine(f"sqlite:///{tmp_path / 'tudu.db'}")
    with live.connect() as con:
        con.exec_driver_sql("SELECT count(*) FROM task").scalar()
        assert restore.main([name]) == 1
    assert "still running" in capsys.readouterr().out
    assert not list(tmp_path.glob("before-restore-*"))


def test_a_damaged_backup_is_refused(client, capsys):
    path = backup.make()
    path.write_bytes(path.read_bytes()[:-200])
    with pytest.raises(backup.BackupError):
        backup.check(path)
    assert restore.main([path.name]) == 1
    assert "Nothing changed" in capsys.readouterr().out


def test_failure_is_shown_and_keeps_old_backups(client, monkeypatch):
    old = backup.make()

    def broken(_path):
        raise backup.BackupError("the database in it is damaged")

    monkeypatch.setattr(backup, "check", broken)
    assert client.post("/api/backups").status_code == 507
    status = client.get("/api/backups").json()
    assert "damaged" in status["error"]
    assert [b["name"] for b in status["backups"]] == [old.name]
    assert [p.name for p in backup.folder().iterdir()] == [old.name]
    monkeypatch.undo()


def test_keeps_a_week_of_days_and_a_month_of_weeks(tmp_path, monkeypatch):
    monkeypatch.setattr(settings, "backup_dir", tmp_path)
    end = datetime(2026, 12, 23, 2, 0, tzinfo=timezone.utc)
    for n in range(60):
        (tmp_path / f"tudu-{end - timedelta(days=n):%Y%m%d-%H%M%S}.zip").touch()
    (tmp_path / "holiday.zip").touch()
    backup.prune()
    days = [f"{backup.made_at(p):%m-%d}" for p in backup.all_backups()]
    assert days == ["12-23", "12-22", "12-21", "12-20", "12-19", "12-18", "12-17", "12-13", "12-06"]
    assert (tmp_path / "holiday.zip").exists()


def test_when_the_next_one_is_due(tmp_path, monkeypatch):
    monkeypatch.setattr(settings, "backup_dir", tmp_path)
    at = lambda d, h: datetime(2026, 12, d, h, tzinfo=timezone.utc)  # noqa: E731
    assert backup.is_due(at(23, 12))
    (tmp_path / "tudu-20261223-020000.zip").touch()
    assert not backup.is_due(at(23, 23))
    assert not backup.is_due(at(24, 1))
    assert backup.is_due(at(24, 2))
    assert backup.is_due(at(27, 0))
