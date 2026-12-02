import pytest
from fastapi.testclient import TestClient

from app.config import settings
from app.main import create_app


@pytest.fixture
def client(tmp_path, monkeypatch):
    monkeypatch.setattr(settings, "password", "secret")
    monkeypatch.setattr(settings, "data_dir", tmp_path)
    app = create_app(f"sqlite:///{tmp_path / 'test.db'}", reminders=False)
    with TestClient(app) as c:
        token = c.post("/api/login", json={"password": "secret"}).json()["token"]
        c.headers["Authorization"] = f"Bearer {token}"
        yield c
