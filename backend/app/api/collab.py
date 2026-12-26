from __future__ import annotations

from fastapi import APIRouter, Depends, HTTPException, Query, WebSocket, WebSocketDisconnect, status
from sqlalchemy import desc, select
from sqlalchemy.orm import Session

from app.core.database import SessionLocal, get_db
from app.core.security import decode_access_token, get_current_user
from app.core.ws_manager import RoomConnection, room_manager
from app.api.trips import require_trip_member, serialize_event
from app.models.entities import (
    CandidatePoi,
    ChecklistItem,
    Comment,
    PoiVote,
    TripEvent,
    TripMember,
    User,
    new_id,
)
from app.schemas.dto import (
    CandidateCreateRequest,
    ChecklistCreateRequest,
    ChecklistImportTemplateRequest,
    ChecklistUpdateRequest,
    CommentCreateRequest,
    PromoteCandidateRequest,
    VoteRequest,
)

router = APIRouter(tags=["多人协同：投票池、留言、分工清单与 WebSocket 实时房间"])

CHECKLIST_TEMPLATES: dict[str, list[tuple[str, str]]] = {
    "general": [
        ("证件与交通", "身份证 / 学生证"),
        ("电子装备", "手机充电器 + 充电宝 + 排插"),
        ("洗护衣物", "换洗衣物 + 便携洗漱包"),
        ("药品应急", "肠胃药 + 晕车贴 + 创可贴"),
    ],
    "island": [
        ("海岛防晒", "SPF50+ 防水防晒霜 + 墨镜 + 防晒衣"),
        ("玩水装备", "泳衣 + 手机防水袋 + 洞洞鞋"),
        ("电子装备", "运动相机 / 拍立得"),
    ],
    "plateau": [
        ("高原保暖", "防风冲锋衣 + 抓绒内胆 + 暖宝宝"),
        ("高原防护", "保湿唇膏 + 墨镜 + 葡萄糖口服液"),
    ],
    "abroad": [
        ("出境证件", "护照 + 签证页打印件 + 驾照翻译件"),
        ("网络支付", "境外流量卡/漫游 + Visa/Mastercard + 少量现金"),
        ("电源装备", "多国万能转换插头"),
    ],
}


def _serialize_candidate(db: Session, c: CandidatePoi, current_user_id: str) -> dict:
    votes = db.execute(select(PoiVote).where(PoiVote.candidate_id == c.id)).scalars().all()
    proposer = db.get(User, c.proposed_by)
    up = sum(1 for v in votes if v.vote_type == "UP")
    maybe = sum(1 for v in votes if v.vote_type == "MAYBE")
    down = sum(1 for v in votes if v.vote_type == "DOWN")
    my_vote = next((v.vote_type for v in votes if v.user_id == current_user_id), None)
    return {
        "id": c.id,
        "trip_id": c.trip_id,
        "poi_id": c.poi_id,
        "name": c.name,
        "event_type": c.event_type,
        "address": c.address,
        "lat": c.lat,
        "lng": c.lng,
        "reason": c.reason,
        "status": c.status,
        "scheduled_day": c.scheduled_day,
        "proposed_by": {
            "user_id": c.proposed_by,
            "nickname": proposer.nickname if proposer else "队友",
            "avatar_emoji": proposer.avatar_emoji if proposer else "👤",
        },
        "votes": {"UP": up, "MAYBE": maybe, "DOWN": down, "my_vote": my_vote},
    }


# ---------- Candidate POI Voting Pool ----------
@router.get("/api/v1/trips/{trip_id}/candidates", summary="获取行程灵感投票池（按赞成票排序）")
def list_candidates(trip_id: str, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    require_trip_member(db, trip_id, user.id, require_edit=False)
    rows = db.execute(select(CandidatePoi).where(CandidatePoi.trip_id == trip_id)).scalars().all()
    items = [_serialize_candidate(db, r, user.id) for r in rows]
    items.sort(key=lambda x: (-x["votes"]["UP"], x["status"]))
    return {"items": items}


@router.post("/api/v1/trips/{trip_id}/candidates", status_code=status.HTTP_201_CREATED, summary="提议新地点进入灵感投票池")
async def propose_candidate(
    trip_id: str,
    body: CandidateCreateRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    require_trip_member(db, trip_id, user.id, require_edit=True)
    cand = CandidatePoi(
        id=new_id("cnd"),
        trip_id=trip_id,
        proposed_by=user.id,
        poi_id=body.poi_id or new_id("poi"),
        name=body.name,
        event_type=body.event_type,
        address=body.address,
        lat=body.lat,
        lng=body.lng,
        reason=body.reason,
    )
    db.add(cand)
    db.flush()
    db.add(PoiVote(candidate_id=cand.id, user_id=user.id, vote_type="UP"))
    db.commit()
    payload = _serialize_candidate(db, cand, user.id)
    await room_manager.broadcast(trip_id, {"type": "CANDIDATE_PROPOSED", "trip_id": trip_id, "candidate": payload})
    return payload


@router.post("/api/v1/trips/{trip_id}/candidates/{candidate_id}/vote", summary="给候选景点投票（UP / MAYBE / DOWN，实时广播房间）")
async def vote_candidate(
    trip_id: str,
    candidate_id: str,
    body: VoteRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    require_trip_member(db, trip_id, user.id, require_edit=False)
    cand = db.get(CandidatePoi, candidate_id)
    if not cand or cand.trip_id != trip_id:
        raise HTTPException(status_code=404, detail="候选景点不存在")
    existing = db.execute(
        select(PoiVote).where(PoiVote.candidate_id == candidate_id, PoiVote.user_id == user.id)
    ).scalar_one_or_none()
    if existing:
        existing.vote_type = body.vote_type
    else:
        db.add(PoiVote(candidate_id=candidate_id, user_id=user.id, vote_type=body.vote_type))
    db.commit()
    payload = _serialize_candidate(db, cand, user.id)
    await room_manager.broadcast(
        trip_id,
        {"type": "CANDIDATE_VOTED", "trip_id": trip_id, "candidate": payload, "voter_nickname": user.nickname},
    )
    return payload


@router.post("/api/v1/trips/{trip_id}/candidates/{candidate_id}/promote", summary="一键将高票候选景点正式排入第 N 天行程")
async def promote_candidate(
    trip_id: str,
    candidate_id: str,
    body: PromoteCandidateRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    trip, _ = require_trip_member(db, trip_id, user.id, require_edit=True)
    cand = db.get(CandidatePoi, candidate_id)
    if not cand or cand.trip_id != trip_id:
        raise HTTPException(status_code=404, detail="候选景点不存在")
    day_events = db.execute(
        select(TripEvent).where(TripEvent.trip_id == trip_id, TripEvent.day_index == body.day_index)
    ).scalars().all()
    ev = TripEvent(
        id=new_id("evt"),
        trip_id=trip_id,
        day_index=body.day_index,
        order_index=len(day_events),
        event_type=cand.event_type,
        poi_id=cand.poi_id,
        title=cand.name,
        address=cand.address,
        lat=cand.lat,
        lng=cand.lng,
        start_time=body.start_time,
        duration_min=90,
        note=f"高票入选：{cand.reason}" if cand.reason else "来自灵感投票池",
        created_by=user.id,
    )
    cand.status = "SCHEDULED"
    cand.scheduled_day = body.day_index
    trip.version += 1
    db.add(ev)
    db.commit()
    db.refresh(ev)
    ev_payload = serialize_event(ev)
    await room_manager.broadcast(
        trip_id,
        {"type": "CANDIDATE_PROMOTED", "trip_id": trip_id, "candidate_id": cand.id, "event": ev_payload},
    )
    return {"candidate_id": cand.id, "scheduled_day": body.day_index, "event": ev_payload}


# ---------- Comments ----------
@router.get("/api/v1/trips/{trip_id}/comments", summary="获取行程/节点/候选点评论列表")
def list_comments(
    trip_id: str,
    target_id: str | None = Query(default=None),
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    require_trip_member(db, trip_id, user.id, require_edit=False)
    stmt = select(Comment, User).join(User, User.id == Comment.user_id).where(Comment.trip_id == trip_id)
    if target_id:
        stmt = stmt.where(Comment.target_id == target_id)
    rows = db.execute(stmt.order_by(desc(Comment.created_at))).all()
    return {
        "items": [
            {
                "id": c.id,
                "trip_id": c.trip_id,
                "target_type": c.target_type,
                "target_id": c.target_id,
                "content": c.content,
                "sticker_id": c.sticker_id,
                "created_at": c.created_at.isoformat(),
                "author": {"user_id": u.id, "nickname": u.nickname, "avatar_emoji": u.avatar_emoji},
            }
            for c, u in rows
        ]
    }


@router.post("/api/v1/trips/{trip_id}/comments", status_code=status.HTTP_201_CREATED, summary="发表评论留言（实时广播房间）")
async def create_comment(
    trip_id: str,
    body: CommentCreateRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    require_trip_member(db, trip_id, user.id, require_edit=False)
    cmt = Comment(
        id=new_id("cmt"),
        trip_id=trip_id,
        target_type=body.target_type,
        target_id=body.target_id,
        user_id=user.id,
        content=body.content,
        sticker_id=body.sticker_id,
    )
    db.add(cmt)
    db.commit()
    db.refresh(cmt)
    payload = {
        "id": cmt.id,
        "trip_id": cmt.trip_id,
        "target_type": cmt.target_type,
        "target_id": cmt.target_id,
        "content": cmt.content,
        "sticker_id": cmt.sticker_id,
        "created_at": cmt.created_at.isoformat(),
        "author": {"user_id": user.id, "nickname": user.nickname, "avatar_emoji": user.avatar_emoji},
    }
    await room_manager.broadcast(trip_id, {"type": "COMMENT_ADDED", "trip_id": trip_id, "comment": payload})
    return payload


# ---------- Collaborative Checklist ----------
@router.get("/api/v1/trips/{trip_id}/checklist", summary="获取多人分工打包清单")
def list_checklist(trip_id: str, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    require_trip_member(db, trip_id, user.id, require_edit=False)
    items = db.execute(select(ChecklistItem).where(ChecklistItem.trip_id == trip_id)).scalars().all()
    uids = {i.assignee_user_id for i in items if i.assignee_user_id}
    umap = {u.id: u for u in db.execute(select(User).where(User.id.in_(uids))).scalars().all()} if uids else {}
    return {
        "templates": list(CHECKLIST_TEMPLATES.keys()),
        "items": [
            {
                "id": i.id,
                "category": i.category,
                "title": i.title,
                "is_checked": i.is_checked,
                "assignee": (
                    {
                        "user_id": i.assignee_user_id,
                        "nickname": umap[i.assignee_user_id].nickname,
                        "avatar_emoji": umap[i.assignee_user_id].avatar_emoji,
                    }
                    if i.assignee_user_id and i.assignee_user_id in umap
                    else None
                ),
            }
            for i in items
        ],
    }


@router.post("/api/v1/trips/{trip_id}/checklist", status_code=status.HTTP_201_CREATED, summary="新增分工清单项")
async def create_checklist_item(
    trip_id: str,
    body: ChecklistCreateRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    require_trip_member(db, trip_id, user.id, require_edit=True)
    item = ChecklistItem(
        id=new_id("chk"),
        trip_id=trip_id,
        category=body.category,
        title=body.title,
        assignee_user_id=body.assignee_user_id or user.id,
        is_checked=False,
    )
    db.add(item)
    db.commit()
    db.refresh(item)
    await room_manager.broadcast(trip_id, {"type": "CHECKLIST_UPDATED", "trip_id": trip_id, "item_id": item.id})
    return {"id": item.id, "category": item.category, "title": item.title, "assignee_user_id": item.assignee_user_id, "is_checked": item.is_checked}


@router.patch("/api/v1/trips/{trip_id}/checklist/{item_id}", summary="勾选物品或切换负责人")
async def update_checklist_item(
    trip_id: str,
    item_id: str,
    body: ChecklistUpdateRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    require_trip_member(db, trip_id, user.id, require_edit=True)
    item = db.get(ChecklistItem, item_id)
    if not item or item.trip_id != trip_id:
        raise HTTPException(status_code=404, detail="清单项不存在")
    if body.category is not None:
        item.category = body.category
    if body.title is not None:
        item.title = body.title
    if body.assignee_user_id is not None:
        item.assignee_user_id = body.assignee_user_id
    if body.is_checked is not None:
        item.is_checked = body.is_checked
    db.commit()
    await room_manager.broadcast(trip_id, {"type": "CHECKLIST_UPDATED", "trip_id": trip_id, "item_id": item.id, "is_checked": item.is_checked})
    return {"id": item.id, "category": item.category, "title": item.title, "assignee_user_id": item.assignee_user_id, "is_checked": item.is_checked}


@router.post("/api/v1/trips/{trip_id}/checklist/import-template", summary="一键导入常见出行物品模板（general / island / plateau / abroad）")
async def import_checklist_template(
    trip_id: str,
    body: ChecklistImportTemplateRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    require_trip_member(db, trip_id, user.id, require_edit=True)
    entries = CHECKLIST_TEMPLATES[body.template_key]
    created = []
    for cat, title in entries:
        it = ChecklistItem(id=new_id("chk"), trip_id=trip_id, category=cat, title=title, assignee_user_id=user.id, is_checked=False)
        db.add(it)
        created.append({"id": it.id, "category": cat, "title": title})
    db.commit()
    await room_manager.broadcast(trip_id, {"type": "CHECKLIST_UPDATED", "trip_id": trip_id})
    return {"imported_count": len(created), "items": created}


# ---------- Real-Time Trip Room WebSocket ----------
@router.websocket("/ws/trips/{trip_id}")
async def trip_room_websocket(websocket: WebSocket, trip_id: str, token: str = Query(...)):
    """
    多人协同行程房实时通道：
    - 客户端连接：ws://host:8000/ws/trips/{trip_id}?token=<JWT>
    - 支持上行消息：
      {"type": "PING"} -> 回 {"type": "PONG"}
      {"type": "PRESENCE", "viewing_day": 2} -> 广播房间所有在线队友正在看哪一天
      {"type": "TYPING", "target": "chat"} -> 广播输入状态
    """
    user_id = decode_access_token(token)
    if not user_id:
        await websocket.close(code=4401)
        return

    db = SessionLocal()
    try:
        user = db.get(User, user_id)
        member = db.execute(
            select(TripMember).where(TripMember.trip_id == trip_id, TripMember.user_id == user_id)
        ).scalar_one_or_none()
        if not user or not member:
            await websocket.close(code=4403)
            return
        nickname, emoji = user.nickname, user.avatar_emoji
    finally:
        db.close()

    conn = RoomConnection(websocket=websocket, user_id=user_id, nickname=nickname, avatar_emoji=emoji)
    await room_manager.connect(trip_id, conn)
    try:
        while True:
            msg = await websocket.receive_json()
            mtype = msg.get("type")
            if mtype == "PING":
                await websocket.send_json({"type": "PONG"})
            elif mtype == "PRESENCE":
                day = int(msg.get("viewing_day", 1))
                await room_manager.update_presence(trip_id, websocket, day)
            else:
                await room_manager.broadcast(
                    trip_id,
                    {"type": mtype or "CUSTOM", "from_user_id": user_id, "from_nickname": nickname, "data": msg.get("data")},
                )
    except WebSocketDisconnect:
        await room_manager.disconnect(trip_id, websocket)
