import asyncio
from contextlib import asynccontextmanager, suppress

from fastapi import Depends, FastAPI, Request
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import FileResponse, RedirectResponse
from fastapi.staticfiles import StaticFiles
from sqlmodel import Session

from . import backup, db, push
from .config import settings
from .accounts import accounts, admin
from .calendar_home import home_api
from .event_guests import guest_link_api
from .calendar_routes import calendar_api
from .dav import dav_app
from .templates import templates_api
from .event_push import notify_api, snooze_api
from .mcp import mcp
from .day_helper import day_api
from .gather_helper import helper_api
from .gather_routes import gather_api
from .cleaning_routes import cleaning_api
from .goal_routes import goals_api
from .kitchen_routes import kitchen_api
from .chat_routes import chat_api
from .habit_routes import habits_api
from .workout_routes import workouts_api
from .forum_routes import forum_api
from .i18n import LanguageMiddleware
from .journal_routes import journal_api
from .note_routes import notes_api
from .organizer_routes import organizer_api
from .note_vault import files_api, folders_api, vault_api
from .plant_routes import plants_api
from .prepare_routes import prepare_api
from .project_extras import extras_api
from .guest_bridge import run_bridge
from .open_routes import OPEN_ROUTERS
from .public_links import render
from .routes import api, public
from .wish_routes import wish_api
from .wish_shared import shared_wish_api


def create_app(database_url: str | None = None, reminders: bool = True) -> FastAPI:
    @asynccontextmanager
    async def lifespan(_app: FastAPI):
        if db.engine is None or database_url is not None:
            db.init_engine(database_url)
        jobs = [asyncio.create_task(push.run_forever()), asyncio.create_task(backup.run_forever())] if reminders else []
        if reminders and settings.guest_url and settings.guest_key:
            jobs.append(asyncio.create_task(run_bridge()))
        yield
        for job in jobs:
            job.cancel()
            with suppress(asyncio.CancelledError):
                await job

    app = FastAPI(title="TUDU", version="1.7.0", lifespan=lifespan)

    if settings.cors_origins:
        app.add_middleware(
            CORSMiddleware,
            allow_origins=settings.cors_origins,
            allow_methods=["*"],
            allow_headers=["*"],
        )

    app.add_middleware(LanguageMiddleware)

    app.include_router(public)
    app.include_router(api)
    app.include_router(extras_api)
    app.include_router(calendar_api)
    app.include_router(home_api)
    app.include_router(guest_link_api)
    app.include_router(templates_api)
    app.include_router(notify_api)
    app.include_router(snooze_api)
    app.include_router(plants_api)
    app.include_router(goals_api)
    app.include_router(habits_api)
    app.include_router(workouts_api)
    app.include_router(cleaning_api)
    app.include_router(organizer_api)
    app.include_router(kitchen_api)
    app.include_router(gather_api)
    app.include_router(helper_api)
    app.include_router(day_api)
    app.include_router(wish_api)
    app.include_router(shared_wish_api)
    app.include_router(chat_api)
    app.include_router(forum_api)
    app.include_router(journal_api)
    app.include_router(notes_api)
    app.include_router(folders_api)
    app.include_router(files_api)
    app.include_router(vault_api)
    app.include_router(prepare_api)
    app.include_router(accounts)
    app.include_router(admin)
    app.include_router(backup.backup_api)
    app.include_router(mcp)
    for router in OPEN_ROUTERS:
        app.include_router(router)

    app.mount("/dav", dav_app)

    # Where calendar apps look first when they only know the server's name (RFC 6764).
    @app.api_route("/.well-known/caldav", methods=["GET", "HEAD", "OPTIONS", "PROPFIND"], include_in_schema=False)
    def find_dav(request: Request):
        return RedirectResponse(request.scope.get("root_path", "") + "/dav/", status_code=301)

    # Serve the built frontend (a single-page app) if it exists.
    static = settings.static_dir
    if static.is_dir():
        app.mount("/assets", StaticFiles(directory=static / "assets"), name="assets")

        @app.get("/open/{token}", include_in_schema=False)
        def open_page(token: str, session: Session = Depends(db.get_session)):
            return render((static / "open.html").read_text(encoding="utf-8"), session, token)

        @app.get("/{path:path}", include_in_schema=False)
        def spa(path: str):
            candidate = (static / path).resolve()
            if path and candidate.is_file() and static.resolve() in candidate.parents:
                return FileResponse(candidate)
            return FileResponse(static / "index.html")

    return app


app = create_app()
