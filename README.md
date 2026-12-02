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
- Tasks with notes, due date, priority (none, low, medium, high) and project
- Syncs across devices through your own server; light and dark mode

## Run it with Docker

```sh
echo "TUDU_PASSWORD=pick-something-long" > .env
docker compose up -d --build
```

Open http://localhost:8636 and log in with that password. Set `TUDU_PORT` in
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
| `TUDU_PASSWORD`     | (none, required)    | Password to log in. Login is refused if unset.  |
| `TUDU_DATA_DIR`     | `./data`            | Where the SQLite database is stored.            |
| `TUDU_STATIC_DIR`   | `../frontend/dist`  | Built web app to serve.                         |
| `TUDU_CORS_ORIGINS` | (none)              | Extra origins allowed to call the API, comma separated. |

## How it's built

- `backend/`: FastAPI + SQLModel on SQLite. A plain JSON API under `/api`
  (`/api/tasks`, `/api/projects`, `/api/login`) with bearer-token auth. The
  interactive API docs are at `/docs`.
- `frontend/`: Svelte 5 + TypeScript, built with Vite as a PWA. It talks only to
  the JSON API, so the same code can be wrapped into the Android app.

## License

[GPL-3.0](LICENSE)
