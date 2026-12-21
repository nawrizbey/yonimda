"""Admin panel (SQLAdmin) at ``/admin``.

Login: ``ADMIN_USERNAME`` / ``ADMIN_PASSWORD`` from settings. Every table has a view.
Extras:

* Localized JSONB columns (``name``, ``address``, ...) are edited as plain text, one
  language per line (``uz: Lola kafesi`` / ``ru: ...`` / ``en: ...``); JSON or a single
  plain line (taken as ``uz``) are accepted too. Lists show the ``uz`` text.
* ``hours`` is edited as one line ("09:00-23:00" = every day) or 7 lines (Du..Ya),
  ``yopiq`` / ``-`` for a day off; JSON is accepted too.
* Array columns (tags, routes, course days) are comma-separated text.
* Date-times are entered and shown in the local timezone (``settings.timezone``).
* ``/admin/upload``: image upload for venue photos, show posters and menu item photos
  (re-encoded to JPEG, longest side <= 1600 px, stored under ``settings.media_dir``).
* Student verification: "Tasdiqlash" / "Rad etish" actions; the private student card
  photo is served only through ``/admin/student-card/<user_id>``.
* Business requests: "Maskan yaratish" action creates an inactive draft venue.

All links inside the admin are relative or built with ``request.url_for`` so the panel
works under a path prefix (uvicorn ``--root-path``).
"""

from __future__ import annotations

import asyncio
import hashlib
import hmac
import io
import json
import logging
import re
import time as _time
import uuid
from collections import defaultdict, deque
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Any
from zoneinfo import ZoneInfo

from markupsafe import Markup
from PIL import Image, ImageOps
from sqladmin import Admin, BaseView, ModelView, action, expose
from sqladmin.authentication import AuthenticationBackend
from sqladmin.fields import DateTimeField as _SqDateTimeField
from sqladmin.formatters import BASE_FORMATTERS
from sqladmin.forms import ModelConverter, converts
from sqlalchemy import Integer, func, select, update
from sqlalchemy.orm import selectinload
from starlette.datastructures import UploadFile
from starlette.exceptions import HTTPException
from starlette.middleware import Middleware
from starlette.middleware.sessions import SessionMiddleware
from starlette.requests import Request
from starlette.responses import FileResponse, RedirectResponse, Response
from wtforms import FloatField, IntegerField, StringField, TextAreaField, validators

from app.cards import DEMO_TAG, media
from app.config import get_settings
from app.db import SessionLocal, engine
from app.models import (
    BusinessRequest,
    Category,
    City,
    Course,
    CourseSection,
    Enrollment,
    Favorite,
    Feedback,
    MenuItem,
    MenuSection,
    OtpCode,
    QrRedemption,
    RequestStatus,
    Review,
    SearchLog,
    Session,
    Show,
    StudentProfile,
    StudentStatus,
    User,
    UserRole,
    Venue,
    VenueEvent,
    VenuePhoto,
)

log = logging.getLogger("yonimda.admin")

TEMPLATES_DIR = Path(__file__).parent / "admin_templates"
MAX_UPLOAD_BYTES = 15 * 1024 * 1024
MAX_IMAGE_SIDE = 1600
LANGS = ("uz", "ru", "en")


def _tz() -> ZoneInfo:
    return ZoneInfo(get_settings().timezone)


def private_dir() -> Path:
    """Private files (student cards). Never served by the public /media mount."""
    return Path(get_settings().media_dir).parent / "private"


# =========================================================================== text helpers


def format_i18n(value: Any) -> str:
    if not value:
        return ""
    if not isinstance(value, dict):
        return json.dumps(value, ensure_ascii=False)
    keys = [k for k in LANGS if k in value] + [k for k in value if k not in LANGS]
    return "\n".join(f"{k}: {value[k]}" for k in keys if value[k] not in (None, ""))


_LANG_LINE = re.compile(r"^\s*([a-z]{2})\s*:\s?(.*)$")


def parse_i18n(raw: str | None) -> dict[str, str] | None:
    """``"uz: A\\nru: B"`` / JSON object / plain text (-> uz). Blank -> None."""
    text = (raw or "").strip()
    if not text:
        return None
    if text.startswith("{"):
        try:
            data = json.loads(text)
        except ValueError as e:
            raise ValueError("Notoʻgʻri JSON") from e
        if not isinstance(data, dict):
            raise ValueError("JSON obyekt boʻlishi kerak")
        out = {str(k): str(v).strip() for k, v in data.items() if v not in (None, "")}
    else:
        lines = text.splitlines()
        first = _LANG_LINE.match(lines[0])
        if not first or first.group(1) not in LANGS:
            out = {"uz": text}
        else:
            out = {}
            cur = None
            for line in lines:
                m = _LANG_LINE.match(line)
                if m and m.group(1) in LANGS:
                    cur = m.group(1)
                    out[cur] = m.group(2).strip()
                elif cur is not None:
                    out[cur] = (out[cur] + "\n" + line).strip()
            out = {k: v for k, v in out.items() if v}
    if not out.get("uz"):
        raise ValueError("Oʻzbekcha (uz) matn majburiy")
    return out


_DAYS = ["Du", "Se", "Chor", "Pa", "Ju", "Sha", "Ya"]
_DAY_PREFIX = re.compile(r"^\s*(Chor|Sha|Du|Se|Pa|Ju|Ya)\b\.?\s*[:\-–]?\s*", re.IGNORECASE)
_SPAN = re.compile(r"^(\d{1,2}):(\d{2})\s*[-–]\s*(\d{1,2}):(\d{2})$")
_CLOSED = {"", "-", "–", "yopiq", "dam", "dam olish", "closed", "null"}


def _parse_spans(text: str) -> list[list[str]] | None:
    text = text.strip()
    if text.lower() in _CLOSED:
        return None
    spans = []
    for part in re.split(r"[,;]", text):
        part = part.strip()
        if not part:
            continue
        m = _SPAN.match(part)
        if not m:
            raise ValueError(f"Vaqt formati notoʻgʻri: {part!r} (masalan 09:00-23:00)")
        h1, m1, h2, m2 = (int(x) for x in m.groups())
        if h2 == 24 and m2 == 0:
            h2 = 0
        if not (0 <= h1 < 24 and 0 <= h2 < 24 and m1 < 60 and m2 < 60):
            raise ValueError(f"Vaqt notoʻgʻri: {part!r}")
        spans.append([f"{h1:02d}:{m1:02d}", f"{h2:02d}:{m2:02d}"])
    return spans or None


def parse_hours(raw: str | None) -> list | None:
    text = (raw or "").strip()
    if not text:
        return None
    if text.startswith("["):
        try:
            data = json.loads(text)
        except ValueError as e:
            raise ValueError("Notoʻgʻri JSON") from e
        if not isinstance(data, list) or len(data) != 7:
            raise ValueError("7 kunlik roʻyxat boʻlishi kerak (Dushanbadan boshlab)")
        out = []
        for day in data:
            if not day:
                out.append(None)
                continue
            out.append(_parse_spans(", ".join(f"{a}-{b}" for a, b in day)))
        return out
    lines = [ln for ln in text.splitlines() if ln.strip()]
    if len(lines) == 1 and not _DAY_PREFIX.match(lines[0]):
        spans = _parse_spans(lines[0])
        return [spans] * 7
    if len(lines) != 7:
        raise ValueError("Bitta qator (har kuni) yoki 7 qator (Du…Ya) kiriting")
    return [_parse_spans(_DAY_PREFIX.sub("", ln, count=1)) for ln in lines]


def format_hours(value: Any) -> str:
    if not value:
        return ""
    if not isinstance(value, list) or len(value) != 7:
        return json.dumps(value, ensure_ascii=False)

    def span(day):
        if not day:
            return "yopiq"
        return ", ".join(f"{a}-{b}" for a, b in day)

    spans = [span(d) for d in value]
    if len(set(spans)) == 1 and spans[0] != "yopiq":
        return spans[0]
    return "\n".join(f"{_DAYS[i]}: {s}" for i, s in enumerate(spans))


# =========================================================================== form fields


def _with_render_kw(kwargs: dict, **extra: Any) -> dict:
    rk = dict(kwargs.pop("render_kw", None) or {})
    for k, v in extra.items():
        rk.setdefault(k, v)
    kwargs["render_kw"] = rk
    return kwargs


class I18nField(TextAreaField):
    def __init__(self, label=None, validators=None, **kwargs):
        _with_render_kw(kwargs, rows=3, placeholder="uz: …\nru: …\nen: …")
        super().__init__(label, validators, **kwargs)

    def _value(self) -> str:
        if self.raw_data:
            return self.raw_data[0]
        return format_i18n(self.data)

    def process_formdata(self, valuelist):
        if valuelist:
            self.data = None
            self.data = parse_i18n(valuelist[0])


class HoursField(TextAreaField):
    def __init__(self, label=None, validators=None, **kwargs):
        _with_render_kw(kwargs, rows=3, placeholder="09:00-23:00  (har kuni)\nyoki 7 qator: Du: 09:00-18:00 … Ya: yopiq")
        kwargs.setdefault(
            "description",
            "Bitta qator = har kuni. 7 qator = Du…Ya. Yopiq kun: «yopiq». "
            "Yarim tundan oʻtsa: 18:00-02:00. Kecha-kunduz uchun «always open» belgisini qoʻying.",
        )
        super().__init__(label, validators, **kwargs)

    def _value(self) -> str:
        if self.raw_data:
            return self.raw_data[0]
        return format_hours(self.data)

    def process_formdata(self, valuelist):
        if valuelist:
            self.data = None
            self.data = parse_hours(valuelist[0])


class JSONTextField(TextAreaField):
    def __init__(self, label=None, validators=None, **kwargs):
        _with_render_kw(kwargs, rows=3)
        super().__init__(label, validators, **kwargs)

    def _value(self) -> str:
        if self.raw_data:
            return self.raw_data[0]
        if self.data is None:
            return ""
        return json.dumps(self.data, ensure_ascii=False)

    def process_formdata(self, valuelist):
        if valuelist:
            text = (valuelist[0] or "").strip()
            self.data = None
            if text:
                try:
                    self.data = json.loads(text)
                except ValueError as e:
                    raise ValueError("Notoʻgʻri JSON") from e


class StrListField(StringField):
    """Comma-separated list of strings."""

    def __init__(self, label=None, validators=None, **kwargs):
        _with_render_kw(kwargs, placeholder="vergul bilan: a, b, c")
        super().__init__(label, validators, **kwargs)

    def _value(self) -> str:
        if self.raw_data:
            return self.raw_data[0]
        return ", ".join(str(x) for x in (self.data or []))

    def process_formdata(self, valuelist):
        if valuelist:
            self.data = [x.strip() for x in re.split(r"[,\n]", valuelist[0] or "") if x.strip()]

    def process_data(self, value):
        self.data = list(value or [])


class IntListField(StrListField):
    """Comma-separated integers (course weekdays: Du=1 … Ya=7)."""

    def __init__(self, label=None, validators=None, **kwargs):
        _with_render_kw(kwargs, placeholder="1, 3, 5  (Du=1 … Ya=7)")
        super().__init__(label, validators, **kwargs)

    def process_formdata(self, valuelist):
        if valuelist:
            parts = [x.strip() for x in re.split(r"[,\s]+", valuelist[0] or "") if x.strip()]
            self.data = []
            try:
                self.data = [int(x) for x in parts]
            except ValueError as e:
                raise ValueError("Faqat butun sonlar, vergul bilan") from e


class LocalDateTimeField(_SqDateTimeField):
    """Shown and entered in the local timezone; stored timezone-aware."""

    def _value(self) -> str:
        if self.raw_data:
            return " ".join(self.raw_data)
        if not self.data:
            return ""
        d = self.data
        if d.tzinfo is not None:
            d = d.astimezone(_tz())
        return d.strftime(self.format[0])

    def process_formdata(self, valuelist):
        super().process_formdata(valuelist)
        if isinstance(self.data, datetime) and self.data.tzinfo is None:
            self.data = self.data.replace(tzinfo=_tz())


I18N_KEYS = {"name", "title", "description", "landmark", "address", "transit_stop", "discount_note", "genre"}


def _option_label(obj: Any) -> str:
    if isinstance(obj, (MenuSection, CourseSection)):
        return f"{obj.venue} · {obj}"
    if isinstance(obj, Course):
        return f"{obj.venue} · {obj}"
    if isinstance(obj, User):
        return f"{obj.phone} · {obj.name}" if obj.name else obj.phone
    return str(obj)


class YonimdaConverter(ModelConverter):
    @converts("JSON", "JSONB")
    def conv_json(self, model, prop, kwargs):
        if prop.key == "hours":
            return HoursField(**kwargs)
        if prop.key in I18N_KEYS:
            return I18nField(**kwargs)
        return JSONTextField(**kwargs)

    @converts("Float")
    def conv_float(self, model, prop, kwargs):
        return FloatField(**kwargs)

    @converts("DateTime")
    def conv_datetime(self, model, prop, kwargs):
        return LocalDateTimeField(**kwargs)

    @converts("sqlalchemy.dialects.postgresql.base.ARRAY", "sqlalchemy.sql.sqltypes.ARRAY")
    def conv_ARRAY(self, model, prop, kwargs):  # noqa: N802 (name from the base class)
        item_type = getattr(prop.columns[0].type, "item_type", None)
        if isinstance(item_type, Integer):
            return IntListField(**kwargs)
        return StrListField(**kwargs)

    async def _prepare_select_options(self, prop, session_maker):
        target = prop.mapper.class_
        stmt = select(target)
        if target in (MenuSection, CourseSection, Course):
            stmt = stmt.options(selectinload(target.venue))
        async with session_maker() as session:
            objs = (await session.execute(stmt)).scalars().unique().all()
        return [(str(self._get_identifier_value(o)), _option_label(o)) for o in objs]


# =========================================================================== shared view bits


def _fmt_dt(value: datetime) -> str:
    if value.tzinfo is not None:
        value = value.astimezone(_tz())
    return value.strftime("%Y-%m-%d %H:%M")


def _fmt_dict(value: dict) -> str:
    if "uz" in value:
        return str(value["uz"])
    return json.dumps(value, ensure_ascii=False)


def _fmt_list(value: list) -> str:
    return ", ".join(str(x) for x in value)


TYPE_FORMATTERS = {
    **BASE_FORMATTERS,
    datetime: _fmt_dt,
    dict: _fmt_dict,
    list: _fmt_list,
}


def _thumb(path: str | None, height: int = 48) -> Markup:
    url = media(path)
    if not url:
        return Markup("")
    return Markup('<a href="{0}" target="_blank"><img src="{0}" style="height:{1}px;border-radius:4px"></a>').format(
        url, height
    )


def _pks(request: Request) -> list[int]:
    out = []
    for p in request.query_params.get("pks", "").split(","):
        p = p.strip()
        if p.isdigit():
            out.append(int(p))
    return out


def _now() -> datetime:
    return datetime.now(timezone.utc)


async def touch_listing(venue_id: int | None) -> None:
    """Menu/sessions/courses changed -> "yangilandi: bugun"."""
    if not venue_id:
        return
    async with SessionLocal() as s:
        await s.execute(update(Venue).where(Venue.id == venue_id).values(listing_updated_at=func.now()))
        await s.commit()


async def recompute_venue_ratings(venue_ids: list[int]) -> None:
    from app.seed import recompute_ratings

    async with SessionLocal() as s:
        await recompute_ratings(s, venue_ids)
        await s.commit()


class Base(ModelView):
    form_converter = YonimdaConverter
    column_type_formatters = TYPE_FORMATTERS
    page_size = 25
    page_size_options = [25, 50, 100, 200]

    async def get_detail_value(self, obj: Any, prop: str):
        value, formatted = await super().get_detail_value(obj, prop)
        if prop in self._detail_formatters or prop in self._relation_names:
            return value, formatted
        if isinstance(value, dict):
            formatted = Markup("<pre style='margin:0'>{}</pre>").format(format_i18n(value))
        elif isinstance(value, list) and prop == "hours":
            formatted = Markup("<pre style='margin:0'>{}</pre>").format(format_hours(value))
        return value, formatted


# =========================================================================== views: catalog


class CityAdmin(Base, model=City):
    name = "Shahar"
    name_plural = "Shaharlar"
    icon = "fa-solid fa-city"
    category = "Katalog"
    column_list = [City.id, City.slug, City.name, City.lat, City.lng, City.sort, City.is_active]
    column_searchable_list = [City.slug, City.name]
    column_sortable_list = [City.id, City.slug, City.sort]
    column_labels = {City.slug: "Slug", City.name: "Nomi", City.sort: "Tartib", City.is_active: "Faol"}


class CategoryAdmin(Base, model=Category):
    name = "Toifa"
    name_plural = "Toifalar"
    icon = "fa-solid fa-tags"
    category = "Katalog"
    column_list = [Category.id, Category.slug, Category.name, Category.kind, Category.icon, Category.sort, Category.is_active]
    column_searchable_list = [Category.slug, Category.name]
    column_sortable_list = [Category.id, Category.sort, Category.slug]
    column_default_sort = "sort"
    column_labels = {
        Category.slug: "Slug",
        Category.name: "Nomi",
        Category.kind: "Turi (tab)",
        Category.icon: "Ikonka",
        Category.sort: "Tartib",
        Category.is_active: "Faol",
    }


class VenueAdmin(Base, model=Venue):
    name = "Maskan"
    name_plural = "Maskanlar"
    icon = "fa-solid fa-location-dot"
    category = "Katalog"
    column_list = [
        Venue.id,
        Venue.name,
        Venue.category,
        Venue.address,
        Venue.rating_avg,
        Venue.rating_count,
        Venue.student_discount_percent,
        Venue.owner_id,
        Venue.is_verified,
        Venue.is_active,
        "demo",
        "rasmlar",
    ]
    column_searchable_list = [Venue.name, Venue.address, Venue.phone]
    column_sortable_list = [Venue.id, Venue.rating_avg, Venue.rating_count, Venue.created_at, Venue.is_active]
    column_default_sort = ("id", True)
    form_excluded_columns = [Venue.photos, Venue.rating_avg, Venue.rating_count, Venue.created_at]
    column_labels = {
        Venue.name: "Nomi",
        Venue.category: "Toifa",
        Venue.city: "Shahar",
        Venue.description: "Tavsif",
        Venue.landmark: "Moʻljal",
        Venue.address: "Manzil",
        Venue.lat: "Kenglik (lat)",
        Venue.lng: "Uzunlik (lng)",
        Venue.phone: "Telefon",
        Venue.hours: "Ish vaqti",
        Venue.always_open: "Kecha-kunduz ochiq",
        Venue.transit_stop: "Bekat",
        Venue.transit_stop_distance_m: "Bekatgacha (m)",
        Venue.transit_routes: "Avtobus yoʻnalishlari",
        Venue.student_discount_percent: "Talaba chegirmasi %",
        Venue.discount_note: "Chegirma izohi",
        Venue.discount_hours: "Chegirma vaqti (11:00-16:00)",
        Venue.student_offer: "Talaba taklifi (foizsiz)",
        Venue.price_from: "Narx (dan)",
        Venue.price_unit: "Narx birligi",
        Venue.is_free: "Kirish bepul",
        Venue.tags: "Teglar",
        Venue.is_verified: "Tasdiqlangan",
        Venue.subscription_plan: "Obuna",
        Venue.subscription_until: "Obuna muddati",
        Venue.rating_avg: "Reyting",
        Venue.rating_count: "Sharhlar",
        Venue.listing_updated_at: "Roʻyxat yangilangan",
        Venue.is_active: "Faol",
        Venue.owner_id: "Egasi (user id)",
        Venue.photos: "Rasmlar",
        "rasmlar": "Rasmlar",
        "demo": "Demo",
    }
    column_formatters = {
        "rasmlar": lambda m, a: Markup('<a href="../upload?venue_id={}">+ rasm</a>').format(m.id),
        "demo": lambda m, a: "demo" if DEMO_TAG in (m.tags or []) else "",
    }
    column_formatters_detail = {
        "photos": lambda m, a: [_thumb(p.url, 96) for p in (m.photos or [])],
        "rasmlar": lambda m, a: Markup('<a href="../../upload?venue_id={}">Rasm yuklash</a>').format(m.id),
    }
    column_details_list = [
        Venue.id,
        Venue.name,
        Venue.category,
        Venue.city,
        Venue.owner_id,
        Venue.description,
        Venue.landmark,
        Venue.address,
        Venue.lat,
        Venue.lng,
        Venue.phone,
        Venue.hours,
        Venue.always_open,
        Venue.transit_stop,
        Venue.transit_stop_distance_m,
        Venue.transit_routes,
        Venue.student_discount_percent,
        Venue.discount_note,
        Venue.discount_hours,
        Venue.student_offer,
        Venue.price_from,
        Venue.price_unit,
        Venue.is_free,
        Venue.tags,
        Venue.is_verified,
        Venue.subscription_plan,
        Venue.subscription_until,
        Venue.rating_avg,
        Venue.rating_count,
        Venue.listing_updated_at,
        Venue.is_active,
        Venue.created_at,
        Venue.photos,
        "rasmlar",
    ]

    async def scaffold_form(self, rules=None):
        form = await super().scaffold_form(rules)
        # owner_id has no relationship on the model, so SQLAdmin skips it; add it by hand.
        form.owner_id = IntegerField(
            "Egasi (user id)",
            validators=[validators.Optional()],
            description="Foydalanuvchi ID si (biznes paneli uchun). Boʻsh = egasi yoʻq.",
        )
        return form

    async def _set_demo(self, request: Request, demo: bool) -> Response:
        pks = _pks(request)
        if pks:
            async with SessionLocal() as db:
                for v in (await db.scalars(select(Venue).where(Venue.id.in_(pks)))).all():
                    tags = [t for t in (v.tags or []) if t != DEMO_TAG]
                    v.tags = [DEMO_TAG, *tags] if demo else tags
                await db.commit()
        return RedirectResponse(request.url_for("admin:list", identity=self.identity), status_code=302)

    @action(
        name="unmark_demo",
        label="Haqiqiy maʼlumot (demo belgisini olib tashlash)",
        confirmation_message="Tanlangan maskanlardan «demo» belgisi olib tashlansinmi?",
        add_in_detail=True,
        add_in_list=True,
    )
    async def unmark_demo(self, request: Request) -> Response:
        return await self._set_demo(request, False)

    @action(name="mark_demo", label="Demo deb belgilash", add_in_detail=True, add_in_list=True)
    async def mark_demo(self, request: Request) -> Response:
        return await self._set_demo(request, True)

    @action(name="recompute_rating", label="Reytingni qayta hisoblash", add_in_detail=True, add_in_list=True)
    async def recompute_rating(self, request: Request) -> Response:
        pks = _pks(request)
        if pks:
            await recompute_venue_ratings(pks)
        return RedirectResponse(request.url_for("admin:list", identity=self.identity), status_code=302)


class VenuePhotoAdmin(Base, model=VenuePhoto):
    name = "Maskan rasmi"
    name_plural = "Maskan rasmlari"
    icon = "fa-solid fa-image"
    category = "Katalog"
    column_list = [VenuePhoto.id, VenuePhoto.venue, VenuePhoto.url, VenuePhoto.review_id, VenuePhoto.sort, VenuePhoto.created_at]
    column_sortable_list = [VenuePhoto.id, VenuePhoto.sort, VenuePhoto.created_at]
    column_searchable_list = ["venue.name"]
    column_default_sort = ("id", True)
    form_excluded_columns = [VenuePhoto.created_at]
    column_labels = {VenuePhoto.venue: "Maskan", VenuePhoto.url: "Rasm", VenuePhoto.review_id: "Sharh", VenuePhoto.sort: "Tartib"}
    column_formatters = {VenuePhoto.url: lambda m, a: _thumb(m.url)}
    column_formatters_detail = {VenuePhoto.url: lambda m, a: _thumb(m.url, 240)}

    async def after_model_delete(self, model: VenuePhoto, request: Request) -> None:
        _delete_media_file(model.url)


def _delete_media_file(path: str | None) -> None:
    if not path or path.startswith(("http://", "https://")):
        return
    root = Path(get_settings().media_dir).resolve()
    target = (root / path).resolve()
    if target.is_relative_to(root) and target.is_file():
        try:
            target.unlink()
        except OSError:
            log.warning("could not delete %s", target)


# =========================================================================== views: food


class MenuSectionAdmin(Base, model=MenuSection):
    name = "Menyu boʻlimi"
    name_plural = "Menyu boʻlimlari"
    icon = "fa-solid fa-list"
    category = "Menyu"
    column_list = [MenuSection.id, MenuSection.venue, MenuSection.name, MenuSection.sort]
    column_searchable_list = [MenuSection.name, "venue.name"]
    column_sortable_list = [MenuSection.id, MenuSection.sort]
    form_excluded_columns = [MenuSection.items]
    column_details_exclude_list = [MenuSection.items]
    column_labels = {MenuSection.venue: "Maskan", MenuSection.name: "Nomi", MenuSection.sort: "Tartib"}

    async def after_model_change(self, data, model, is_created, request) -> None:
        await touch_listing(model.venue_id)


class MenuItemAdmin(Base, model=MenuItem):
    name = "Taom"
    name_plural = "Menyu (taomlar)"
    icon = "fa-solid fa-utensils"
    category = "Menyu"
    column_list = [
        MenuItem.id,
        MenuItem.section,
        MenuItem.name,
        MenuItem.price,
        MenuItem.tags,
        MenuItem.discount_eligible,
        MenuItem.is_available,
        MenuItem.price_updated_at,
        MenuItem.photo_url,
    ]
    column_searchable_list = [MenuItem.name, MenuItem.description]
    column_sortable_list = [MenuItem.id, MenuItem.price, MenuItem.price_updated_at, MenuItem.sort]
    form_excluded_columns = [MenuItem.price_updated_at]
    column_labels = {
        MenuItem.section: "Boʻlim",
        MenuItem.name: "Nomi",
        MenuItem.description: "Tavsif",
        MenuItem.price: "Narx (soʻm)",
        MenuItem.tags: "Teglar (lunch, coffee, …)",
        MenuItem.discount_eligible: "Chegirma amal qiladi",
        MenuItem.is_available: "Mavjud",
        MenuItem.price_updated_at: "Narx yangilangan",
        MenuItem.photo_url: "Rasm",
        MenuItem.sort: "Tartib",
    }
    column_formatters = {
        MenuItem.section: lambda m, a: f"{m.section.venue} · {m.section}" if m.section else "",
        MenuItem.photo_url: lambda m, a: _thumb(m.photo_url, 36),
    }
    form_args = {"tags": {"description": "lunch, breakfast, dinner, coffee, tea, dessert, drink, fast_food, vegetarian"}}

    def list_query(self, request: Request):
        return select(MenuItem).options(selectinload(MenuItem.section).selectinload(MenuSection.venue))

    async def on_model_change(self, data, model, is_created, request) -> None:
        if not is_created and "price" in data and data["price"] != model.price:
            data["price_updated_at"] = _now()

    async def after_model_change(self, data, model, is_created, request) -> None:
        async with SessionLocal() as s:
            venue_id = (
                await s.execute(select(MenuSection.venue_id).where(MenuSection.id == model.section_id))
            ).scalar_one_or_none()
        await touch_listing(venue_id)


# =========================================================================== views: shows


class ShowAdmin(Base, model=Show):
    name = "Film / spektakl"
    name_plural = "Filmlar va spektakllar"
    icon = "fa-solid fa-film"
    category = "Afisha"
    column_list = [Show.id, Show.kind, Show.title, Show.genre, Show.duration_min, Show.age_rating, Show.poster_url, "poster"]
    column_searchable_list = [Show.title]
    column_sortable_list = [Show.id, Show.duration_min]
    column_labels = {
        Show.kind: "Turi",
        Show.title: "Nomi",
        Show.genre: "Janr",
        Show.description: "Tavsif",
        Show.duration_min: "Davomiyligi (daq)",
        Show.age_rating: "Yosh",
        Show.poster_url: "Afisha rasmi",
        "poster": "Yuklash",
    }
    column_formatters = {
        Show.poster_url: lambda m, a: _thumb(m.poster_url, 48),
        "poster": lambda m, a: Markup('<a href="../upload?show_id={}">+ afisha</a>').format(m.id),
    }
    column_formatters_detail = {
        Show.poster_url: lambda m, a: _thumb(m.poster_url, 240),
        "poster": lambda m, a: Markup('<a href="../../upload?show_id={}">Afisha yuklash</a>').format(m.id),
    }
    column_details_list = [
        Show.id, Show.kind, Show.title, Show.genre, Show.description, Show.duration_min,
        Show.age_rating, Show.poster_url, "poster",
    ]


class SessionAdmin(Base, model=Session):
    name = "Seans"
    name_plural = "Seanslar"
    icon = "fa-solid fa-clock"
    category = "Afisha"
    column_list = [Session.id, Session.venue, Session.show, Session.starts_at, Session.price, Session.hall]
    column_searchable_list = ["show.title", "venue.name"]
    column_sortable_list = [Session.id, Session.starts_at, Session.price]
    column_default_sort = ("starts_at", True)
    column_labels = {
        Session.venue: "Maskan",
        Session.show: "Film / spektakl",
        Session.starts_at: "Boshlanishi (mahalliy vaqt)",
        Session.price: "Narx (soʻm)",
        Session.hall: "Zal",
    }

    async def after_model_change(self, data, model, is_created, request) -> None:
        await touch_listing(model.venue_id)


# =========================================================================== views: education


class CourseSectionAdmin(Base, model=CourseSection):
    name = "Kurs boʻlimi"
    name_plural = "Kurs boʻlimlari"
    icon = "fa-solid fa-folder"
    category = "Taʼlim"
    column_list = [CourseSection.id, CourseSection.venue, CourseSection.name, CourseSection.sort]
    column_searchable_list = [CourseSection.name, "venue.name"]
    column_sortable_list = [CourseSection.id, CourseSection.sort]
    column_labels = {CourseSection.venue: "Maskan", CourseSection.name: "Nomi", CourseSection.sort: "Tartib"}


class CourseAdmin(Base, model=Course):
    name = "Kurs"
    name_plural = "Kurslar"
    icon = "fa-solid fa-graduation-cap"
    category = "Taʼlim"
    column_list = [
        Course.id,
        Course.venue,
        Course.section,
        Course.title,
        Course.days,
        Course.start_time,
        Course.duration_months,
        Course.price_monthly,
        Course.is_active,
    ]
    column_searchable_list = [Course.title, "venue.name"]
    column_sortable_list = [Course.id, Course.price_monthly, Course.sort]
    column_labels = {
        Course.venue: "Maskan",
        Course.section: "Boʻlim",
        Course.title: "Nomi",
        Course.description: "Tavsif",
        Course.days: "Kunlar (Du=1…Ya=7)",
        Course.start_time: "Boshlanish vaqti",
        Course.duration_months: "Davomiyligi (oy)",
        Course.max_group: "Guruh (max)",
        Course.price_monthly: "Oylik narx",
        Course.is_active: "Faol",
        Course.sort: "Tartib",
    }

    async def after_model_change(self, data, model, is_created, request) -> None:
        await touch_listing(model.venue_id)


class EnrollmentAdmin(Base, model=Enrollment):
    name = "Kursga yozilish"
    name_plural = "Kursga yozilishlar"
    icon = "fa-solid fa-user-plus"
    category = "Soʻrovlar"
    column_list = [Enrollment.id, Enrollment.course, Enrollment.name, Enrollment.phone, Enrollment.status, Enrollment.created_at]
    column_searchable_list = [Enrollment.name, Enrollment.phone]
    column_sortable_list = [Enrollment.id, Enrollment.created_at, Enrollment.status]
    column_default_sort = ("id", True)
    form_excluded_columns = [Enrollment.created_at]
    column_labels = {
        Enrollment.course: "Kurs",
        Enrollment.name: "Ism",
        Enrollment.phone: "Telefon",
        Enrollment.note: "Izoh",
        Enrollment.status: "Holat",
        Enrollment.created_at: "Yuborilgan",
    }


# =========================================================================== views: users


class UserAdmin(Base, model=User):
    name = "Foydalanuvchi"
    name_plural = "Foydalanuvchilar"
    icon = "fa-solid fa-user"
    category = "Foydalanuvchilar"
    column_list = [User.id, User.phone, User.name, User.role, User.lang, User.city_id, User.is_active, User.created_at]
    column_searchable_list = [User.phone, User.name]
    column_sortable_list = [User.id, User.created_at, User.role]
    column_default_sort = ("id", True)
    form_excluded_columns = [User.created_at]
    column_labels = {
        User.phone: "Telefon",
        User.name: "Ism",
        User.role: "Rol",
        User.lang: "Til",
        User.city_id: "Shahar",
        User.is_active: "Faol",
        User.created_at: "Roʻyxatdan oʻtgan",
    }


def _card_link(m: StudentProfile, prefix: str, height: int | None = None) -> Markup:
    if not m.card_photo_url:
        return Markup("—")
    url = f"{prefix}student-card/{m.user_id}"
    if height:
        return Markup('<a href="{0}" target="_blank"><img src="{0}" style="max-height:{1}px;border-radius:6px"></a>').format(
            url, height
        )
    return Markup('<a href="{}" target="_blank">Koʻrish</a>').format(url)


class StudentProfileAdmin(Base, model=StudentProfile):
    name = "Talaba"
    name_plural = "Talabalar (tasdiqlash)"
    icon = "fa-solid fa-id-card"
    category = "Foydalanuvchilar"
    column_list = [
        StudentProfile.user_id,
        StudentProfile.user,
        StudentProfile.full_name,
        StudentProfile.university,
        StudentProfile.course_year,
        StudentProfile.status,
        StudentProfile.card_photo_url,
        StudentProfile.created_at,
        StudentProfile.verified_at,
    ]
    column_searchable_list = [StudentProfile.full_name, StudentProfile.university]
    column_sortable_list = [StudentProfile.created_at, StudentProfile.status, StudentProfile.verified_at]
    column_default_sort = ("created_at", True)
    form_excluded_columns = [StudentProfile.created_at]
    column_labels = {
        StudentProfile.user_id: "ID",
        StudentProfile.user: "Foydalanuvchi",
        StudentProfile.full_name: "F.I.Sh.",
        StudentProfile.university: "OTM",
        StudentProfile.course_year: "Kurs",
        StudentProfile.status: "Holat",
        StudentProfile.card_photo_url: "Guvohnoma",
        StudentProfile.reject_reason: "Rad etish sababi",
        StudentProfile.verified_at: "Tasdiqlangan",
        StudentProfile.created_at: "Yuborilgan",
    }
    column_formatters = {StudentProfile.card_photo_url: lambda m, a: _card_link(m, "../")}
    column_formatters_detail = {StudentProfile.card_photo_url: lambda m, a: _card_link(m, "../../", height=420)}

    async def _set_status(self, request: Request, status: StudentStatus) -> Response:
        pks = _pks(request)
        if pks:
            async with SessionLocal() as s:
                values: dict[str, Any] = {"status": status}
                if status == StudentStatus.verified:
                    values.update(verified_at=func.now(), reject_reason=None)
                else:
                    values.update(
                        verified_at=None,
                        reject_reason=func.coalesce(
                            StudentProfile.reject_reason, "Guvohnoma rasmi tasdiqlanmadi"
                        ),
                    )
                await s.execute(update(StudentProfile).where(StudentProfile.user_id.in_(pks)).values(**values))
                await s.commit()
        return RedirectResponse(request.url_for("admin:list", identity=self.identity), status_code=302)

    @action(
        name="approve",
        label="Tasdiqlash",
        confirmation_message="Tanlangan talabalarni tasdiqlaysizmi?",
        add_in_detail=True,
        add_in_list=True,
    )
    async def approve(self, request: Request) -> Response:
        return await self._set_status(request, StudentStatus.verified)

    @action(
        name="reject",
        label="Rad etish",
        confirmation_message="Rad etilsinmi? (Sababni tahrirlash oynasida yozish mumkin)",
        add_in_detail=True,
        add_in_list=True,
    )
    async def reject(self, request: Request) -> Response:
        return await self._set_status(request, StudentStatus.rejected)


class FavoriteAdmin(Base, model=Favorite):
    name = "Saqlangan"
    name_plural = "Saqlanganlar"
    icon = "fa-solid fa-heart"
    category = "Foydalanuvchilar"
    can_create = False
    can_edit = False
    column_list = [Favorite.user_id, Favorite.venue_id, Favorite.created_at]
    column_sortable_list = [Favorite.created_at]
    column_labels = {Favorite.user_id: "Foydalanuvchi", Favorite.venue_id: "Maskan", Favorite.created_at: "Vaqt"}


class ReviewAdmin(Base, model=Review):
    name = "Sharh"
    name_plural = "Sharhlar"
    icon = "fa-solid fa-star"
    category = "Foydalanuvchilar"
    column_list = [Review.id, Review.venue, Review.author_name, Review.rating, Review.text, Review.status, Review.created_at]
    column_searchable_list = [Review.author_name, Review.text]
    column_sortable_list = [Review.id, Review.rating, Review.created_at, Review.status]
    column_default_sort = ("created_at", True)
    form_excluded_columns = [Review.photos, Review.created_at]
    column_labels = {
        Review.venue: "Maskan",
        Review.author_name: "Muallif",
        Review.rating: "Baho",
        Review.text: "Matn",
        Review.status: "Holat",
        Review.created_at: "Vaqt",
        Review.photos: "Rasmlar",
    }
    column_formatters_detail = {"photos": lambda m, a: [_thumb(p.url, 96) for p in (m.photos or [])]}

    async def after_model_change(self, data, model, is_created, request) -> None:
        await recompute_venue_ratings([model.venue_id])

    async def after_model_delete(self, model, request) -> None:
        await recompute_venue_ratings([model.venue_id])


class OtpCodeAdmin(Base, model=OtpCode):
    name = "SMS kod"
    name_plural = "SMS kodlar"
    icon = "fa-solid fa-key"
    category = "Foydalanuvchilar"
    can_create = False
    can_edit = False
    column_list = [OtpCode.id, OtpCode.phone, OtpCode.expires_at, OtpCode.attempts, OtpCode.used, OtpCode.created_at]
    column_details_exclude_list = [OtpCode.code_hash]
    column_searchable_list = [OtpCode.phone]
    column_sortable_list = [OtpCode.id, OtpCode.created_at]
    column_default_sort = ("id", True)


# =========================================================================== views: requests, stats


class BusinessRequestAdmin(Base, model=BusinessRequest):
    name = "Biznes soʻrovi"
    name_plural = "Maskan qoʻshish soʻrovlari"
    icon = "fa-solid fa-briefcase"
    category = "Soʻrovlar"
    column_list = [
        BusinessRequest.id,
        BusinessRequest.venue_name,
        BusinessRequest.category_id,
        BusinessRequest.address,
        BusinessRequest.contact_name,
        BusinessRequest.phone,
        BusinessRequest.user_id,
        BusinessRequest.status,
        BusinessRequest.created_at,
    ]
    column_searchable_list = [BusinessRequest.venue_name, BusinessRequest.phone, BusinessRequest.contact_name]
    column_sortable_list = [BusinessRequest.id, BusinessRequest.created_at, BusinessRequest.status]
    column_default_sort = ("id", True)
    form_excluded_columns = [BusinessRequest.created_at]
    column_labels = {
        BusinessRequest.venue_name: "Maskan nomi",
        BusinessRequest.category_id: "Toifa ID",
        BusinessRequest.address: "Manzil",
        "landmark": "Moʻljal",
        BusinessRequest.contact_name: "Aloqa uchun",
        BusinessRequest.phone: "Telefon",
        BusinessRequest.user_id: "Foydalanuvchi",
        BusinessRequest.note: "Izoh",
        BusinessRequest.status: "Holat",
        BusinessRequest.created_at: "Yuborilgan",
    }

    @action(
        name="create_venue",
        label="Maskan yaratish",
        confirmation_message="Tanlangan soʻrov(lar)dan nofaol (qoralama) maskan yaratilsinmi?",
        add_in_detail=True,
        add_in_list=True,
    )
    async def create_venue(self, request: Request) -> Response:
        pks = _pks(request)
        s = get_settings()
        created: list[int] = []
        async with SessionLocal() as db:
            city = (await db.execute(select(City).where(City.slug == s.default_city))).scalar_one_or_none()
            if city is None:
                city = (await db.execute(select(City).order_by(City.id).limit(1))).scalar_one_or_none()
            if city is None:
                raise HTTPException(400, "Avval shahar qoʻshing")
            first_category = (await db.execute(select(Category.id).order_by(Category.sort, Category.id).limit(1))).scalar()
            for pk in pks:
                br = await db.get(BusinessRequest, pk)
                if br is None:
                    continue
                category_id = br.category_id or first_category
                if category_id is None:
                    continue
                venue = Venue(
                    city_id=city.id,
                    category_id=category_id,
                    owner_id=br.user_id,
                    name={"uz": br.venue_name},
                    address={"uz": br.address},
                    landmark={"uz": br.landmark} if getattr(br, "landmark", None) else None,
                    lat=br.lat if br.lat is not None else city.lat,
                    lng=br.lng if br.lng is not None else city.lng,
                    phone=br.phone,
                    tags=[],
                    transit_routes=[],
                    is_active=False,
                    subscription_plan="start",
                    subscription_until=_now() + timedelta(days=30),
                )
                db.add(venue)
                if br.user_id:
                    user = await db.get(User, br.user_id)
                    if user is not None and user.role == UserRole.user:
                        user.role = UserRole.owner
                if br.status == RequestStatus.new:
                    br.status = RequestStatus.in_progress
                await db.flush()
                created.append(venue.id)
            await db.commit()
        if len(created) == 1:
            return RedirectResponse(request.url_for("admin:edit", identity="venue", pk=str(created[0])), status_code=302)
        return RedirectResponse(request.url_for("admin:list", identity="venue"), status_code=302)


class FeedbackAdmin(Base, model=Feedback):
    name = "Murojaat"
    name_plural = "Yordam va aloqa"
    icon = "fa-solid fa-envelope"
    category = "Soʻrovlar"
    column_list = [Feedback.id, Feedback.message, Feedback.contact, Feedback.user_id, Feedback.status, Feedback.created_at]
    column_searchable_list = [Feedback.message, Feedback.contact]
    column_sortable_list = [Feedback.id, Feedback.created_at, Feedback.status]
    column_default_sort = ("id", True)
    form_excluded_columns = [Feedback.created_at]
    column_labels = {
        Feedback.message: "Xabar",
        Feedback.contact: "Aloqa",
        Feedback.user_id: "Foydalanuvchi",
        Feedback.status: "Holat",
        Feedback.created_at: "Vaqt",
    }


class VenueEventAdmin(Base, model=VenueEvent):
    name = "Hodisa"
    name_plural = "Statistika hodisalari"
    icon = "fa-solid fa-chart-line"
    category = "Statistika"
    can_create = False
    can_edit = False
    column_list = [VenueEvent.id, VenueEvent.venue_id, VenueEvent.type, VenueEvent.user_id, VenueEvent.created_at]
    column_sortable_list = [VenueEvent.id, VenueEvent.created_at, VenueEvent.venue_id]
    column_default_sort = ("id", True)
    column_labels = {VenueEvent.venue_id: "Maskan", VenueEvent.type: "Turi", VenueEvent.user_id: "Foydalanuvchi"}


class SearchLogAdmin(Base, model=SearchLog):
    name = "Qidiruv"
    name_plural = "Qidiruvlar (talab)"
    icon = "fa-solid fa-magnifying-glass"
    category = "Statistika"
    can_create = False
    can_edit = False
    column_list = [SearchLog.id, SearchLog.query, SearchLog.demand_key, SearchLog.results_count, SearchLog.created_at]
    column_searchable_list = [SearchLog.query, SearchLog.demand_key]
    column_sortable_list = [SearchLog.id, SearchLog.results_count, SearchLog.created_at]
    column_default_sort = ("id", True)
    column_labels = {
        SearchLog.query: "Soʻrov",
        SearchLog.demand_key: "Talab",
        SearchLog.results_count: "Natijalar",
        SearchLog.created_at: "Vaqt",
    }


class QrRedemptionAdmin(Base, model=QrRedemption):
    name = "Chegirma (QR)"
    name_plural = "Tasdiqlangan chegirmalar (QR)"
    icon = "fa-solid fa-qrcode"
    category = "Statistika"
    can_create = False
    can_edit = False
    column_list = [
        QrRedemption.id,
        QrRedemption.venue_id,
        QrRedemption.user_id,
        QrRedemption.scanned_by,
        QrRedemption.created_at,
    ]
    column_sortable_list = [QrRedemption.id, QrRedemption.created_at, QrRedemption.venue_id]
    column_default_sort = ("id", True)
    column_labels = {
        QrRedemption.venue_id: "Maskan",
        QrRedemption.user_id: "Talaba (user id)",
        QrRedemption.scanned_by: "Skanerlagan (user id)",
        QrRedemption.token_hash: "Token xeshi",
        QrRedemption.created_at: "Vaqt",
    }


# =========================================================================== KPI page


class KpiView(BaseView):
    name = "KPI"
    icon = "fa-solid fa-gauge"
    category = "Statistika"

    @expose("/kpi", methods=["GET"], identity="kpi")
    async def kpi(self, request: Request) -> Response:
        from app.kpi import LABELS, SNAPSHOT_LABELS, compute_kpi

        async with SessionLocal() as db:
            data = await compute_kpi(db)
        rows = [(LABELS[k][0], data["last_7_days"][k], data["all_time"][k]) for k in LABELS]
        snapshot = [(SNAPSHOT_LABELS[k][0], data["snapshot"][k]) for k in SNAPSHOT_LABELS]
        context = {"rows": rows, "snapshot": snapshot, "generated_at": data["generated_at"][:16].replace("T", " "),
                   "stale_days": get_settings().price_stale_days}
        return await self.templates.TemplateResponse(request, "yonimda_kpi.html", context)


# =========================================================================== upload page


def _save_jpeg(data: bytes, dest: Path) -> None:
    with Image.open(io.BytesIO(data)) as src:
        im = ImageOps.exif_transpose(src)
        if im.mode in ("RGBA", "LA") or (im.mode == "P" and "transparency" in im.info):
            rgba = im.convert("RGBA")
            bg = Image.new("RGB", rgba.size, (255, 255, 255))
            bg.paste(rgba, mask=rgba.split()[-1])
            im = bg
        elif im.mode != "RGB":
            im = im.convert("RGB")
        im.thumbnail((MAX_IMAGE_SIDE, MAX_IMAGE_SIDE), Image.Resampling.LANCZOS)
        dest.parent.mkdir(parents=True, exist_ok=True)
        tmp = dest.with_suffix(".tmp")
        im.save(tmp, "JPEG", quality=85, optimize=True, progressive=True)
        tmp.replace(dest)


async def store_image(upload: UploadFile, subdir: str) -> str:
    """Validate + re-encode an uploaded image. Returns the path relative to media_dir."""
    data = await upload.read(MAX_UPLOAD_BYTES + 1)
    if not data:
        raise ValueError("Fayl boʻsh")
    if len(data) > MAX_UPLOAD_BYTES:
        raise ValueError("Fayl juda katta (15 MB dan oshmasin)")
    rel = f"{subdir}/{uuid.uuid4().hex}.jpg"
    dest = Path(get_settings().media_dir) / rel
    try:
        await asyncio.to_thread(_save_jpeg, data, dest)
    except (OSError, Image.DecompressionBombError, ValueError) as e:
        raise ValueError(f"{upload.filename}: rasm emas yoki buzilgan") from e
    return rel


def _int(value: Any) -> int | None:
    try:
        return int(str(value))
    except (TypeError, ValueError):
        return None


class UploadView(BaseView):
    name = "Rasm yuklash"
    icon = "fa-solid fa-upload"
    category = "Katalog"

    @expose("/upload", methods=["GET", "POST"], identity="upload")
    async def upload(self, request: Request) -> Response:
        messages: list[str] = []
        errors: list[str] = []
        uploaded: list[str] = []
        params = request.query_params
        selected = {
            "venue": _int(params.get("venue_id")),
            "show": _int(params.get("show_id")),
            "item": _int(params.get("item_id")),
        }

        if request.method == "POST":
            form = await request.form(max_files=30, max_fields=50)
            target = form.get("target")
            files = [f for f in form.getlist("files") if isinstance(f, UploadFile) and f.filename]
            if not files:
                errors.append("Fayl tanlanmagan")
            async with SessionLocal() as db:
                if target == "venue" and files:
                    venue_id = _int(form.get("venue_id"))
                    selected["venue"] = venue_id
                    venue = await db.get(Venue, venue_id) if venue_id else None
                    if venue is None:
                        errors.append("Maskan topilmadi")
                    else:
                        sort = (
                            await db.execute(
                                select(func.coalesce(func.max(VenuePhoto.sort), -1)).where(VenuePhoto.venue_id == venue.id)
                            )
                        ).scalar_one()
                        for f in files:
                            try:
                                rel = await store_image(f, f"venues/{venue.id}")
                            except ValueError as e:
                                errors.append(str(e))
                                continue
                            sort += 1
                            db.add(VenuePhoto(venue_id=venue.id, url=rel, sort=sort))
                            uploaded.append(rel)
                        await db.commit()
                        if uploaded:
                            messages.append(f"{venue}: {len(uploaded)} ta rasm qoʻshildi")
                elif target == "show" and files:
                    show_id = _int(form.get("show_id"))
                    selected["show"] = show_id
                    show = await db.get(Show, show_id) if show_id else None
                    if show is None:
                        errors.append("Film/spektakl topilmadi")
                    else:
                        try:
                            rel = await store_image(files[0], f"shows/{show.id}")
                        except ValueError as e:
                            errors.append(str(e))
                        else:
                            old = show.poster_url
                            show.poster_url = rel
                            await db.commit()
                            _delete_media_file(old)
                            uploaded.append(rel)
                            messages.append(f"{show}: afisha yangilandi")
                elif target == "item" and files:
                    item_id = _int(form.get("item_id"))
                    selected["item"] = item_id
                    item = await db.get(MenuItem, item_id) if item_id else None
                    if item is None:
                        errors.append("Taom topilmadi")
                    else:
                        try:
                            rel = await store_image(files[0], f"menu/{item.id}")
                        except ValueError as e:
                            errors.append(str(e))
                        else:
                            old = item.photo_url
                            item.photo_url = rel
                            await db.commit()
                            _delete_media_file(old)
                            uploaded.append(rel)
                            messages.append(f"{item}: rasm yangilandi")
                elif files:
                    errors.append("Nomaʼlum tur")

        async with SessionLocal() as db:
            venues = (await db.execute(select(Venue).order_by(Venue.id))).scalars().all()
            shows = (await db.execute(select(Show).order_by(Show.id.desc()))).scalars().all()
            items = (
                await db.execute(
                    select(MenuItem)
                    .options(selectinload(MenuItem.section).selectinload(MenuSection.venue))
                    .order_by(MenuItem.section_id, MenuItem.sort, MenuItem.id)
                )
            ).scalars().all()
            photos = []
            if selected["venue"]:
                photos = (
                    await db.execute(
                        select(VenuePhoto)
                        .where(VenuePhoto.venue_id == selected["venue"], VenuePhoto.review_id.is_(None))
                        .order_by(VenuePhoto.sort)
                    )
                ).scalars().all()

        context = {
            "title": "Rasm yuklash",
            "subtitle": f"JPEG ga oʻtkaziladi, eng katta tomoni {MAX_IMAGE_SIDE} px",
            "venues": [(v.id, f"#{v.id} {v}") for v in venues],
            "shows": [(s.id, f"#{s.id} {s}") for s in shows],
            "items": [(i.id, f"{i.section.venue} · {i}  ({i.price} soʻm)") for i in items],
            "selected": selected,
            "messages": messages,
            "errors": errors,
            "uploaded": [media(u) for u in uploaded],
            "photos": [(p.id, media(p.url)) for p in photos],
        }
        status = 400 if errors and not uploaded else 200
        return await self.templates.TemplateResponse(request, "yonimda_upload.html", context, status_code=status)


class StudentCardView(BaseView):
    """Private student card photo, admin only. Hidden from the menu."""

    name = "Talaba guvohnomasi"

    def is_visible(self, request: Request) -> bool:
        return False

    @expose("/student-card/{user_id:int}", identity="student_card")
    async def card(self, request: Request) -> Response:
        user_id = request.path_params["user_id"]
        async with SessionLocal() as db:
            profile = await db.get(StudentProfile, user_id)
        if profile is None or not profile.card_photo_url:
            raise HTTPException(404)
        root = private_dir().resolve()
        path = (root / profile.card_photo_url.lstrip("/")).resolve()
        if not path.is_relative_to(root) or not path.is_file():
            raise HTTPException(404)
        return FileResponse(path, headers={"Cache-Control": "private, no-store"})


# =========================================================================== auth


_failures: dict[str, deque] = defaultdict(deque)
_FAIL_WINDOW = 15 * 60
_FAIL_LIMIT = 10
_WEAK_PASSWORDS = {"", "change-me", "admin", "password"}


def _session_token() -> str:
    s = get_settings()
    msg = f"{s.admin_username}\x00{s.admin_password}".encode()
    return hmac.new(s.session_secret.encode(), msg, hashlib.sha256).hexdigest()


class AdminAuth(AuthenticationBackend):
    def __init__(self, secret_key: str) -> None:
        super().__init__(secret_key)
        s = get_settings()
        # Own cookie name so it does not clash with other apps on the same domain.
        self.middlewares = [
            Middleware(
                SessionMiddleware,
                secret_key=secret_key,
                session_cookie="yonimda_admin",
                max_age=12 * 3600,
                same_site="lax",
                https_only=s.public_base_url.startswith("https://"),
            )
        ]

    async def login(self, request: Request) -> bool:
        s = get_settings()
        ip = request.client.host if request.client else "?"
        now = _time.monotonic()
        fails = _failures[ip]
        while fails and now - fails[0] > _FAIL_WINDOW:
            fails.popleft()
        if len(fails) >= _FAIL_LIMIT:
            log.warning("admin login throttled for %s", ip)
            return False
        # Weak passwords are allowed only outside production (owner's choice for the test phase).
        if not s.admin_password or (s.admin_password in _WEAK_PASSWORDS and s.env == "prod"):
            log.error("ADMIN_PASSWORD is not set to a strong value; admin login disabled")
            return False
        form = await request.form()
        username = str(form.get("username", ""))
        password = str(form.get("password", ""))
        ok_user = hmac.compare_digest(username.encode(), s.admin_username.encode())
        ok_pass = hmac.compare_digest(password.encode(), s.admin_password.encode())
        if not (ok_user and ok_pass):
            fails.append(now)
            return False
        fails.clear()
        request.session.clear()
        request.session["admin"] = _session_token()
        return True

    async def logout(self, request: Request) -> bool:
        request.session.clear()
        return True

    async def authenticate(self, request: Request) -> bool:
        token = request.session.get("admin")
        return bool(token) and hmac.compare_digest(str(token), _session_token())


# =========================================================================== setup

VIEWS: list[type] = [
    CityAdmin,
    CategoryAdmin,
    VenueAdmin,
    VenuePhotoAdmin,
    UploadView,
    MenuSectionAdmin,
    MenuItemAdmin,
    ShowAdmin,
    SessionAdmin,
    CourseSectionAdmin,
    CourseAdmin,
    UserAdmin,
    StudentProfileAdmin,
    ReviewAdmin,
    FavoriteAdmin,
    OtpCodeAdmin,
    BusinessRequestAdmin,
    EnrollmentAdmin,
    FeedbackAdmin,
    VenueEventAdmin,
    SearchLogAdmin,
    QrRedemptionAdmin,
    KpiView,
    StudentCardView,
]


def setup_admin(app) -> Admin:
    s = get_settings()
    admin = Admin(
        app,
        engine=engine,
        title="Yonimda admin",
        base_url="/admin",
        templates_dir=str(TEMPLATES_DIR),
        authentication_backend=AdminAuth(secret_key=s.session_secret),
    )
    for view in VIEWS:
        admin.add_view(view)
    return admin


__all__ = ["setup_admin", "parse_i18n", "parse_hours", "format_i18n", "format_hours", "store_image", "private_dir"]
