"""Current user: profile, settings, saved venues, feedback."""

from __future__ import annotations

from typing import Literal

from fastapi import APIRouter, HTTPException, Query, Response, status
from pydantic import BaseModel, Field
from sqlalchemy import delete, select
from sqlalchemy.orm import selectinload

from app.cards import CategoryOut, VenueCard, category_out, venue_card
from app.deps import DB, CurrentUser, LangDep, OptionalUser, PointDep
from app.hours import local_now
from app.models import Category, City, Favorite, Feedback, Lang, Venue, VenueEvent, VenueEventType
from app.user_out import UserOut, build_user_out

router = APIRouter(tags=["me"])


class MePatch(BaseModel):
    name: str | None = Field(default=None, max_length=128)
    lang: Literal["uz", "ru", "en"] | None = None
    city: str | None = Field(default=None, max_length=64)  # city slug


class FavoriteCategoryOut(CategoryOut):
    count: int


class FavoritesOut(BaseModel):
    items: list[VenueCard]
    total: int
    categories: list[FavoriteCategoryOut]


class FeedbackIn(BaseModel):
    message: str = Field(min_length=1, max_length=4000)
    contact: str | None = Field(default=None, max_length=128)


class FeedbackOut(BaseModel):
    id: int
    status: str


@router.get("/me", response_model=UserOut)
async def get_me(user: CurrentUser, db: DB, lang: LangDep) -> UserOut:
    return await build_user_out(db, user, lang)


@router.patch("/me", response_model=UserOut)
async def patch_me(body: MePatch, user: CurrentUser, db: DB, lang: LangDep) -> UserOut:
    fields = body.model_fields_set
    if "name" in fields:
        name = (body.name or "").strip()
        user.name = name or None
    if "lang" in fields and body.lang is not None:
        user.lang = Lang(body.lang)
    if "city" in fields:
        if body.city:
            city_id = await db.scalar(select(City.id).where(City.slug == body.city, City.is_active.is_(True)))
            if city_id is None:
                raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "invalid_city")
            user.city_id = city_id
        else:
            user.city_id = None
    await db.commit()
    return await build_user_out(db, user, lang)


@router.get("/me/favorites", response_model=FavoritesOut)
async def list_favorites(
    user: CurrentUser,
    db: DB,
    lang: LangDep,
    point: PointDep,
    category: str | None = Query(default=None, max_length=64),
) -> FavoritesOut:
    rows = (
        await db.scalars(
            select(Venue)
            .join(Favorite, Favorite.venue_id == Venue.id)
            .where(Favorite.user_id == user.id, Venue.is_active.is_(True))
            .options(selectinload(Venue.category), selectinload(Venue.photos))
            .order_by(Favorite.created_at.desc(), Venue.id)
        )
    ).all()

    counts: dict[int, int] = {}
    cats: dict[int, Category] = {}
    for v in rows:
        counts[v.category_id] = counts.get(v.category_id, 0) + 1
        cats[v.category_id] = v.category
    categories = [
        FavoriteCategoryOut(**category_out(c, lang).model_dump(), count=counts[c.id])
        for c in sorted(cats.values(), key=lambda c: (c.sort, c.id))
    ]

    venues = [v for v in rows if category is None or v.category.slug == category]
    fav_ids = {v.id for v in rows}
    now = local_now()
    items = [venue_card(v, lang, lat=point.lat, lng=point.lng, now=now, favorite_ids=fav_ids) for v in venues]
    return FavoritesOut(items=items, total=len(items), categories=categories)


@router.put("/me/favorites/{venue_id}", status_code=status.HTTP_204_NO_CONTENT)
async def add_favorite(venue_id: int, user: CurrentUser, db: DB) -> Response:
    venue = await db.get(Venue, venue_id)
    if venue is None or not venue.is_active:
        raise HTTPException(status.HTTP_404_NOT_FOUND, "not_found")
    if await db.get(Favorite, (user.id, venue_id)) is None:
        db.add(Favorite(user_id=user.id, venue_id=venue_id))
        already_counted = await db.scalar(
            select(VenueEvent.id)
            .where(
                VenueEvent.venue_id == venue_id,
                VenueEvent.user_id == user.id,
                VenueEvent.type == VenueEventType.favorite,
            )
            .limit(1)
        )
        if already_counted is None:
            db.add(VenueEvent(venue_id=venue_id, user_id=user.id, type=VenueEventType.favorite))
        await db.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.delete("/me/favorites/{venue_id}", status_code=status.HTTP_204_NO_CONTENT)
async def remove_favorite(venue_id: int, user: CurrentUser, db: DB) -> Response:
    await db.execute(delete(Favorite).where(Favorite.user_id == user.id, Favorite.venue_id == venue_id))
    await db.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)


@router.post("/feedback", response_model=FeedbackOut, status_code=status.HTTP_201_CREATED)
async def send_feedback(body: FeedbackIn, user: OptionalUser, db: DB) -> FeedbackOut:
    message = body.message.strip()
    if not message:
        raise HTTPException(status.HTTP_422_UNPROCESSABLE_ENTITY, "empty_message")
    contact = (body.contact or "").strip() or None
    fb = Feedback(user_id=user.id if user else None, contact=contact, message=message)
    db.add(fb)
    await db.commit()
    await db.refresh(fb)
    return FeedbackOut(id=fb.id, status=fb.status.value)
