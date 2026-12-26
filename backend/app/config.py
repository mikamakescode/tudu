import os
from pathlib import Path


class Settings:
    """Runtime settings, read from environment variables."""

    def __init__(self) -> None:
        self.data_dir = Path(os.environ.get("TUDU_DATA_DIR", "./data"))
        # Where the nightly backups go (see docs/backup.md). Empty: a folder in the data folder.
        backup_dir = os.environ.get("TUDU_BACKUP_DIR", "").strip()
        self.backup_dir = Path(backup_dir) if backup_dir else None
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

        # Where people without an account open invitations and wish lists, such as
        # https://guests.example.org: the guest site (see docs/guest-site.md). Empty uses
        # the address the app itself is opened with. The key is the one the guest site was
        # given; without it, the address is taken to lead straight to this server.
        self.guest_url = os.environ.get("TUDU_GUEST_URL", "").strip().rstrip("/")
        self.guest_key = os.environ.get("TUDU_GUEST_KEY", "").strip()

        # A Nextcloud (or any CalDAV) calendar for the first account, instead of TUDU's own.
        self.caldav_url = os.environ.get("TUDU_CALDAV_URL", "").strip()
        self.caldav_user = os.environ.get("TUDU_CALDAV_USER", "").strip()
        self.caldav_password = os.environ.get("TUDU_CALDAV_PASSWORD", "")
        # Optional comma-separated list of calendar names to show; empty shows all.
        self.caldav_calendars = [
            c.strip() for c in os.environ.get("TUDU_CALDAV_CALENDARS", "").split(",") if c.strip()
        ]

        # An email account that invitations to appointments are sent from. Without it, people
        # can still be invited inside TUDU.
        self.smtp_host = os.environ.get("TUDU_SMTP_HOST", "").strip()
        self.smtp_port = int(os.environ.get("TUDU_SMTP_PORT", "") or 587)
        self.smtp_user = os.environ.get("TUDU_SMTP_USER", "").strip()
        self.smtp_password = os.environ.get("TUDU_SMTP_PASSWORD", "")
        self.smtp_from = os.environ.get("TUDU_SMTP_FROM", "").strip() or self.smtp_user
        # "starttls", "ssl" or "none" (only for a mail server on the same machine or network).
        self.smtp_security = os.environ.get("TUDU_SMTP_SECURITY", "").strip().lower() or (
            "ssl" if self.smtp_port == 465 else "starttls"
        )

        # Your own AI server for plant care advice. Anything that speaks the OpenAI chat
        # API works: Ollama (http://host:11434/v1), LM Studio (http://host:1234/v1),
        # LocalAI, Open WebUI (http://host:3000/api), vLLM, llama.cpp ...
        self.ai_url = os.environ.get("TUDU_AI_URL", "").strip()
        self.ai_model = os.environ.get("TUDU_AI_MODEL", "").strip()
        self.ai_key = os.environ.get("TUDU_AI_KEY", "").strip()
        # A model that can see pictures, to tell a plant's species from a photo.
        # Empty uses TUDU_AI_MODEL.
        self.ai_vision_model = os.environ.get("TUDU_AI_VISION_MODEL", "").strip()
        self.ai_timeout = float(os.environ.get("TUDU_AI_TIMEOUT", "300") or 300)
        # Where the plants live, so advice fits the climate, and which months are winter
        # (plants are watered less then).
        self.plant_region = os.environ.get("TUDU_PLANT_REGION", "").strip()
        # A SearXNG server for web searches about plants (docker-compose.yml runs one).
        self.search_url = os.environ.get("TUDU_SEARCH_URL", "").strip()
        self.plant_winter_months = [
            int(m) for m in os.environ.get("TUDU_PLANT_WINTER_MONTHS", "11,12,1,2").split(",")
            if m.strip().isdigit() and 1 <= int(m) <= 12
        ]

    @property
    def database_url(self) -> str:
        return f"sqlite:///{self.data_dir / 'tudu.db'}"


settings = Settings()
