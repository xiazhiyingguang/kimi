from __future__ import annotations

import json
import secrets
from typing import Optional

from fastapi import APIRouter, Depends, HTTPException, Query
from sqlalchemy import desc, select
from sqlalchemy.orm import Session

from app.core.database import get_db
from app.core.security import get_current_user, get_optional_user
from app.models.entities import (
    ChecklistItem,
    Trip,
    TripBookmark,
    TripEvent,
    TripLike,
    TripMember,
    User,
    new_id,
)

router = APIRouter(prefix="/api/v1/plaza", tags=["地图社交广场与一键抄作业 Fork"])


def _gen_invite_code() -> str:
    alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    return "".join(secrets.choice(alphabet) for _ in range(6))


@router.get("/map", summary="地图社交广场查询（支持地图视野 BBox 空间筛选、风格标签、城市关键词、排序）")
def list_plaza_map_trips(
    min_lat: Optional[float] = Query(default=None),
    max_lat: Optional[float] = Query(default=None),
    min_lng: Optional[float] = Query(default=None),
    max_lng: Optional[float] = Query(default=None),
    tag: Optional[str] = Query(default=None),
    q: Optional[str] = Query(default=None),
    sort: str = Query(default="hot", pattern="^(hot|latest|most_forked)$"),
    limit: int = Query(default=30, ge=1, le=100),
    offset: int = Query(default=0, ge=0),
    user: Optional[User] = Depends(get_optional_user),
    db: Session = Depends(get_db),
):
    stmt = select(Trip).where(Trip.visibility == "PUBLIC", Trip.is_deleted.is_(False))
    if min_lat is not None and max_lat is not None:
        stmt = stmt.where(Trip.center_lat >= min_lat, Trip.center_lat <= max_lat)
    if min_lng is not None and max_lng is not None:
        stmt = stmt.where(Trip.center_lng >= min_lng, Trip.center_lng <= max_lng)
    if q:
        like_q = f"%{q.strip()}%"
        stmt = stmt.where((Trip.title.ilike(like_q)) | (Trip.city_name.ilike(like_q)) | (Trip.highlight_note.ilike(like_q)))

    if sort == "latest":
        stmt = stmt.order_by(desc(Trip.created_at))
    elif sort == "most_forked":
        stmt = stmt.order_by(desc(Trip.fork_count), desc(Trip.like_count))
    else:
        stmt = stmt.order_by(desc(Trip.like_count), desc(Trip.fork_count))

    trips = db.execute(stmt.offset(offset).limit(limit)).scalars().all()
    if tag and tag != "全部":
        trips = [t for t in trips if tag in json.loads(t.style_tags_json or "[]")]

    owner_ids = {t.owner_id for t in trips}
    owners = {u.id: u for u in db.execute(select(User).where(User.id.in_(owner_ids))).scalars().all()} if owner_ids else {}

    trip_ids = [t.id for t in trips]
    liked_set: set[str] = set()
    bookmarked_set: set[str] = set()
    if user and trip_ids:
        liked_set = set(
            db.execute(select(TripLike.trip_id).where(TripLike.user_id == user.id, TripLike.trip_id.in_(trip_ids))).scalars().all()
        )
        bookmarked_set = set(
            db.execute(
                select(TripBookmark.trip_id).where(TripBookmark.user_id == user.id, TripBookmark.trip_id.in_(trip_ids))
            ).scalars().all()
        )

    events_by_trip: dict[str, list[dict]] = {}
    if trip_ids:
        evs = (
            db.execute(select(TripEvent).where(TripEvent.trip_id.in_(trip_ids)).order_by(TripEvent.day_index, TripEvent.order_index))
            .scalars()
            .all()
        )
        for ev in evs:
            lst = events_by_trip.setdefault(ev.trip_id, [])
            if len(lst) < 5:
                lst.append(
                    {
                        "day_index": ev.day_index,
                        "title": ev.title,
                        "event_type": ev.event_type,
                        "lat": ev.lat,
                        "lng": ev.lng,
                        "start_time": ev.start_time,
                    }
                )

    members_by_trip: dict[str, list[str]] = {}
    if trip_ids:
        m_rows = db.execute(
            select(TripMember.trip_id, User.avatar_emoji)
            .join(User, User.id == TripMember.user_id)
            .where(TripMember.trip_id.in_(trip_ids))
        ).all()
        for tid, emo in m_rows:
            members_by_trip.setdefault(tid, []).append(emo)

    items = []
    for t in trips:
        owner = owners.get(t.owner_id)
        items.append(
            {
                "id": t.id,
                "title": t.title,
                "city_name": t.city_name,
                "cover_url": t.cover_url,
                "cover_emoji": t.cover_emoji,
                "center_lat": t.center_lat,
                "center_lng": t.center_lng,
                "days_count": t.days_count,
                "style_tags": json.loads(t.style_tags_json or "[]"),
                "highlight_note": t.highlight_note,
                "author": {
                    "id": owner.id if owner else t.owner_id,
                    "nickname": owner.nickname if owner else "匿名旅行者",
                    "avatar_emoji": owner.avatar_emoji if owner else "🐻",
                },
                "teammate_emojis": members_by_trip.get(t.id, []),
                "like_count": t.like_count,
                "bookmark_count": t.bookmark_count,
                "fork_count": t.fork_count,
                "is_liked": t.id in liked_set,
                "is_bookmarked": t.id in bookmarked_set,
                "preview_stops": events_by_trip.get(t.id, []),
            }
        )
    return {"total": len(items), "items": items}


@router.post("/trips/{trip_id}/like", summary="点赞 / 取消点赞广场行程")
def toggle_like(trip_id: str, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    trip = db.get(Trip, trip_id)
    if not trip or trip.is_deleted:
        raise HTTPException(status_code=404, detail="行程不存在")
    existing = db.execute(
        select(TripLike).where(TripLike.trip_id == trip_id, TripLike.user_id == user.id)
    ).scalar_one_or_none()
    if existing:
        db.delete(existing)
        trip.like_count = max(0, trip.like_count - 1)
        db.commit()
        return {"liked": False, "like_count": trip.like_count}
    db.add(TripLike(trip_id=trip_id, user_id=user.id))
    trip.like_count += 1
    db.commit()
    return {"liked": True, "like_count": trip.like_count}


@router.post("/trips/{trip_id}/bookmark", summary="收藏 / 取消收藏广场行程")
def toggle_bookmark(trip_id: str, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    trip = db.get(Trip, trip_id)
    if not trip or trip.is_deleted:
        raise HTTPException(status_code=404, detail="行程不存在")
    existing = db.execute(
        select(TripBookmark).where(TripBookmark.trip_id == trip_id, TripBookmark.user_id == user.id)
    ).scalar_one_or_none()
    if existing:
        db.delete(existing)
        trip.bookmark_count = max(0, trip.bookmark_count - 1)
        db.commit()
        return {"bookmarked": False, "bookmark_count": trip.bookmark_count}
    db.add(TripBookmark(trip_id=trip_id, user_id=user.id))
    trip.bookmark_count += 1
    db.commit()
    return {"bookmarked": True, "bookmark_count": trip.bookmark_count}


@router.post("/trips/{trip_id}/fork", summary="一键抄作业（深拷贝公开行程、所有日程节点与清单为自己的新协同行程房）")
def fork_trip(trip_id: str, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    src = db.get(Trip, trip_id)
    if not src or src.is_deleted or src.visibility != "PUBLIC":
        raise HTTPException(status_code=404, detail="未找到可抄作业的公开行程")
    owner = db.get(User, src.owner_id)
    author_name = owner.nickname if owner else "原旅行家"

    new_trip = Trip(
        id=new_id("trp"),
        owner_id=user.id,
        title=f"{src.title} (抄作业版)",
        city_name=src.city_name,
        cover_url=src.cover_url,
        cover_emoji=src.cover_emoji,
        center_lat=src.center_lat,
        center_lng=src.center_lng,
        start_date=src.start_date,
        days_count=src.days_count,
        style_tags_json=src.style_tags_json,
        highlight_note=src.highlight_note,
        visibility="PRIVATE",
        invite_code=_gen_invite_code(),
        forked_from_trip_id=src.id,
        forked_from_author=author_name,
    )
    db.add(new_trip)
    db.flush()

    db.add(TripMember(trip_id=new_trip.id, user_id=user.id, role="OWNER"))

    src_events = db.execute(select(TripEvent).where(TripEvent.trip_id == src.id)).scalars().all()
    for ev in src_events:
        db.add(
            TripEvent(
                id=new_id("evt"),
                trip_id=new_trip.id,
                day_index=ev.day_index,
                order_index=ev.order_index,
                event_type=ev.event_type,
                poi_id=ev.poi_id,
                title=ev.title,
                address=ev.address,
                lat=ev.lat,
                lng=ev.lng,
                start_time=ev.start_time,
                duration_min=ev.duration_min,
                note=ev.note,
                cost_estimate=ev.cost_estimate,
                cover_url=ev.cover_url,
                created_by=user.id,
            )
        )

    src_checks = db.execute(select(ChecklistItem).where(ChecklistItem.trip_id == src.id)).scalars().all()
    for chk in src_checks:
        db.add(
            ChecklistItem(
                id=new_id("chk"),
                trip_id=new_trip.id,
                category=chk.category,
                title=chk.title,
                assignee_user_id=user.id,
                is_checked=False,
            )
        )

    src.fork_count += 1
    db.commit()
    return {
        "new_trip_id": new_trip.id,
        "title": new_trip.title,
        "invite_code": new_trip.invite_code,
        "forked_from_trip_id": src.id,
        "forked_from_author": author_name,
        "copied_events_count": len(src_events),
        "copied_checklist_count": len(src_checks),
        "source_fork_count": src.fork_count,
    }
