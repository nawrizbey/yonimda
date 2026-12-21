"""Shared FastAPI dependencies."""

from typing import Annotated

from fastapi import Depends, HTTPException, Query, status
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from sqlalchemy.ext.asyncio import AsyncSession

from app.db import get_db
from app.i18n import get_lang
from app.models import User, UserRole
from app.security import decode_token

DB = Annotated[AsyncSession, Depends(get_db)]
LangDep = Annotated[str, Depends(get_lang)]

_bearer = HTTPBearer(auto_error=False)


async def optional_user(
    db: DB, creds: Annotated[HTTPAuthorizationCredentials | None, Depends(_bearer)]
) -> User | None:
    if not creds:
        return None
    user_id = decode_token(creds.credentials)
    if user_id is None:
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "invalid_token")
    user = await db.get(User, user_id)
    if not user or not user.is_active:
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "invalid_token")
    return user


async def current_user(user: Annotated[User | None, Depends(optional_user)]) -> User:
    if user is None:
        raise HTTPException(status.HTTP_401_UNAUTHORIZED, "auth_required")
    return user


async def owner_user(user: Annotated[User, Depends(current_user)]) -> User:
    if user.role not in (UserRole.owner, UserRole.admin):
        raise HTTPException(status.HTTP_403_FORBIDDEN, "owner_required")
    return user


OptionalUser = Annotated[User | None, Depends(optional_user)]
CurrentUser = Annotated[User, Depends(current_user)]
OwnerUser = Annotated[User, Depends(owner_user)]


class Point:
    """User location from ``?lat=&lng=`` (both optional)."""

    def __init__(
        self,
        lat: Annotated[float | None, Query(ge=-90, le=90)] = None,
        lng: Annotated[float | None, Query(ge=-180, le=180)] = None,
    ):
        self.lat = lat
        self.lng = lng

    @property
    def known(self) -> bool:
        return self.lat is not None and self.lng is not None


PointDep = Annotated[Point, Depends(Point)]


class Page:
    def __init__(
        self,
        limit: Annotated[int, Query(ge=1, le=100)] = 20,
        offset: Annotated[int, Query(ge=0)] = 0,
    ):
        self.limit = limit
        self.offset = offset


PageDep = Annotated[Page, Depends(Page)]
