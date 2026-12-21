"""Student verification, rotating discount QR, venues with student discounts."""

from __future__ import annotations

import io
import logging
import time
import uuid
from datetime import datetime
from pathlib import Path
from typing import Annotated
from zoneinfo import ZoneInfo

from fastapi import APIRouter, File, Form, HTTPException, Query, UploadFile, status
from PIL import Image, ImageOps, UnidentifiedImageError
from pydantic import BaseModel
from sqlalchemy import select
from sqlalchemy.orm import selectinload
from starlette.concurrency import run_in_threadpool

from app.cards import VenueCard, student_deal_filter, venue_card
from app.config import get_settings
from app.deps import DB, CurrentUser, LangDep, OptionalUser, PointDep
from app.geo import haversine_m
from app.hours import local_now
from app.i18n import tr
from app.models import Category, City, Favorite, StudentProfile, StudentStatus, Venue
from app.qr import make_qr
from app.user_out import StudentOut, student_out

log = logging.getLogger("yonimda.student")

router = APIRouter(tags=["student"])

MAX_PHOTO_BYTES = 8 * 1024 * 1024
MAX_PHOTO_SIDE = 1600


def private_dir() -> Path:
    """Root for private uploads (not served by the public /media mount). The admin
    panel serves student card photos from here; ``card_photo_url`` is relative to it,
    e.g. "students/12/3f2a....jpg"."""
    return Path(get_settings().media_dir).resolve().parent / "private"


def _reencode(data: bytes) -> bytes:
    try:
        with Image.open(io.BytesIO(data)) as im:
            if im.format not in ("JPEG", "PNG", "WEBP", "HEIF", "HEIC", "MPO", "BMP"):
                raise ValueError(f"unsupported format {im.format}")
            im.load()
            im = ImageOps.exif_transpose(im)
            if im.mode not in ("RGB", "L"):
                im = im.convert("RGB")
            im.thumbnail((MAX_PHOTO_SIDE, MAX_PHOTO_SIDE))
            out = io.BytesIO()
            im.save(out, "JPEG", quality=85, optimize=True)
            return out.getvalue()
    except (UnidentifiedImageError, OSError, ValueError, Image.DecompressionBombError, SyntaxError) as e:
        raise ValueError(str(e)) from e


def _save_private(rel: str, data: bytes) -> None:
    path = private_dir() / rel
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)


def _remove_private(rel: str | None) -> None:
    if not rel:
        return
    try:
        path = (private_dir() / rel).resolve()
        if private_dir() in path.parents:
            path.unlink(missing_ok=True)
    except OSError:
        log.warning("could not remove old card photo %s", rel)


class QrOut(BaseModel):
    token: str
    code: str
    expires_at: datetime
    refresh_in_seconds: int
    full_name: str
    university: str
    course_year: int | None


@router.get("/student", response_model=StudentOut)
async def get_student(user: CurrentUser, db: DB) -> StudentOut:
    p = await db.get(StudentProfile, user.id)
    if p is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "not_found")
    return student_out(p)


@router.post("/student", response_model=StudentOut, status_code=status.HTTP_201_CREATED)
async def submit_student(
    user: CurrentUser,
    db: DB,
    full_name: Annotated[str, Form(min_length=2, max_length=128)],
    university: Annotated[str, Form(min_length=2, max_length=128)],
    card_photo: Annotated[UploadFile, File()],
    course_year: Annotated[int | None, Form(ge=1, le=7)] = None,
) -> StudentOut:
    p = await db.get(StudentProfile, user.id)
    if p is not None and p.status == StudentStatus.verified:
        raise HTTPException(status.HTTP_409_CONFLICT, "already_verified")

    full_name, university = full_name.strip(), university.strip()
    if not full_name or not university:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "invalid_form")

    data = await card_photo.read(MAX_PHOTO_BYTES + 1)
    if len(data) > MAX_PHOTO_BYTES:
        raise HTTPException(status.HTTP_413_REQUEST_ENTITY_TOO_LARGE, "file_too_large")
    if not data:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "invalid_image")
    try:
        jpeg = await run_in_threadpool(_reencode, data)
    except ValueError:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "invalid_image") from None

    rel = f"students/{user.id}/{uuid.uuid4().hex}.jpg"
    await run_in_threadpool(_save_private, rel, jpeg)

    old_photo = None
    if p is None:
        p = StudentProfile(user_id=user.id, full_name=full_name, university=university)
        db.add(p)
    else:
        old_photo = p.card_photo_url
    p.full_name = full_name
    p.university = university
    p.course_year = course_year
    p.card_photo_url = rel
    p.status = StudentStatus.pending
    p.reject_reason = None
    p.verified_at = None
    await db.commit()
    if old_photo and old_photo != rel:
        await run_in_threadpool(_remove_private, old_photo)
    return student_out(p)


@router.get("/student/qr", response_model=QrOut)
async def student_qr(user: CurrentUser, db: DB) -> QrOut:
    p = await db.get(StudentProfile, user.id)
    if p is None or p.status != StudentStatus.verified:
        raise HTTPException(status.HTTP_403_FORBIDDEN, "student_not_verified")
    now = time.time()
    q = make_qr(user.id, now)
    tz = ZoneInfo(get_settings().timezone)
    return QrOut(
        token=q.token,
        code=q.code,
        expires_at=datetime.fromtimestamp(q.expires_ts, tz),
        refresh_in_seconds=max(1, int(q.expires_ts - now)),
        full_name=p.full_name,
        university=p.university,
        course_year=p.course_year,
    )


@router.get("/student/discounts", response_model=list[VenueCard])
async def student_discounts(
    db: DB,
    lang: LangDep,
    point: PointDep,
    user: OptionalUser,
    city: str | None = Query(default=None, max_length=64),
    category: str | None = Query(default=None, max_length=64),
) -> list[VenueCard]:
    stmt = (
        select(Venue)
        .where(Venue.is_active.is_(True), student_deal_filter())
        .options(selectinload(Venue.category), selectinload(Venue.photos))
    )
    if city:
        stmt = stmt.join(City, City.id == Venue.city_id).where(City.slug == city)
    if category:
        stmt = stmt.join(Category, Category.id == Venue.category_id).where(Category.slug == category)
    venues = list((await db.scalars(stmt)).all())

    if point.known:
        venues.sort(key=lambda v: haversine_m(point.lat, point.lng, v.lat, v.lng))
    else:
        venues.sort(key=lambda v: (-(v.student_discount_percent or 0), -(v.rating_avg or 0), v.id))

    fav_ids: set[int] = set()
    if user is not None:
        fav_ids = set((await db.scalars(select(Favorite.venue_id).where(Favorite.user_id == user.id))).all())
    now = local_now()
    return [
        venue_card(
            v, lang, lat=point.lat, lng=point.lng, now=now, favorite_ids=fav_ids, extra=tr(v.discount_note, lang)
        )
        for v in venues
    ]
