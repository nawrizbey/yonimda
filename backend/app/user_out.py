"""``UserOut`` / ``StudentOut`` response models shared by auth, me and student routers."""

from __future__ import annotations

from pydantic import BaseModel
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession

from app.i18n import tr
from app.models import City, StudentProfile, User, Venue


class CityRef(BaseModel):
    slug: str
    name: str


class StudentOut(BaseModel):
    full_name: str
    university: str
    course_year: int | None
    status: str  # pending | verified | rejected
    reject_reason: str | None


class UserOut(BaseModel):
    id: int
    phone: str
    name: str | None
    lang: str
    city: CityRef | None
    role: str
    student: StudentOut | None
    owned_venue_ids: list[int]


def student_out(p: StudentProfile) -> StudentOut:
    return StudentOut(
        full_name=p.full_name,
        university=p.university,
        course_year=p.course_year,
        status=p.status.value if hasattr(p.status, "value") else str(p.status),
        reject_reason=p.reject_reason,
    )


async def build_user_out(db: AsyncSession, user: User, lang: str) -> UserOut:
    city = None
    if user.city_id is not None:
        c = await db.get(City, user.city_id)
        if c is not None:
            city = CityRef(slug=c.slug, name=tr(c.name, lang) or c.slug)
    profile = await db.get(StudentProfile, user.id)
    owned = (await db.scalars(select(Venue.id).where(Venue.owner_id == user.id).order_by(Venue.id))).all()
    return UserOut(
        id=user.id,
        phone=user.phone,
        name=user.name,
        lang=user.lang.value if hasattr(user.lang, "value") else str(user.lang),
        city=city,
        role=user.role.value if hasattr(user.role, "value") else str(user.role),
        student=student_out(profile) if profile else None,
        owned_venue_ids=list(owned),
    )
