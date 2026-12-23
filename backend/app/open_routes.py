"""Everything that works without an account. The guest site can reach these routes and no others."""

from fastapi import FastAPI

from .invitations import invitation_api
from .public_links import open_api
from .wish_open import wish_open_api

OPEN_ROUTERS = [open_api, invitation_api, wish_open_api]


def open_app() -> FastAPI:
    app = FastAPI(title="TUDU for guests", docs_url=None, redoc_url=None, openapi_url=None)
    for router in OPEN_ROUTERS:
        app.include_router(router)
    return app
