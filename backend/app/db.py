from collections.abc import AsyncIterator

from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker, create_async_engine
from sqlalchemy.orm import DeclarativeBase
from sqlalchemy.pool import NullPool

from app.config import get_settings


class Base(DeclarativeBase):
    pass


_settings = get_settings()
# Tests run each test in its own event loop, so pooled connections must not be shared.
engine = (
    create_async_engine(_settings.database_url, poolclass=NullPool)
    if _settings.env == "test"
    else create_async_engine(_settings.database_url, pool_pre_ping=True, pool_size=10, max_overflow=10)
)
SessionLocal = async_sessionmaker(engine, expire_on_commit=False)


# The schema is created with ``Base.metadata.create_all`` (no Alembic). Columns added to
# existing tables after the first deploy are listed here; ``apply_schema_upgrades`` runs
# them at startup (idempotent). New tables need nothing: create_all adds them.
SCHEMA_UPGRADES: list[str] = [
    "ALTER TABLE venues ADD COLUMN IF NOT EXISTS student_offer VARCHAR(60)",
]


async def apply_schema_upgrades(conn) -> None:
    from sqlalchemy import text

    for stmt in SCHEMA_UPGRADES:
        await conn.execute(text(stmt))


async def get_db() -> AsyncIterator[AsyncSession]:
    async with SessionLocal() as session:
        yield session
