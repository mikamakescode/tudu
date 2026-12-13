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


@pytest.fixture(autouse=True)
def no_web(monkeypatch):
    """Tests never reach the internet: plant sources answer 404 unless a test sets a fake web."""
    import httpx

    from app import plant_sources

    monkeypatch.setattr(plant_sources, "transport", httpx.MockTransport(lambda r: httpx.Response(404)))
    monkeypatch.setattr(settings, "search_url", "")
    plant_sources._aspca_cache.update(at=0.0, entries=None)
    yield
    plant_sources._aspca_cache.update(at=0.0, entries=None)
