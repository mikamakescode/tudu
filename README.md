# TUDU

A self-hosted to-do app for planning your days, weeks, tasks and projects.
It runs as a web app (installable on your phone's home screen), and an Android
app built from the same code will follow, published as GitHub releases for
[Obtainium](https://github.com/ImranR98/Obtainium).

## Features

- **Inbox** for quickly capturing tasks that don't have a day or project yet
- **Today** with overdue tasks, today's tasks and what you've finished
- **Week** board: drag tasks between days, or from "No date" onto a day
- **Projects** that group tasks and show progress
- **Calendar**: your Nextcloud (or any CalDAV) appointments, which you can also
  add, change and delete from TUDU. They can show in Today and Week too.
- Tasks with notes, due date, priority (none, low, medium, high) and project
- A **time of day** and **how long** a task takes; Today adds up what's planned
- **Quick date changes**: the calendar button on any task moves it to today,
  tomorrow, the weekend, next week, one day later or someday (works on phones)
- **Subtasks**, **labels** (like #errands) and **repeating tasks** (daily,
  weekdays, weekly, monthly, yearly, or every few of those)
- A **timer** on any task: counts down from its duration (or up if it has none)
  and keeps a total of the time spent
- **Reminders** as push notifications, even when TUDU is closed. Turn them on
  per device in Settings. They need the https address; on iPhone, add TUDU to
  the home screen first.
- Typing shortcuts when adding a task: `Dentist 14:30 45m #health`
- Syncs across devices through your own server; light and dark mode
- **Accounts** for everyone in the house: each person has their own tasks,
  projects, labels, reminders and calendar. Admins add people in Settings.

## Run it with Docker

```sh
echo "TUDU_PASSWORD=pick-something-long" > .env
docker compose up -d --build
```

Open http://localhost:8636 and log in with the user name `admin` and that
password. Set `TUDU_PORT` in
`.env` to use another host port. Your data lives in `./data/tudu.db` (SQLite),
so back up that folder.

### Behind a reverse proxy

TUDU serves plain HTTP and expects HTTPS to be handled by a reverse proxy.
For Traefik with a file provider, point a router at the host and port:

```yaml
http:
  routers:
    todo:
      rule: "Host(`todo.example.com`)"
      entryPoints: [websecure]
      tls: {}
      service: todo
  services:
    todo:
      loadBalancer:
        servers:
          - url: "http://<docker-host-ip>:8636"
```

Everything (web app and `/api`) is served from the root of the host, so no path
rewriting is needed.

## Accounts

The first time TUDU starts, `TUDU_PASSWORD` becomes the first account, called
`admin` (set `TUDU_ADMIN_USERNAME` before the first start for another name).
It is an admin. If you used TUDU before accounts existed, everything you had
moves into this account, and phones and browsers that were logged in stay
logged in.

After that, passwords live in TUDU, not in `.env`: change yours under
**Settings → Account**. Admins see **Settings → People**, where they add
people, set a new password for someone who forgot theirs, make someone an
admin, or delete an account with everything in it. There is no open sign-up.

Locked out of the admin account? On the server, run:

```sh
docker compose exec tudu python -m app.reset_password admin
```

## Connect your Nextcloud calendar

Everyone connects their own calendar under **Settings → Calendar** in the web
app: Nextcloud address, Nextcloud user name and an app password (step 1
below). The steps below set a calendar in `.env` instead; that calendar is used
by the first (admin) account only, until it connects one in Settings.

TUDU can show your Nextcloud Calendar and save changes back to it. It talks to
Nextcloud directly; appointments are never copied into TUDU's database.

1. In Nextcloud, click your picture (top right) → **Personal settings** →
   **Security**. Under **Devices & sessions**, type `TUDU` as the app name and
   click **Create new app password**. Copy the password it shows. (Using an app
   password means your real password never sits on the TUDU server, and you
   can revoke it any time from the same page.)
2. On the TUDU server, open the `.env` file next to `docker-compose.yml`
   (for example `nano /opt/tudu/.env`) and add these lines with your own
   values:

   ```sh
   TUDU_CALDAV_URL=https://cloud.example.com
   TUDU_CALDAV_USER=your-nextcloud-user-name
   TUDU_CALDAV_PASSWORD=the-app-password-from-step-1
   ```

3. Restart TUDU: `docker compose up -d`.
4. Open TUDU and go to **Settings**. Under *Calendar* it should say which
   calendars it found. If it shows an error, it says what went wrong (for
   example a mistyped password).

To show only some calendars, add `TUDU_CALDAV_CALENDARS=Personal,Work` (the
names as Nextcloud shows them). Read-only calendars, such as *Contact
birthdays* or calendars shared with you without edit rights, are shown but
can't be changed.

Changes made in Nextcloud show up in TUDU within a couple of minutes, or when
you switch back to the TUDU tab. If an appointment was changed in Nextcloud
while you were editing it in TUDU, TUDU refuses to overwrite it and asks you to
reload.

## Develop

Backend (Python 3.12+):

```sh
cd backend
python -m venv .venv && . .venv/bin/activate
pip install -r requirements-dev.txt
TUDU_PASSWORD=dev uvicorn app.main:app --reload
pytest
```

Frontend (Node 22+), in a second terminal:

```sh
cd frontend
npm install
npm run dev   # http://localhost:5173, proxies /api to the backend
```

## Configuration

| Variable            | Default             | Meaning                                         |
| ------------------- | ------------------- | ----------------------------------------------- |
| `TUDU_PASSWORD`     | (none, required)    | Password of the first account, made on the first start. Later changes are ignored; change it in Settings. |
| `TUDU_ADMIN_USERNAME` | `admin`           | User name of the first account.                 |
| `TUDU_DATA_DIR`     | `./data`            | Where the SQLite database is stored.            |
| `TUDU_STATIC_DIR`   | `../frontend/dist`  | Built web app to serve.                         |
| `TUDU_CORS_ORIGINS` | (none)              | Extra origins allowed to call the API, comma separated. |
| `TUDU_PUSH_CONTACT` | project page URL    | Contact (`mailto:` or `https:`) sent to browser push services with reminders. |
| `TUDU_CALDAV_URL`   | (none)              | Nextcloud (or other CalDAV server) address. Leave empty for no calendar. |
| `TUDU_CALDAV_USER`  | (none)              | Calendar user name.                             |
| `TUDU_CALDAV_PASSWORD` | (none)           | Calendar password; use a Nextcloud app password. |
| `TUDU_CALDAV_CALENDARS` | (none)          | Only show these calendars (names, comma separated). |

The server's key for sending reminders is made on first start and kept in
`data/push-key.pem`. Keep it with your backups: if it changes, each device has
to turn reminders on again.

### Upgrading

`git pull && docker compose up -d --build`. When a new version adds database
columns, TUDU adds them on start without touching your tasks, and first saves a
copy of the old database as `data/tudu.db.before-upgrade`.

## How it's built

- `backend/`: FastAPI + SQLModel on SQLite. A plain JSON API under `/api`
  (`/api/tasks`, `/api/projects`, `/api/calendar`, `/api/login`) with bearer-token auth. The
  interactive API docs are at `/docs`.
- `frontend/`: Svelte 5 + TypeScript, built with Vite as a PWA. It talks only to
  the JSON API, so the same code can be wrapped into the Android app.

## License

[GPL-3.0](LICENSE)
