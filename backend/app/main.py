import importlib
import logging
import os
from contextlib import asynccontextmanager

from fastapi import FastAPI
from fastapi.staticfiles import StaticFiles
from sqlalchemy import text

from app import models  # noqa: F401  (register tables)
from app.config import get_settings
from app.db import Base, apply_schema_upgrades, engine

log = logging.getLogger("yonimda")
logging.basicConfig(level=logging.INFO)

# Each module in app/routers exposes ``router`` (an APIRouter without a prefix of its own;
# paths are written in full, e.g. "/venues/{venue_id}").
ROUTER_MODULES = [
    "catalog",
    "search",
    "venue_tabs",
    "auth",
    "me",
    "student",
    "business",
    "route",
    "admin_api",
]


async def init_db() -> None:
    async with engine.begin() as conn:
        await conn.execute(text("CREATE EXTENSION IF NOT EXISTS postgis"))
        await conn.run_sync(Base.metadata.create_all)
        await apply_schema_upgrades(conn)


@asynccontextmanager
async def lifespan(app: FastAPI):
    await init_db()
    yield
    await engine.dispose()


def create_app() -> FastAPI:
    s = get_settings()
    app = FastAPI(title="Yonimda API", version="1.0.0", lifespan=lifespan)

    @app.get("/api/v1/health", tags=["meta"])
    async def health() -> dict:
        async with engine.connect() as conn:
            await conn.execute(text("SELECT 1"))
        return {"status": "ok"}

    for name in ROUTER_MODULES:
        try:
            mod = importlib.import_module(f"app.routers.{name}")
        except ModuleNotFoundError as e:
            if e.name == f"app.routers.{name}":
                log.warning("router %s not present, skipped", name)
                continue
            raise
        app.include_router(mod.router, prefix="/api/v1")

    os.makedirs(s.media_dir, exist_ok=True)
    app.mount(s.media_url, StaticFiles(directory=s.media_dir), name="media")

    try:
        from app.admin import setup_admin
    except ModuleNotFoundError as e:
        if e.name != "app.admin":
            raise
    else:
        setup_admin(app)

    return app


app = create_app()
