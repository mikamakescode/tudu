import os
from pathlib import Path


class Settings:
    """Runtime settings, read from environment variables."""

    def __init__(self) -> None:
        self.data_dir = Path(os.environ.get("TUDU_DATA_DIR", "./data"))
        # Only used once: the first time TUDU starts with accounts, this password becomes
        # the first account (an admin). After that, passwords are changed in the app.
        self.password = os.environ.get("TUDU_PASSWORD", "")
        self.admin_username = os.environ.get("TUDU_ADMIN_USERNAME", "admin")
        self.static_dir = Path(os.environ.get("TUDU_STATIC_DIR", "../frontend/dist"))
        # Contact sent to browser push services with each reminder, as they require one.
        self.push_contact = os.environ.get("TUDU_PUSH_CONTACT", "https://github.com/mikamakescode/tudu")
        # Comma-separated list of extra origins allowed to call the API (e.g. a dev server).
        self.cors_origins = [
            o.strip() for o in os.environ.get("TUDU_CORS_ORIGINS", "").split(",") if o.strip()
        ]

        # Nextcloud (or any CalDAV) calendar. Leave the address empty to hide the Calendar.
        self.caldav_url = os.environ.get("TUDU_CALDAV_URL", "").strip()
        self.caldav_user = os.environ.get("TUDU_CALDAV_USER", "").strip()
        self.caldav_password = os.environ.get("TUDU_CALDAV_PASSWORD", "")
        # Optional comma-separated list of calendar names to show; empty shows all.
        self.caldav_calendars = [
            c.strip() for c in os.environ.get("TUDU_CALDAV_CALENDARS", "").split(",") if c.strip()
        ]

    @property
    def database_url(self) -> str:
        return f"sqlite:///{self.data_dir / 'tudu.db'}"


settings = Settings()
