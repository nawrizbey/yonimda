"""Venue page tabs: menu, sessions (cinema/theatre), courses + enrollment, reviews."""

import asyncio
import io
import logging
import shutil
import uuid
from datetime import date, datetime, time, timedelta
from pathlib import Path
from typing import Annotated

from fastapi import APIRouter, File, Form, HTTPException, Query, Request, Response, UploadFile, status
from PIL import Image, ImageOps
from pydantic import BaseModel, Field
from sqlalchemy import delete, func, select, update
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import selectinload

from app import venue_texts as vt
from app.cards import media, price_is_stale
from app.config import get_settings
from app.deps import DB, CurrentUser, LangDep, OptionalUser, PageDep
from app.geo import discounted
from app.hours import local_now
from app.i18n import tr
from app.models import (
    Course,
    CourseSection,
    Enrollment,
    MenuItem,
    MenuSection,
    RequestStatus,
    Review,
    ReviewStatus,
    Session,
    User,
    Venue,
    VenueKind,
    VenuePhoto,
)
from app.security import normalize_phone

log = logging.getLogger("yonimda.venue_tabs")

router = APIRouter(tags=["venue"])


async def _get_venue(db: DB, venue_id: int) -> Venue:
    v = (
        await db.execute(select(Venue).options(selectinload(Venue.category)).where(Venue.id == venue_id))
    ).scalar_one_or_none()
    if v is None or not v.is_active:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "not_found")
    return v


def _price_fields(price: int | None, percent: int | None, eligible: bool = True) -> dict:
    d = discounted(price, percent) if (price is not None and eligible) else None
    return {
        "price_text": vt.money_text(price),
        "discounted_price": d,
        "discounted_text": vt.discounted_text(percent, d),
    }


# =========================================================================== menu


class MenuItemOut(BaseModel):
    id: int
    name: str
    description: str | None
    price: int
    price_text: str  # "32 000"
    discounted_price: int | None
    discounted_text: str | None  # "−10% · 28 800"
    photo_url: str | None
    price_updated_at: datetime | None = None
    price_stale: bool = False  # price not updated for more than price_stale_days (14)


class MenuSectionOut(BaseModel):
    id: int
    name: str
    items: list[MenuItemOut]


class MenuOut(BaseModel):
    updated_text: str | None  # "Menyu yangilandi: 2 kun oldin"
    discount_percent: int | None
    currency_text: str  # "soʻm"
    sections: list[MenuSectionOut]


@router.get("/venues/{venue_id}/menu", response_model=MenuOut)
async def get_menu(venue_id: int, db: DB, lang: LangDep) -> MenuOut:
    v = await _get_venue(db, venue_id)
    now = local_now()
    pct = v.student_discount_percent
    sections = (
        (
            await db.execute(
                select(MenuSection)
                .options(selectinload(MenuSection.items))
                .where(MenuSection.venue_id == v.id)
                .order_by(MenuSection.sort, MenuSection.id)
            )
        )
        .scalars()
        .all()
    )
    out: list[MenuSectionOut] = []
    latest_price: datetime | None = None
    for sec in sections:
        items: list[MenuItemOut] = []
        for it in sorted(sec.items, key=lambda i: (i.sort, i.id)):
            if not it.is_available:
                continue
            if it.price_updated_at and (latest_price is None or it.price_updated_at > latest_price):
                latest_price = it.price_updated_at
            pf = _price_fields(it.price, pct, it.discount_eligible)
            items.append(
                MenuItemOut(
                    id=it.id,
                    name=tr(it.name, lang) or "",
                    description=tr(it.description, lang),
                    price=it.price,
                    price_text=pf["price_text"] or "",
                    discounted_price=pf["discounted_price"],
                    discounted_text=pf["discounted_text"],
                    photo_url=media(it.photo_url),
                    price_updated_at=it.price_updated_at,
                    price_stale=price_is_stale(it.price_updated_at, now),
                )
            )
        if items:
            out.append(MenuSectionOut(id=sec.id, name=tr(sec.name, lang) or "", items=items))
    return MenuOut(
        updated_text=vt.updated_line("menu_updated", v.listing_updated_at or latest_price, lang),
        discount_percent=pct,
        currency_text=vt.t("currency", lang),
        sections=out,
    )


# ======================================================================= sessions


class SessionDateOut(BaseModel):
    date: date
    label: str  # "Bugun", "Ertaga", "Sha 14"


class SessionTimeOut(BaseModel):
    session_id: int
    time: str  # "19:30"
    starts_at: datetime
    is_past: bool
    hall: str | None = None


class ShowOut(BaseModel):
    show_id: int
    title: str
    kind: str
    genre: str | None
    duration_text: str | None  # "1 soat 45 daq"
    age_rating: str | None
    meta_text: str  # "Drama · 1 soat 45 daq · 12+"
    poster_url: str | None
    price: int | None
    price_text: str | None  # "25 000"
    discounted_price: int | None
    discounted_text: str | None  # "−30% · 17 500"
    times: list[SessionTimeOut]


class SessionsOut(BaseModel):
    date: date  # the selected day
    dates: list[SessionDateOut]
    updated_text: str | None
    discount_percent: int | None
    currency_text: str
    shows: list[ShowOut]


def _day_bounds(d: date, now: datetime) -> tuple[datetime, datetime]:
    start = datetime.combine(d, time(0), tzinfo=now.tzinfo)
    return start, start + timedelta(days=1)


@router.get("/venues/{venue_id}/sessions", response_model=SessionsOut)
async def get_sessions(
    venue_id: int,
    db: DB,
    lang: LangDep,
    day: Annotated[date | None, Query(alias="date", description="YYYY-MM-DD, local date; default today")] = None,
) -> SessionsOut:
    v = await _get_venue(db, venue_id)
    pct = v.student_discount_percent
    now = local_now()
    today = now.date()
    selected = day or today

    # Date chips: today + the next 6 days that have sessions.
    week_start, _ = _day_bounds(today, now)
    week_end = week_start + timedelta(days=7)
    starts = (
        await db.execute(
            select(Session.starts_at).where(
                Session.venue_id == v.id, Session.starts_at >= week_start, Session.starts_at < week_end
            )
        )
    ).scalars().all()
    days = {s.astimezone(now.tzinfo).date() for s in starts}
    days.add(today)
    dates = [SessionDateOut(date=d, label=vt.date_label(d, lang, today)) for d in sorted(days)]

    d_start, d_end = _day_bounds(selected, now)
    rows = (
        (
            await db.execute(
                select(Session)
                .options(selectinload(Session.show))
                .where(Session.venue_id == v.id, Session.starts_at >= d_start, Session.starts_at < d_end)
                .order_by(Session.starts_at, Session.id)
            )
        )
        .scalars()
        .all()
    )

    shows: dict[int, ShowOut] = {}
    min_price: dict[int, int] = {}
    for s in rows:
        sh = s.show
        local = s.starts_at.astimezone(now.tzinfo)
        if sh.id not in shows:
            genre = tr(sh.genre, lang)
            dur = vt.duration_text(sh.duration_min, lang)
            shows[sh.id] = ShowOut(
                show_id=sh.id,
                title=tr(sh.title, lang) or "",
                kind=sh.kind.value,
                genre=genre,
                duration_text=dur,
                age_rating=sh.age_rating,
                meta_text=" · ".join(x for x in (genre, dur, sh.age_rating) if x),
                poster_url=media(sh.poster_url),
                price=None,
                price_text=None,
                discounted_price=None,
                discounted_text=None,
                times=[],
            )
        shows[sh.id].times.append(
            SessionTimeOut(
                session_id=s.id, time=f"{local:%H:%M}", starts_at=local, is_past=s.starts_at <= now, hall=s.hall
            )
        )
        if s.price is not None and (sh.id not in min_price or s.price < min_price[sh.id]):
            min_price[sh.id] = s.price

    for show_id, out in shows.items():
        price = min_price.get(show_id)
        if price is not None:
            pf = _price_fields(price, pct)
            out.price = price
            out.price_text = pf["price_text"]
            out.discounted_price = pf["discounted_price"]
            out.discounted_text = pf["discounted_text"]

    key = "afisha_updated" if v.category.kind == VenueKind.theatre else "sessions_updated"
    return SessionsOut(
        date=selected,
        dates=dates,
        updated_text=vt.updated_line(key, v.listing_updated_at, lang, now),
        discount_percent=pct,
        currency_text=vt.t("currency", lang),
        shows=list(shows.values()),
    )


# ======================================================================== courses


class CourseSectionOut(BaseModel):
    id: int
    name: str


class CourseOut(BaseModel):
    id: int
    title: str
    description: str | None
    section: str | None
    section_id: int | None
    days: list[int]
    days_text: str | None  # "Du, Chor, Ju"
    start_time: str | None  # "15:00"
    schedule_text: str | None  # "Du, Chor, Ju · 15:00"
    duration_text: str | None  # "6 oy"
    group_text: str | None  # "12 kishigacha guruh"
    price_monthly: int
    price_text: str  # "450 000"
    price_unit_text: str  # "soʻm/oy"
    discounted_price: int | None
    discounted_text: str | None


class CoursesOut(BaseModel):
    sections: list[CourseSectionOut]
    updated_text: str | None  # "Narxlar yangilandi: 1 hafta oldin"
    discount_percent: int | None
    items: list[CourseOut]


def _section_key(sec: CourseSection | None) -> str | None:
    if sec is None:
        return None
    return (sec.name or {}).get("uz", "").strip().lower() or f"#{sec.id}"


@router.get("/venues/{venue_id}/courses", response_model=CoursesOut)
async def get_courses(
    venue_id: int,
    db: DB,
    lang: LangDep,
    section: Annotated[str | None, Query(description="course section id or name")] = None,
) -> CoursesOut:
    v = await _get_venue(db, venue_id)
    pct = v.student_discount_percent
    courses = (
        (
            await db.execute(
                select(Course)
                .options(selectinload(Course.section))
                .where(Course.venue_id == v.id, Course.is_active.is_(True))
                .order_by(Course.sort, Course.id)
            )
        )
        .scalars()
        .all()
    )

    # Section chips: sections that have active courses, deduplicated by name.
    used = {c.section for c in courses if c.section is not None}
    chips: list[CourseSectionOut] = []
    seen: set[str] = set()
    for sec in sorted(used, key=lambda s: (s.sort, s.id)):
        k = _section_key(sec)
        if k in seen:
            continue
        seen.add(k)
        chips.append(CourseSectionOut(id=sec.id, name=tr(sec.name, lang) or ""))

    wanted: str | None = None
    if section is not None and section.strip():
        q = section.strip()
        if q.isdigit():
            sec = await db.get(CourseSection, int(q))
            wanted = _section_key(sec) if sec is not None and sec.venue_id == v.id else "\x00none"
        else:
            ql = q.lower()
            wanted = "\x00none"
            for sec in used:
                if any(isinstance(n, str) and n.strip().lower() == ql for n in (sec.name or {}).values()):
                    wanted = _section_key(sec)
                    break

    items: list[CourseOut] = []
    for c in courses:
        if wanted is not None and _section_key(c.section) != wanted:
            continue
        days = vt.days_text(c.days, lang)
        start = f"{c.start_time:%H:%M}" if c.start_time else None
        pf = _price_fields(c.price_monthly, pct)
        items.append(
            CourseOut(
                id=c.id,
                title=tr(c.title, lang) or "",
                description=tr(c.description, lang),
                section=tr(c.section.name, lang) if c.section else None,
                section_id=c.section_id,
                days=sorted({int(d) for d in (c.days or [])}),
                days_text=days,
                start_time=start,
                schedule_text=" · ".join(x for x in (days, start) if x) or None,
                duration_text=vt.months_text(c.duration_months, lang),
                group_text=vt.group_text(c.max_group, lang),
                price_monthly=c.price_monthly,
                price_text=pf["price_text"] or "",
                price_unit_text=vt.t("per_month", lang),
                discounted_price=pf["discounted_price"],
                discounted_text=pf["discounted_text"],
            )
        )
    return CoursesOut(
        sections=chips,
        updated_text=vt.updated_line("prices_updated", v.listing_updated_at, lang),
        discount_percent=pct,
        items=items,
    )


class EnrollIn(BaseModel):
    name: str = Field(min_length=1, max_length=128)
    phone: str = Field(min_length=1, max_length=32)
    note: str | None = Field(default=None, max_length=2000)


class EnrollOut(BaseModel):
    id: int
    status: str


@router.post("/courses/{course_id}/enroll", response_model=EnrollOut, status_code=status.HTTP_201_CREATED)
async def enroll(course_id: int, body: EnrollIn, db: DB, user: OptionalUser) -> EnrollOut:
    course = (
        await db.execute(select(Course).options(selectinload(Course.venue)).where(Course.id == course_id))
    ).scalar_one_or_none()
    if course is None or not course.is_active or not course.venue.is_active:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "not_found")
    phone = normalize_phone(body.phone)
    if phone is None:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "invalid_phone")
    name = body.name.strip()
    if not name:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "name_required")
    e = Enrollment(
        course_id=course.id,
        user_id=user.id if user else None,
        name=name,
        phone=phone,
        note=(body.note or "").strip() or None,
        status=RequestStatus.new,
    )
    db.add(e)
    await db.commit()
    return EnrollOut(id=e.id, status=e.status.value)


# ======================================================================== reviews

MAX_PHOTOS = 5
MAX_PHOTO_BYTES = 8 * 1024 * 1024
MAX_PHOTO_SIDE = 1600
_PHOTO_TYPES = {"image/jpeg", "image/jpg", "image/png", "image/webp"}
# Some Android HTTP clients send images without a specific type; the decoder still
# checks that the bytes are a JPEG/PNG/WebP image.
_GENERIC_TYPES = {"", "application/octet-stream"}
HEADER_PHOTOS = 12


class ReviewOut(BaseModel):
    id: int
    author_name: str  # "Aziza M."
    initial: str  # "A"
    rating: int
    text: str | None
    created_text: str  # "3 kun oldin"
    created_at: datetime
    photos: list[str]
    is_mine: bool


class ReviewsOut(BaseModel):
    rating: float
    rating_count: int
    distribution: dict[str, int]  # {"5": n, ..., "1": n}
    photos: list[str]
    photo_count: int
    my_review: ReviewOut | None
    items: list[ReviewOut]
    total: int


def _review_out(r: Review, lang: str, user: User | None, now: datetime) -> ReviewOut:
    return ReviewOut(
        id=r.id,
        author_name=r.author_name,
        initial=vt.initial(r.author_name),
        rating=r.rating,
        text=r.text,
        created_text=vt.relative_day_text(r.created_at, lang, now),
        created_at=r.created_at.astimezone(now.tzinfo),
        photos=[u for u in (media(p.url) for p in r.photos) if u],
        is_mine=user is not None and r.user_id == user.id,
    )


async def _recompute_rating(db: DB, venue_id: int) -> None:
    await db.flush()
    avg, cnt = (
        await db.execute(
            select(func.avg(Review.rating), func.count(Review.id)).where(
                Review.venue_id == venue_id, Review.status == ReviewStatus.published
            )
        )
    ).one()
    await db.execute(
        update(Venue)
        .where(Venue.id == venue_id)
        .values(rating_avg=round(float(avg), 2) if avg is not None else 0.0, rating_count=int(cnt or 0))
    )


async def _load_review(db: DB, review_id: int) -> Review:
    return (
        await db.execute(
            select(Review)
            .options(selectinload(Review.photos))
            .where(Review.id == review_id)
            .execution_options(populate_existing=True)
        )
    ).scalar_one()


async def _my_review(db: DB, venue_id: int, user: User) -> Review | None:
    return (
        await db.execute(
            select(Review)
            .options(selectinload(Review.photos))
            .where(Review.venue_id == venue_id, Review.user_id == user.id)
        )
    ).scalar_one_or_none()


def _encode_photo(data: bytes) -> bytes:
    """Decode an uploaded image, fix orientation, shrink to 1600px, return JPEG bytes."""
    with Image.open(io.BytesIO(data)) as img:
        if img.format not in ("JPEG", "PNG", "WEBP", "MPO"):
            raise ValueError("unsupported format")
        img.load()
        im = ImageOps.exif_transpose(img) or img
        if im.mode in ("RGBA", "LA", "P"):
            im = im.convert("RGBA")
            bg = Image.new("RGB", im.size, (255, 255, 255))
            bg.paste(im, mask=im.getchannel("A"))
            im = bg
        elif im.mode != "RGB":
            im = im.convert("RGB")
        im.thumbnail((MAX_PHOTO_SIDE, MAX_PHOTO_SIDE), Image.Resampling.LANCZOS)
        buf = io.BytesIO()
        im.save(buf, "JPEG", quality=85, optimize=True)
        return buf.getvalue()


async def _read_photos(files: list[UploadFile]) -> list[bytes]:
    """Validate and re-encode uploads before anything touches the database."""
    files = [f for f in files if f is not None and (f.filename or f.size)]
    if len(files) > MAX_PHOTOS:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "too_many_photos")
    out: list[bytes] = []
    for f in files:
        ctype = (f.content_type or "").split(";")[0].strip().lower()
        if ctype not in _PHOTO_TYPES and ctype not in _GENERIC_TYPES:
            raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "invalid_photo")
        data = await f.read(MAX_PHOTO_BYTES + 1)
        if len(data) > MAX_PHOTO_BYTES:
            raise HTTPException(status.HTTP_413_REQUEST_ENTITY_TOO_LARGE, "photo_too_large")
        if not data:
            raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "invalid_photo")
        try:
            out.append(await asyncio.to_thread(_encode_photo, data))
        except Exception:  # noqa: BLE001 - any decoder error means a bad upload
            raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "invalid_photo") from None
    return out


def _review_dir(review_id: int) -> Path:
    return Path(get_settings().media_dir) / "reviews" / str(review_id)


def _write_file(path: Path, data: bytes) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)


async def _store_photos(db: DB, review: Review, photos: list[bytes], start_sort: int = 0) -> list[Path]:
    written: list[Path] = []
    for i, data in enumerate(photos):
        name = f"{uuid.uuid4().hex}.jpg"
        path = _review_dir(review.id) / name
        await asyncio.to_thread(_write_file, path, data)
        written.append(path)
        db.add(
            VenuePhoto(
                venue_id=review.venue_id,
                review_id=review.id,
                url=f"reviews/{review.id}/{name}",
                sort=start_sort + i,
            )
        )
    return written


def _remove_files(paths: list[Path]) -> None:
    for p in paths:
        try:
            p.unlink(missing_ok=True)
        except OSError:
            log.warning("could not remove %s", p)


def _media_path(url: str) -> Path | None:
    if url.startswith(("http://", "https://")):
        return None
    return Path(get_settings().media_dir) / url.lstrip("/")


PhotosField = Annotated[list[UploadFile] | None, File(description="up to 5 images (jpeg/png/webp)")]
PhotosAltField = Annotated[list[UploadFile] | None, File(alias="photos[]", include_in_schema=False)]


@router.get("/venues/{venue_id}/reviews", response_model=ReviewsOut)
async def list_reviews(venue_id: int, db: DB, lang: LangDep, user: OptionalUser, page: PageDep) -> ReviewsOut:
    v = await _get_venue(db, venue_id)
    now = local_now()
    published = (Review.venue_id == v.id, Review.status == ReviewStatus.published)

    dist = {str(n): 0 for n in (5, 4, 3, 2, 1)}
    for rating, n in (
        await db.execute(select(Review.rating, func.count(Review.id)).where(*published).group_by(Review.rating))
    ).all():
        if str(rating) in dist:
            dist[str(rating)] = int(n)
    total = sum(dist.values())

    photo_q = select(VenuePhoto).join(Review, VenuePhoto.review_id == Review.id).where(*published)
    photo_count = (await db.execute(select(func.count()).select_from(photo_q.subquery()))).scalar_one()
    header_photos = (
        (
            await db.execute(
                photo_q.order_by(VenuePhoto.created_at.desc(), VenuePhoto.id.desc()).limit(HEADER_PHOTOS)
            )
        )
        .scalars()
        .all()
    )

    rows = (
        (
            await db.execute(
                select(Review)
                .options(selectinload(Review.photos))
                .where(*published)
                .order_by(Review.created_at.desc(), Review.id.desc())
                .limit(page.limit)
                .offset(page.offset)
            )
        )
        .scalars()
        .all()
    )

    mine = await _my_review(db, v.id, user) if user else None
    return ReviewsOut(
        rating=round(v.rating_avg or 0.0, 1),
        rating_count=v.rating_count or 0,
        distribution=dist,
        photos=[u for u in (media(p.url) for p in header_photos) if u],
        photo_count=int(photo_count),
        my_review=_review_out(mine, lang, user, now) if mine else None,
        items=[_review_out(r, lang, user, now) for r in rows],
        total=total,
    )


@router.post("/venues/{venue_id}/reviews", response_model=ReviewOut, status_code=status.HTTP_201_CREATED)
async def create_review(
    venue_id: int,
    db: DB,
    lang: LangDep,
    user: CurrentUser,
    rating: Annotated[int, Form(ge=1, le=5)],
    text: Annotated[str | None, Form(max_length=4000)] = None,
    photos: PhotosField = None,
    photos_alt: PhotosAltField = None,
) -> ReviewOut:
    v = await _get_venue(db, venue_id)
    if await _my_review(db, v.id, user) is not None:
        raise HTTPException(status.HTTP_409_CONFLICT, "already_reviewed")
    images = await _read_photos((photos or []) + (photos_alt or []))

    review = Review(
        venue_id=v.id,
        user_id=user.id,
        author_name=vt.short_name(user.name),
        rating=rating,
        text=(text or "").strip() or None,
        status=ReviewStatus.published,
    )
    db.add(review)
    try:
        await db.flush()
    except IntegrityError:
        await db.rollback()
        raise HTTPException(status.HTTP_409_CONFLICT, "already_reviewed") from None

    written: list[Path] = []
    try:
        written = await _store_photos(db, review, images)
        await _recompute_rating(db, v.id)
        await db.commit()
    except IntegrityError:
        await db.rollback()
        _remove_files(written)
        raise HTTPException(status.HTTP_409_CONFLICT, "already_reviewed") from None
    except BaseException:
        await db.rollback()
        _remove_files(written)
        raise

    review = await _load_review(db, review.id)
    return _review_out(review, lang, user, local_now())


@router.put("/venues/{venue_id}/reviews/mine", response_model=ReviewOut)
async def update_review(
    venue_id: int,
    request: Request,
    db: DB,
    lang: LangDep,
    user: CurrentUser,
    rating: Annotated[int | None, Form(ge=1, le=5)] = None,
    text: Annotated[str | None, Form(max_length=4000)] = None,
    photos: PhotosField = None,
    photos_alt: PhotosAltField = None,
    clear_photos: Annotated[bool, Form(description="remove all photos (when no new ones are sent)")] = False,
) -> ReviewOut:
    """Multipart, every field optional. ``text`` sent as an empty string clears it.
    Sending ``photos`` replaces all existing photos of the review."""
    v = await _get_venue(db, venue_id)
    review = await _my_review(db, v.id, user)
    if review is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "not_found")
    images = await _read_photos((photos or []) + (photos_alt or []))

    if rating is not None:
        review.rating = rating
    # FastAPI turns an empty form value into the default (None), so look at the raw
    # form to tell "text not sent" (keep) from "text sent empty" (clear).
    form = await request.form()
    if "text" in form:
        raw = form.get("text")
        review.text = (raw.strip() if isinstance(raw, str) else "") or None
    review.author_name = vt.short_name(user.name)

    old_files: list[Path] = []
    if images or clear_photos:
        old_files = [p for p in (_media_path(ph.url) for ph in review.photos) if p is not None]
        await db.execute(delete(VenuePhoto).where(VenuePhoto.review_id == review.id))

    written: list[Path] = []
    try:
        if images:
            written = await _store_photos(db, review, images)
        await _recompute_rating(db, v.id)
        await db.commit()
    except BaseException:
        await db.rollback()
        _remove_files(written)
        raise
    _remove_files(old_files)

    review = await _load_review(db, review.id)
    return _review_out(review, lang, user, local_now())


@router.delete("/venues/{venue_id}/reviews/mine", status_code=status.HTTP_204_NO_CONTENT)
async def delete_review(venue_id: int, db: DB, user: CurrentUser) -> Response:
    v = await _get_venue(db, venue_id)
    review = await _my_review(db, v.id, user)
    if review is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "not_found")
    review_id = review.id
    await db.execute(delete(VenuePhoto).where(VenuePhoto.review_id == review_id))
    await db.execute(delete(Review).where(Review.id == review_id))
    await _recompute_rating(db, v.id)
    await db.commit()
    await asyncio.to_thread(shutil.rmtree, _review_dir(review_id), True)
    return Response(status_code=status.HTTP_204_NO_CONTENT)
