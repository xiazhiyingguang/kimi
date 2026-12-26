from __future__ import annotations

import json
import secrets
from fastapi import APIRouter, Depends, HTTPException, Query, status
from sqlalchemy import desc, select
from sqlalchemy.orm import Session

from app.core.database import get_db
from app.core.security import get_current_user
from app.core.ws_manager import room_manager
from app.models.entities import (
    Trip,
    TripEvent,
    TripMember,
    TripVersionSnapshot,
    User,
    new_id,
)
from app.schemas.dto import (
    BatchReorderRequest,
    JoinTripRequest,
    RouteCalcRequest,
    SnapshotCreateRequest,
    TripCreateRequest,
    TripEventCreateRequest,
    TripEventUpdateRequest,
    TripUpdateRequest,
    UpdateMemberRoleRequest,
)
from app.services.route_service import compute_or_get_route

router = APIRouter(prefix="/api/v1/trips", tags=["行程管理、节点排期、版本快照与算路缓存"])


def _gen_code() -> str:
    alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    return "".join(secrets.choice(alphabet) for _ in range(6))


def require_trip_member(db: Session, trip_id: str, user_id: str, require_edit: bool = False) -> tuple[Trip, TripMember]:
    trip = db.get(Trip, trip_id)
    if not trip or trip.is_deleted:
        raise HTTPException(status_code=404, detail="行程不存在或已移入回收站")
    member = db.execute(
        select(TripMember).where(TripMember.trip_id == trip_id, TripMember.user_id == user_id)
    ).scalar_one_or_none()
    if not member:
        if not require_edit and trip.visibility == "PUBLIC":
            return trip, TripMember(trip_id=trip_id, user_id=user_id, role="VIEWER")
        raise HTTPException(status_code=403, detail="你不是该行程房成员，请先通过邀请口令加入")
    if require_edit and member.role not in ("OWNER", "EDITOR"):
        raise HTTPException(status_code=403, detail="当前为只读权限，无法编辑行程")
    return trip, member


def serialize_event(ev: TripEvent) -> dict:
    return {
        "id": ev.id,
        "trip_id": ev.trip_id,
        "day_index": ev.day_index,
        "order_index": ev.order_index,
        "event_type": ev.event_type,
        "poi_id": ev.poi_id,
        "title": ev.title,
        "address": ev.address,
        "lat": ev.lat,
        "lng": ev.lng,
        "start_time": ev.start_time,
        "duration_min": ev.duration_min,
        "note": ev.note,
        "cost_estimate": ev.cost_estimate,
        "cover_url": ev.cover_url,
        "created_by": ev.created_by,
    }


def serialize_trip(db: Session, trip: Trip) -> dict:
    m_rows = db.execute(
        select(TripMember, User)
        .join(User, User.id == TripMember.user_id)
        .where(TripMember.trip_id == trip.id)
    ).all()
    online_ids = {m["user_id"] for m in room_manager.list_online(trip.id)}
    members = [
        {
            "user_id": u.id,
            "nickname": u.nickname,
            "avatar_emoji": u.avatar_emoji,
            "role": m.role,
            "is_online": u.id in online_ids,
        }
        for m, u in m_rows
    ]
    return {
        "id": trip.id,
        "owner_id": trip.owner_id,
        "title": trip.title,
        "city_name": trip.city_name,
        "cover_url": trip.cover_url,
        "cover_emoji": trip.cover_emoji,
        "center_lat": trip.center_lat,
        "center_lng": trip.center_lng,
        "start_date": trip.start_date,
        "days_count": trip.days_count,
        "style_tags": json.loads(trip.style_tags_json or "[]"),
        "highlight_note": trip.highlight_note,
        "visibility": trip.visibility,
        "invite_code": trip.invite_code,
        "forked_from_trip_id": trip.forked_from_trip_id,
        "forked_from_author": trip.forked_from_author,
        "like_count": trip.like_count,
        "bookmark_count": trip.bookmark_count,
        "fork_count": trip.fork_count,
        "version": trip.version,
        "is_deleted": trip.is_deleted,
        "members": members,
    }


@router.get("", summary="获取我参与的所有行程列表（支持查看回收站）")
def list_my_trips(
    include_deleted: bool = Query(default=False),
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    trip_ids = db.execute(select(TripMember.trip_id).where(TripMember.user_id == user.id)).scalars().all()
    if not trip_ids:
        return {"items": []}
    stmt = select(Trip).where(Trip.id.in_(trip_ids))
    if not include_deleted:
        stmt = stmt.where(Trip.is_deleted.is_(False))
    trips = db.execute(stmt.order_by(desc(Trip.updated_at))).scalars().all()
    return {"items": [serialize_trip(db, t) for t in trips]}


@router.post("", status_code=status.HTTP_201_CREATED, summary="创建新的多人协同行程房")
def create_trip(body: TripCreateRequest, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    trip = Trip(
        id=new_id("trp"),
        owner_id=user.id,
        title=body.title,
        city_name=body.city_name,
        cover_url=body.cover_url,
        cover_emoji=body.cover_emoji,
        center_lat=body.center_lat,
        center_lng=body.center_lng,
        start_date=body.start_date,
        days_count=body.days_count,
        style_tags_json=json.dumps(body.style_tags, ensure_ascii=False),
        highlight_note=body.highlight_note,
        visibility=body.visibility,
        invite_code=_gen_code(),
    )
    db.add(trip)
    db.flush()
    db.add(TripMember(trip_id=trip.id, user_id=user.id, role="OWNER"))
    db.commit()
    db.refresh(trip)
    return serialize_trip(db, trip)


@router.post("/join", summary="通过 6 位邀请口令加入多人协同行程房")
async def join_trip(body: JoinTripRequest, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    code = body.invite_code.strip().upper()
    trip = db.execute(select(Trip).where(Trip.invite_code == code, Trip.is_deleted.is_(False))).scalar_one_or_none()
    if not trip:
        raise HTTPException(status_code=404, detail="邀请口令无效或行程已删除")
    existing = db.execute(
        select(TripMember).where(TripMember.trip_id == trip.id, TripMember.user_id == user.id)
    ).scalar_one_or_none()
    if not existing:
        db.add(TripMember(trip_id=trip.id, user_id=user.id, role="EDITOR"))
        db.commit()
        await room_manager.broadcast(
            trip.id,
            {"type": "MEMBER_JOINED", "trip_id": trip.id, "user_id": user.id, "nickname": user.nickname},
        )
    return serialize_trip(db, trip)


@router.get("/{trip_id}", summary="获取行程完整详情（含成员列表与按天分组的所有事件节点）")
def get_trip_detail(trip_id: str, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    trip, my_member = require_trip_member(db, trip_id, user.id, require_edit=False)
    events = (
        db.execute(select(TripEvent).where(TripEvent.trip_id == trip.id).order_by(TripEvent.day_index, TripEvent.order_index))
        .scalars()
        .all()
    )
    data = serialize_trip(db, trip)
    data["my_role"] = my_member.role
    data["events"] = [serialize_event(e) for e in events]
    return data


@router.patch("/{trip_id}", summary="修改行程基础信息/公开状态（支持乐观锁版本号校验）")
async def update_trip(
    trip_id: str,
    body: TripUpdateRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    trip, _ = require_trip_member(db, trip_id, user.id, require_edit=True)
    if body.expected_version is not None and body.expected_version != trip.version:
        raise HTTPException(status_code=409, detail=f"行程已被其他队友修改（当前版本 v{trip.version}），请刷新后重试")

    if body.title is not None:
        trip.title = body.title
    if body.city_name is not None:
        trip.city_name = body.city_name
    if body.cover_url is not None:
        trip.cover_url = body.cover_url
    if body.cover_emoji is not None:
        trip.cover_emoji = body.cover_emoji
    if body.start_date is not None:
        trip.start_date = body.start_date
    if body.days_count is not None:
        trip.days_count = body.days_count
    if body.style_tags is not None:
        trip.style_tags_json = json.dumps(body.style_tags, ensure_ascii=False)
    if body.highlight_note is not None:
        trip.highlight_note = body.highlight_note
    if body.visibility is not None:
        trip.visibility = body.visibility
    trip.version += 1
    db.commit()
    db.refresh(trip)
    await room_manager.broadcast(trip.id, {"type": "TRIP_UPDATED", "trip_id": trip.id, "version": trip.version})
    return serialize_trip(db, trip)


@router.delete("/{trip_id}", summary="软删除行程移入回收站（仅房主可操作）")
def soft_delete_trip(trip_id: str, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    trip, member = require_trip_member(db, trip_id, user.id, require_edit=True)
    if member.role != "OWNER":
        raise HTTPException(status_code=403, detail="仅房主可将行程移入回收站")
    trip.is_deleted = True
    db.commit()
    return {"deleted": True, "trip_id": trip.id}


@router.post("/{trip_id}/restore", summary="从回收站恢复行程")
def restore_trip(trip_id: str, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    trip = db.get(Trip, trip_id)
    if not trip or trip.owner_id != user.id:
        raise HTTPException(status_code=404, detail="未找到可恢复的行程")
    trip.is_deleted = False
    db.commit()
    return {"restored": True, "trip_id": trip.id}


@router.patch("/{trip_id}/members/{target_user_id}", summary="房主修改队友协同权限（OWNER / EDITOR / VIEWER）")
def update_member_role(
    trip_id: str,
    target_user_id: str,
    body: UpdateMemberRoleRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    _, my_member = require_trip_member(db, trip_id, user.id, require_edit=True)
    if my_member.role != "OWNER":
        raise HTTPException(status_code=403, detail="仅房主可调整成员权限")
    target = db.execute(
        select(TripMember).where(TripMember.trip_id == trip_id, TripMember.user_id == target_user_id)
    ).scalar_one_or_none()
    if not target:
        raise HTTPException(status_code=404, detail="成员不存在")
    target.role = body.role
    db.commit()
    return {"trip_id": trip_id, "user_id": target_user_id, "role": target.role}


# ---------- Events ----------
@router.post("/{trip_id}/events", status_code=status.HTTP_201_CREATED, summary="向指定天数添加行程节点（支持 15 类事件）")
async def create_event(
    trip_id: str,
    body: TripEventCreateRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    trip, _ = require_trip_member(db, trip_id, user.id, require_edit=True)
    day_events = db.execute(
        select(TripEvent).where(TripEvent.trip_id == trip_id, TripEvent.day_index == body.day_index)
    ).scalars().all()
    order_idx = body.order_index if body.order_index is not None else len(day_events)
    ev = TripEvent(
        id=new_id("evt"),
        trip_id=trip_id,
        day_index=body.day_index,
        order_index=order_idx,
        event_type=body.event_type,
        poi_id=body.poi_id or new_id("poi"),
        title=body.title,
        address=body.address,
        lat=body.lat,
        lng=body.lng,
        start_time=body.start_time,
        duration_min=body.duration_min,
        note=body.note,
        cost_estimate=body.cost_estimate,
        cover_url=body.cover_url,
        created_by=user.id,
    )
    db.add(ev)
    trip.version += 1
    db.commit()
    db.refresh(ev)
    payload = serialize_event(ev)
    await room_manager.broadcast(trip_id, {"type": "EVENT_CREATED", "trip_id": trip_id, "event": payload, "version": trip.version})
    return payload


@router.patch("/{trip_id}/events/{event_id}", summary="更新单个行程节点")
async def update_event(
    trip_id: str,
    event_id: str,
    body: TripEventUpdateRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    trip, _ = require_trip_member(db, trip_id, user.id, require_edit=True)
    ev = db.get(TripEvent, event_id)
    if not ev or ev.trip_id != trip_id:
        raise HTTPException(status_code=404, detail="行程节点不存在")
    for field in ("day_index", "order_index", "event_type", "title", "address", "lat", "lng", "start_time", "duration_min", "note", "cost_estimate"):
        val = getattr(body, field)
        if val is not None:
            setattr(ev, field, val)
    trip.version += 1
    db.commit()
    db.refresh(ev)
    payload = serialize_event(ev)
    await room_manager.broadcast(trip_id, {"type": "EVENT_UPDATED", "trip_id": trip_id, "event": payload, "version": trip.version})
    return payload


@router.delete("/{trip_id}/events/{event_id}", summary="删除行程节点")
async def delete_event(
    trip_id: str,
    event_id: str,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    trip, _ = require_trip_member(db, trip_id, user.id, require_edit=True)
    ev = db.get(TripEvent, event_id)
    if not ev or ev.trip_id != trip_id:
        raise HTTPException(status_code=404, detail="行程节点不存在")
    db.delete(ev)
    trip.version += 1
    db.commit()
    await room_manager.broadcast(trip_id, {"type": "EVENT_DELETED", "trip_id": trip_id, "event_id": event_id, "version": trip.version})
    return {"deleted": True, "event_id": event_id}


@router.put("/{trip_id}/events/reorder", summary="批量拖拽重排节点（支持同天调序与跨天移动）")
async def batch_reorder_events(
    trip_id: str,
    body: BatchReorderRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    trip, _ = require_trip_member(db, trip_id, user.id, require_edit=True)
    updated = 0
    for item in body.items:
        ev = db.get(TripEvent, item.event_id)
        if ev and ev.trip_id == trip_id:
            ev.day_index = item.day_index
            ev.order_index = item.order_index
            updated += 1
    trip.version += 1
    db.commit()
    await room_manager.broadcast(trip_id, {"type": "EVENTS_REORDERED", "trip_id": trip_id, "version": trip.version})
    return {"updated_count": updated, "version": trip.version}


# ---------- Version Snapshots ----------
@router.post("/{trip_id}/snapshots", summary="保存行程历史版本快照")
def create_snapshot(
    trip_id: str,
    body: SnapshotCreateRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    trip, _ = require_trip_member(db, trip_id, user.id, require_edit=True)
    events = db.execute(select(TripEvent).where(TripEvent.trip_id == trip_id).order_by(TripEvent.day_index, TripEvent.order_index)).scalars().all()
    snap = TripVersionSnapshot(
        id=new_id("ver"),
        trip_id=trip_id,
        version_no=trip.version,
        operator_id=user.id,
        summary=body.summary,
        snapshot_json=json.dumps([serialize_event(e) for e in events], ensure_ascii=False),
    )
    db.add(snap)
    db.commit()
    return {"snapshot_id": snap.id, "version_no": snap.version_no, "summary": snap.summary, "event_count": len(events)}


@router.get("/{trip_id}/snapshots", summary="查看行程历史版本列表")
def list_snapshots(trip_id: str, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    require_trip_member(db, trip_id, user.id, require_edit=False)
    snaps = (
        db.execute(select(TripVersionSnapshot).where(TripVersionSnapshot.trip_id == trip_id).order_by(desc(TripVersionSnapshot.created_at)))
        .scalars()
        .all()
    )
    return {
        "items": [
            {
                "id": s.id,
                "version_no": s.version_no,
                "summary": s.summary,
                "operator_id": s.operator_id,
                "created_at": s.created_at.isoformat(),
            }
            for s in snaps
        ]
    }


@router.post("/{trip_id}/snapshots/{snapshot_id}/rollback", summary="回滚行程到指定历史快照")
async def rollback_snapshot(
    trip_id: str,
    snapshot_id: str,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    trip, _ = require_trip_member(db, trip_id, user.id, require_edit=True)
    snap = db.get(TripVersionSnapshot, snapshot_id)
    if not snap or snap.trip_id != trip_id:
        raise HTTPException(status_code=404, detail="快照不存在")

    old_events = db.execute(select(TripEvent).where(TripEvent.trip_id == trip_id)).scalars().all()
    for e in old_events:
        db.delete(e)
    db.flush()

    restored_list = json.loads(snap.snapshot_json or "[]")
    for raw in restored_list:
        db.add(
            TripEvent(
                id=new_id("evt"),
                trip_id=trip_id,
                day_index=raw["day_index"],
                order_index=raw["order_index"],
                event_type=raw["event_type"],
                poi_id=raw.get("poi_id", ""),
                title=raw["title"],
                address=raw.get("address", ""),
                lat=raw.get("lat", 0.0),
                lng=raw.get("lng", 0.0),
                start_time=raw.get("start_time", "10:00"),
                duration_min=raw.get("duration_min", 90),
                note=raw.get("note", ""),
                cost_estimate=raw.get("cost_estimate", 0.0),
                cover_url=raw.get("cover_url", ""),
                created_by=user.id,
            )
        )
    trip.version += 1
    db.commit()
    await room_manager.broadcast(trip_id, {"type": "TRIP_ROLLED_BACK", "trip_id": trip_id, "version": trip.version})
    return {"rolled_back_to": snap.id, "restored_events": len(restored_list), "version": trip.version}


# ---------- Route Calculation + Cache ----------
@router.post("/routes/calculate", summary="计算两地路径距离与耗时（优先命中 route_cache 7天缓存，支持高德 API）")
async def calculate_route(body: RouteCalcRequest, db: Session = Depends(get_db)):
    return await compute_or_get_route(
        db=db,
        origin_poi_id=body.origin_poi_id,
        origin_lat=body.origin_lat,
        origin_lng=body.origin_lng,
        dest_poi_id=body.dest_poi_id,
        dest_lat=body.dest_lat,
        dest_lng=body.dest_lng,
        travel_type=body.travel_type,
    )
