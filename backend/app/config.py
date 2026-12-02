import os
from pathlib import Path


class Settings:
    """Runtime settings, read from environment variables."""

    def __init__(self) -> None:
        self.data_dir = Path(os.environ.get("TUDU_DATA_DIR", "./data"))
        self.password = os.environ.get("TUDU_PASSWORD", "")
        self.static_dir = Path(os.environ.get("TUDU_STATIC_DIR", "../frontend/dist"))
        # Contact sent to browser push services with each reminder, as they require one.
        self.push_contact = os.environ.get("TUDU_PUSH_CONTACT", "https://github.com/mikamakescode/tudu")
        # Comma-separated list of extra origins allowed to call the API (e.g. a dev server).
        self.cors_origins = [
            o.strip() for o in os.environ.get("TUDU_CORS_ORIGINS", "").split(",") if o.strip()
        ]

    @property
    def database_url(self) -> str:
        return f"sqlite:///{self.data_dir / 'tudu.db'}"


settings = Settings()
