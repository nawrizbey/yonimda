"""Database models.

Localized text columns (type ``I18n``) are JSONB objects like
``{"uz": "Lola kafesi", "ru": "Кафе Лола", "en": "Lola cafe"}``; "uz" is always
present and is the fallback. Resolve them with ``app.i18n.tr``.

Opening hours (``Venue.hours``) are JSONB: a list of 7 entries, Monday first. Each entry
is ``null`` (closed that day) or a list of ``["HH:MM", "HH:MM"]`` intervals. A close time
less than or equal to the open time means the interval runs past midnight.
``Venue.always_open`` marks a venue open around the clock. See ``app.hours``.
"""

from __future__ import annotations

import enum
from datetime import datetime, time

from sqlalchemy import (
    BigInteger,
    Boolean,
    CheckConstraint,
    DateTime,
    Enum,
    Float,
    ForeignKey,
    Index,
    Integer,
    SmallInteger,
    String,
    Text,
    Time,
    UniqueConstraint,
    func,
)
from sqlalchemy.dialects.postgresql import ARRAY, JSONB
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.db import Base

I18n = dict[str, str]


def _now_col() -> Mapped[datetime]:
    return mapped_column(DateTime(timezone=True), server_default=func.now(), nullable=False)


class VenueKind(str, enum.Enum):
    """Decides which extra tab a venue page shows."""

    general = "general"  # Umumiy + Sharhlar
    food = "food"  # + Menyu
    cinema = "cinema"  # + Seanslar
    theatre = "theatre"  # + Seanslar (spektakllar)
    education = "education"  # + Kurslar


class UserRole(str, enum.Enum):
    user = "user"
    owner = "owner"
    admin = "admin"


class Lang(str, enum.Enum):
    uz = "uz"
    ru = "ru"
    en = "en"


class StudentStatus(str, enum.Enum):
    pending = "pending"
    verified = "verified"
    rejected = "rejected"


class PriceUnit(str, enum.Enum):
    """How ``Venue.price_from`` is shown on category lists."""

    check = "check"  # "~35 000 so'm" average bill (restaurants, cafes)
    ticket = "ticket"  # cinema/theatre ticket
    hour = "hour"  # "10 000/soat"
    month = "month"  # "300 000/oy" (education)
    entry = "entry"  # one-off entry fee


class VenueEventType(str, enum.Enum):
    """Analytics events shown in the business panel."""

    view = "view"
    direction = "direction"
    call = "call"
    qr_visit = "qr_visit"
    favorite = "favorite"


class RequestStatus(str, enum.Enum):
    new = "new"
    in_progress = "in_progress"
    done = "done"
    rejected = "rejected"


class ReviewStatus(str, enum.Enum):
    published = "published"
    hidden = "hidden"


class ShowKind(str, enum.Enum):
    movie = "movie"
    play = "play"
    concert = "concert"
    other = "other"


# --------------------------------------------------------------------------- geo


class City(Base):
    __tablename__ = "cities"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    slug: Mapped[str] = mapped_column(String(64), unique=True)
    name: Mapped[I18n] = mapped_column(JSONB)
    lat: Mapped[float] = mapped_column(Float)
    lng: Mapped[float] = mapped_column(Float)
    sort: Mapped[int] = mapped_column(Integer, default=0)
    is_active: Mapped[bool] = mapped_column(Boolean, default=True)

    def __str__(self) -> str:
        return self.name.get("uz", self.slug)


class Category(Base):
    __tablename__ = "categories"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    slug: Mapped[str] = mapped_column(String(64), unique=True)
    name: Mapped[I18n] = mapped_column(JSONB)
    # Singular form for venue cards ("Kafe"); plural/list title uses ``name``.
    icon: Mapped[str] = mapped_column(String(64), default="place")
    kind: Mapped[VenueKind] = mapped_column(Enum(VenueKind, name="venue_kind"), default=VenueKind.general)
    sort: Mapped[int] = mapped_column(Integer, default=0)
    is_active: Mapped[bool] = mapped_column(Boolean, default=True)

    def __str__(self) -> str:
        return self.name.get("uz", self.slug)


class Venue(Base):
    __tablename__ = "venues"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    city_id: Mapped[int] = mapped_column(ForeignKey("cities.id"), index=True)
    category_id: Mapped[int] = mapped_column(ForeignKey("categories.id"), index=True)
    owner_id: Mapped[int | None] = mapped_column(ForeignKey("users.id", ondelete="SET NULL"), nullable=True)

    name: Mapped[I18n] = mapped_column(JSONB)
    description: Mapped[I18n | None] = mapped_column(JSONB, nullable=True)
    landmark: Mapped[I18n | None] = mapped_column(JSONB, nullable=True)  # "Mo'ljal"
    address: Mapped[I18n] = mapped_column(JSONB)
    lat: Mapped[float] = mapped_column(Float)
    lng: Mapped[float] = mapped_column(Float)
    phone: Mapped[str | None] = mapped_column(String(32), nullable=True)

    hours: Mapped[list | None] = mapped_column(JSONB, nullable=True)
    always_open: Mapped[bool] = mapped_column(Boolean, default=False)

    # Nearest public transport stop.
    transit_stop: Mapped[I18n | None] = mapped_column(JSONB, nullable=True)
    transit_stop_distance_m: Mapped[int | None] = mapped_column(Integer, nullable=True)
    transit_routes: Mapped[list[str]] = mapped_column(ARRAY(String(16)), default=list)

    # Student discount ("Talaba -10%"). Applies to menu items with discount_eligible,
    # and to session tickets / courses of the venue.
    student_discount_percent: Mapped[int | None] = mapped_column(SmallInteger, nullable=True)
    discount_note: Mapped[I18n | None] = mapped_column(JSONB, nullable=True)  # "tushlik menyusiga"
    discount_hours: Mapped[str | None] = mapped_column(String(64), nullable=True)  # "11:00-16:00", daily
    # Free-form student deal for venues without a percent ("Choy bepul", "Talaba kombo 22 000").
    # Shown as the card badge when ``student_discount_percent`` is empty. Added to existing
    # databases by ``app.db.SCHEMA_UPGRADES``.
    student_offer: Mapped[str | None] = mapped_column(String(60), nullable=True)

    # Price shown on category lists. For cinema/theatre/education it is computed from
    # sessions/courses when not set.
    price_from: Mapped[int | None] = mapped_column(Integer, nullable=True)
    price_unit: Mapped[PriceUnit | None] = mapped_column(Enum(PriceUnit, name="price_unit"), nullable=True)
    is_free: Mapped[bool] = mapped_column(Boolean, default=False)  # "kirish bepul"

    # Free-form feature tags: "first_lesson_free", "kids", "vegetarian", "late_night", ...
    # The hidden tag "demo" marks invented demo venues (``is_demo`` in the API); it is
    # never shown to users. Remove it in the admin panel once the data is real.
    tags: Mapped[list[str]] = mapped_column(ARRAY(String(32)), default=list)

    is_verified: Mapped[bool] = mapped_column(Boolean, default=False)  # "Tasdiqlangan"
    subscription_plan: Mapped[str | None] = mapped_column(String(32), nullable=True)  # "start"
    subscription_until: Mapped[datetime | None] = mapped_column(DateTime(timezone=True), nullable=True)

    rating_avg: Mapped[float] = mapped_column(Float, default=0.0)
    rating_count: Mapped[int] = mapped_column(Integer, default=0)

    # When the venue-specific listing (menu/sessions/courses) was last edited.
    listing_updated_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True), nullable=True)

    is_active: Mapped[bool] = mapped_column(Boolean, default=True)
    created_at: Mapped[datetime] = _now_col()

    city: Mapped[City] = relationship()
    category: Mapped[Category] = relationship()
    photos: Mapped[list[VenuePhoto]] = relationship(
        back_populates="venue", order_by="VenuePhoto.sort", cascade="all, delete-orphan"
    )

    __table_args__ = (Index("ix_venues_lat_lng", "lat", "lng"),)

    def __str__(self) -> str:
        return self.name.get("uz", f"#{self.id}")


class VenuePhoto(Base):
    __tablename__ = "venue_photos"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    venue_id: Mapped[int] = mapped_column(ForeignKey("venues.id", ondelete="CASCADE"), index=True)
    review_id: Mapped[int | None] = mapped_column(ForeignKey("reviews.id", ondelete="CASCADE"), nullable=True)
    url: Mapped[str] = mapped_column(String(512))  # relative to media root, e.g. "venues/12/a.jpg", or absolute URL
    sort: Mapped[int] = mapped_column(Integer, default=0)
    created_at: Mapped[datetime] = _now_col()

    venue: Mapped[Venue] = relationship(back_populates="photos")


# --------------------------------------------------------------------------- food


class MenuSection(Base):
    __tablename__ = "menu_sections"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    venue_id: Mapped[int] = mapped_column(ForeignKey("venues.id", ondelete="CASCADE"), index=True)
    name: Mapped[I18n] = mapped_column(JSONB)
    sort: Mapped[int] = mapped_column(Integer, default=0)

    venue: Mapped[Venue] = relationship()
    items: Mapped[list[MenuItem]] = relationship(
        back_populates="section", order_by="MenuItem.sort", cascade="all, delete-orphan"
    )

    def __str__(self) -> str:
        return self.name.get("uz", f"#{self.id}")


class MenuItem(Base):
    __tablename__ = "menu_items"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    section_id: Mapped[int] = mapped_column(ForeignKey("menu_sections.id", ondelete="CASCADE"), index=True)
    name: Mapped[I18n] = mapped_column(JSONB)
    description: Mapped[I18n | None] = mapped_column(JSONB, nullable=True)
    price: Mapped[int] = mapped_column(Integer)  # so'm
    price_updated_at: Mapped[datetime] = _now_col()  # "Narx: bugun"
    # Meal tags used by the budget search: "lunch", "breakfast", "dinner", "coffee",
    # "tea", "dessert", "fast_food", "vegetarian", "drink", ...
    tags: Mapped[list[str]] = mapped_column(ARRAY(String(32)), default=list)
    discount_eligible: Mapped[bool] = mapped_column(Boolean, default=True)
    photo_url: Mapped[str | None] = mapped_column(String(512), nullable=True)
    is_available: Mapped[bool] = mapped_column(Boolean, default=True)
    sort: Mapped[int] = mapped_column(Integer, default=0)

    section: Mapped[MenuSection] = relationship(back_populates="items")

    def __str__(self) -> str:
        return self.name.get("uz", f"#{self.id}")


# ------------------------------------------------------------------ cinema/theatre


class Show(Base):
    """A film, play or concert. Shown at venues through ``Session`` rows."""

    __tablename__ = "shows"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    kind: Mapped[ShowKind] = mapped_column(Enum(ShowKind, name="show_kind"), default=ShowKind.movie)
    title: Mapped[I18n] = mapped_column(JSONB)
    genre: Mapped[I18n | None] = mapped_column(JSONB, nullable=True)
    description: Mapped[I18n | None] = mapped_column(JSONB, nullable=True)
    duration_min: Mapped[int | None] = mapped_column(Integer, nullable=True)
    age_rating: Mapped[str | None] = mapped_column(String(8), nullable=True)  # "12+"
    poster_url: Mapped[str | None] = mapped_column(String(512), nullable=True)

    def __str__(self) -> str:
        return self.title.get("uz", f"#{self.id}")


class Session(Base):
    __tablename__ = "sessions"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    venue_id: Mapped[int] = mapped_column(ForeignKey("venues.id", ondelete="CASCADE"), index=True)
    show_id: Mapped[int] = mapped_column(ForeignKey("shows.id", ondelete="CASCADE"), index=True)
    starts_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), index=True)
    price: Mapped[int | None] = mapped_column(Integer, nullable=True)
    hall: Mapped[str | None] = mapped_column(String(64), nullable=True)

    venue: Mapped[Venue] = relationship()
    show: Mapped[Show] = relationship()


# ---------------------------------------------------------------------- education


class CourseSection(Base):
    __tablename__ = "course_sections"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    venue_id: Mapped[int] = mapped_column(ForeignKey("venues.id", ondelete="CASCADE"), index=True)
    name: Mapped[I18n] = mapped_column(JSONB)  # "Tillar", "IT"
    sort: Mapped[int] = mapped_column(Integer, default=0)

    venue: Mapped[Venue] = relationship()

    def __str__(self) -> str:
        return self.name.get("uz", f"#{self.id}")


class Course(Base):
    __tablename__ = "courses"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    venue_id: Mapped[int] = mapped_column(ForeignKey("venues.id", ondelete="CASCADE"), index=True)
    section_id: Mapped[int | None] = mapped_column(
        ForeignKey("course_sections.id", ondelete="SET NULL"), nullable=True, index=True
    )
    title: Mapped[I18n] = mapped_column(JSONB)
    description: Mapped[I18n | None] = mapped_column(JSONB, nullable=True)
    # ISO weekdays 1..7 (Monday=1).
    days: Mapped[list[int]] = mapped_column(ARRAY(SmallInteger), default=list)
    start_time: Mapped[time | None] = mapped_column(Time, nullable=True)
    duration_months: Mapped[int | None] = mapped_column(Integer, nullable=True)
    max_group: Mapped[int | None] = mapped_column(Integer, nullable=True)
    price_monthly: Mapped[int] = mapped_column(Integer)
    is_active: Mapped[bool] = mapped_column(Boolean, default=True)
    sort: Mapped[int] = mapped_column(Integer, default=0)

    venue: Mapped[Venue] = relationship()
    section: Mapped[CourseSection | None] = relationship()

    def __str__(self) -> str:
        return self.title.get("uz", f"#{self.id}")


class Enrollment(Base):
    """"Yozilish" request for a course."""

    __tablename__ = "enrollments"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    course_id: Mapped[int] = mapped_column(ForeignKey("courses.id", ondelete="CASCADE"), index=True)
    user_id: Mapped[int | None] = mapped_column(ForeignKey("users.id", ondelete="SET NULL"), nullable=True)
    name: Mapped[str] = mapped_column(String(128))
    phone: Mapped[str] = mapped_column(String(32))
    note: Mapped[str | None] = mapped_column(Text, nullable=True)
    status: Mapped[RequestStatus] = mapped_column(Enum(RequestStatus, name="request_status"), default=RequestStatus.new)
    created_at: Mapped[datetime] = _now_col()

    course: Mapped[Course] = relationship()


# ---------------------------------------------------------------------- users


class User(Base):
    __tablename__ = "users"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    phone: Mapped[str] = mapped_column(String(32), unique=True)  # E.164, "+998901234567"
    name: Mapped[str | None] = mapped_column(String(128), nullable=True)
    lang: Mapped[Lang] = mapped_column(Enum(Lang, name="lang"), default=Lang.uz)
    city_id: Mapped[int | None] = mapped_column(ForeignKey("cities.id"), nullable=True)
    role: Mapped[UserRole] = mapped_column(Enum(UserRole, name="user_role"), default=UserRole.user)
    is_active: Mapped[bool] = mapped_column(Boolean, default=True)
    created_at: Mapped[datetime] = _now_col()

    def __str__(self) -> str:
        return self.name or self.phone


class StudentProfile(Base):
    """Student verification for discounts (student ID card photo, checked by an admin)."""

    __tablename__ = "student_profiles"

    user_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), primary_key=True)
    full_name: Mapped[str] = mapped_column(String(128))
    university: Mapped[str] = mapped_column(String(128))  # "UrDU"
    course_year: Mapped[int | None] = mapped_column(SmallInteger, nullable=True)
    card_photo_url: Mapped[str | None] = mapped_column(String(512), nullable=True)
    status: Mapped[StudentStatus] = mapped_column(
        Enum(StudentStatus, name="student_status"), default=StudentStatus.pending
    )
    reject_reason: Mapped[str | None] = mapped_column(String(256), nullable=True)
    verified_at: Mapped[datetime | None] = mapped_column(DateTime(timezone=True), nullable=True)
    created_at: Mapped[datetime] = _now_col()

    user: Mapped[User] = relationship()


class VenueEvent(Base):
    """Analytics: views, direction requests, calls, QR visits."""

    __tablename__ = "venue_events"

    id: Mapped[int] = mapped_column(BigInteger, primary_key=True)
    venue_id: Mapped[int] = mapped_column(ForeignKey("venues.id", ondelete="CASCADE"))
    type: Mapped[VenueEventType] = mapped_column(Enum(VenueEventType, name="venue_event_type"))
    user_id: Mapped[int | None] = mapped_column(ForeignKey("users.id", ondelete="SET NULL"), nullable=True)
    created_at: Mapped[datetime] = _now_col()

    __table_args__ = (Index("ix_venue_events_venue_type_time", "venue_id", "type", "created_at"),)


class QrRedemption(Base):
    """One row per redeemed student QR token: enforces one-time use (``token_hash`` is
    unique) and is the audit log of verified discount redemptions."""

    __tablename__ = "qr_redemptions"

    id: Mapped[int] = mapped_column(BigInteger, primary_key=True)
    token_hash: Mapped[str] = mapped_column(String(64), unique=True)  # sha256 hex
    user_id: Mapped[int | None] = mapped_column(ForeignKey("users.id", ondelete="SET NULL"), nullable=True, index=True)
    venue_id: Mapped[int | None] = mapped_column(ForeignKey("venues.id", ondelete="SET NULL"), nullable=True, index=True)
    scanned_by: Mapped[int | None] = mapped_column(ForeignKey("users.id", ondelete="SET NULL"), nullable=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now(), index=True)


class SearchLog(Base):
    """Every search; budget searches with no results are "unmet demand" for businesses."""

    __tablename__ = "search_logs"

    id: Mapped[int] = mapped_column(BigInteger, primary_key=True)
    user_id: Mapped[int | None] = mapped_column(ForeignKey("users.id", ondelete="SET NULL"), nullable=True)
    city_id: Mapped[int | None] = mapped_column(ForeignKey("cities.id"), nullable=True)
    query: Mapped[str] = mapped_column(String(256))
    # Parsed budget query: {"tags": ["lunch"], "max_price": 20000, "radius_m": 1500, "open_now": false, ...}
    parsed: Mapped[dict | None] = mapped_column(JSONB, nullable=True)
    # Normalized label for grouping demand, e.g. "Tushlik 15 000 so'mgacha".
    demand_key: Mapped[str | None] = mapped_column(String(128), nullable=True, index=True)
    results_count: Mapped[int] = mapped_column(Integer, default=0)
    lat: Mapped[float | None] = mapped_column(Float, nullable=True)
    lng: Mapped[float | None] = mapped_column(Float, nullable=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), server_default=func.now(), index=True)


class OtpCode(Base):
    __tablename__ = "otp_codes"

    id: Mapped[int] = mapped_column(BigInteger, primary_key=True)
    phone: Mapped[str] = mapped_column(String(32), index=True)
    code_hash: Mapped[str] = mapped_column(String(128))
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True))
    attempts: Mapped[int] = mapped_column(Integer, default=0)
    used: Mapped[bool] = mapped_column(Boolean, default=False)
    created_at: Mapped[datetime] = _now_col()


class Favorite(Base):
    __tablename__ = "favorites"

    user_id: Mapped[int] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), primary_key=True)
    venue_id: Mapped[int] = mapped_column(ForeignKey("venues.id", ondelete="CASCADE"), primary_key=True)
    created_at: Mapped[datetime] = _now_col()


class Review(Base):
    __tablename__ = "reviews"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    venue_id: Mapped[int] = mapped_column(ForeignKey("venues.id", ondelete="CASCADE"), index=True)
    user_id: Mapped[int | None] = mapped_column(ForeignKey("users.id", ondelete="SET NULL"), nullable=True)
    author_name: Mapped[str] = mapped_column(String(128))  # shown as "Aziza M."
    rating: Mapped[int] = mapped_column(SmallInteger)
    text: Mapped[str | None] = mapped_column(Text, nullable=True)
    status: Mapped[ReviewStatus] = mapped_column(
        Enum(ReviewStatus, name="review_status"), default=ReviewStatus.published
    )
    created_at: Mapped[datetime] = _now_col()

    venue: Mapped[Venue] = relationship()
    photos: Mapped[list[VenuePhoto]] = relationship(order_by="VenuePhoto.sort", viewonly=True)

    __table_args__ = (
        CheckConstraint("rating BETWEEN 1 AND 5", name="ck_review_rating"),
        UniqueConstraint("venue_id", "user_id", name="uq_review_venue_user"),
    )


class BusinessRequest(Base):
    """"Maskan qo'shish" — a business owner asks to add their venue."""

    __tablename__ = "business_requests"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    user_id: Mapped[int | None] = mapped_column(ForeignKey("users.id", ondelete="SET NULL"), nullable=True)
    venue_name: Mapped[str] = mapped_column(String(256))
    category_id: Mapped[int | None] = mapped_column(ForeignKey("categories.id"), nullable=True)
    address: Mapped[str] = mapped_column(String(512))
    landmark: Mapped[str | None] = mapped_column(String(256), nullable=True)
    contact_name: Mapped[str] = mapped_column(String(128))
    phone: Mapped[str] = mapped_column(String(32))
    lat: Mapped[float | None] = mapped_column(Float, nullable=True)
    lng: Mapped[float | None] = mapped_column(Float, nullable=True)
    note: Mapped[str | None] = mapped_column(Text, nullable=True)
    status: Mapped[RequestStatus] = mapped_column(Enum(RequestStatus, name="request_status"), default=RequestStatus.new)
    created_at: Mapped[datetime] = _now_col()


class Feedback(Base):
    """"Yordam va aloqa" messages."""

    __tablename__ = "feedback"

    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    user_id: Mapped[int | None] = mapped_column(ForeignKey("users.id", ondelete="SET NULL"), nullable=True)
    contact: Mapped[str | None] = mapped_column(String(128), nullable=True)
    message: Mapped[str] = mapped_column(Text)
    status: Mapped[RequestStatus] = mapped_column(Enum(RequestStatus, name="request_status"), default=RequestStatus.new)
    created_at: Mapped[datetime] = _now_col()


__all__ = [
    "Base",
    "BusinessRequest",
    "Category",
    "City",
    "Course",
    "CourseSection",
    "Enrollment",
    "Favorite",
    "Feedback",
    "Lang",
    "MenuItem",
    "MenuSection",
    "OtpCode",
    "RequestStatus",
    "Review",
    "ReviewStatus",
    "SearchLog",
    "Session",
    "Show",
    "ShowKind",
    "StudentProfile",
    "StudentStatus",
    "PriceUnit",
    "QrRedemption",
    "User",
    "UserRole",
    "Venue",
    "VenueKind",
    "VenueEvent",
    "VenueEventType",
    "VenuePhoto",
]
