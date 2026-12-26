from __future__ import annotations

import json
from fastapi import APIRouter, Depends, HTTPException
from fastapi.responses import StreamingResponse
from pydantic import BaseModel, Field
from sqlalchemy import desc, select
from sqlalchemy.orm import Session

from app.core.database import SessionLocal, get_db
from app.core.security import get_current_user
from app.models.entities import AiAddedPlace, AiMessage, AiSession, User, new_id
from app.schemas.dto import AiChatRequest, AiMarkPlaceAddedRequest, AiParseLinkRequest, AiScanPostRequest
from app.services.ai_service import (
    extract_memories_from_memos,
    generate_pet_visit_card,
    parse_travel_note,
    scan_post_for_spots,
    stream_ai_travel_response,
)

router = APIRouter(prefix="/api/v1/ai", tags=["AI 旅行搭子（SSE 流式多卡片 + 游记解析）"])


class AiVisitGenerateRequest(BaseModel):
    intent: str = Field(default="交换私藏去处")
    my_pet: str = Field(default="青团")
    target_nickname: str = Field(default="长安阿梨")
    target_pet: str = Field(default="阿橘")
    city: str = Field(default="西安")
    featured_place: str = Field(default="曲江隐世咖啡")


class AiExtractMemoriesRequest(BaseModel):
    memos: list[str] = Field(default_factory=list)
    existing_memories: list[str] = Field(default_factory=list)


@router.get("/sessions", summary="获取当前用户的 AI 对话历史会话列表")
def list_sessions(user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    rows = (
        db.execute(select(AiSession).where(AiSession.user_id == user.id).order_by(desc(AiSession.created_at)))
        .scalars()
        .all()
    )
    return {
        "items": [
            {"id": s.id, "trip_id": s.trip_id, "title": s.title, "created_at": s.created_at.isoformat()}
            for s in rows
        ]
    }


@router.get("/sessions/{session_id}/messages", summary="获取某个 AI 会话下的全部多卡片消息历史")
def list_session_messages(session_id: str, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    sess = db.get(AiSession, session_id)
    if not sess or sess.user_id != user.id:
        raise HTTPException(status_code=404, detail="会话不存在")
    msgs = (
        db.execute(select(AiMessage).where(AiMessage.session_id == session_id).order_by(AiMessage.created_at))
        .scalars()
        .all()
    )
    return {
        "session_id": session_id,
        "items": [
            {
                "id": m.id,
                "role": m.role,
                "content_text": m.content_text,
                "cards": json.loads(m.cards_json or "[]"),
                "created_at": m.created_at.isoformat(),
            }
            for m in msgs
        ],
    }


@router.post("/chat/stream", summary="AI 搭子流式多卡片对话（SSE: thinking / text_delta / poi_list_card / journey_plan_card / choices_card / done）")
async def chat_stream(body: AiChatRequest, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    if body.session_id:
        sess = db.get(AiSession, body.session_id)
        if not sess or sess.user_id != user.id:
            raise HTTPException(status_code=404, detail="会话不存在")
    else:
        sess = AiSession(id=new_id("ais"), user_id=user.id, trip_id=body.trip_id, title=body.prompt[:24])
        db.add(sess)
        db.flush()

    user_msg = AiMessage(id=new_id("aim"), session_id=sess.id, role="user", content_text=body.prompt, cards_json="[]")
    db.add(user_msg)
    db.commit()

    session_id = sess.id
    assistant_msg_id = new_id("aim")
    collected_cards: list[dict] = []

    async def event_generator():
        yield f"event: session\ndata: {json.dumps({'session_id': session_id, 'message_id': assistant_msg_id}, ensure_ascii=False)}\n\n"
        async for chunk in stream_ai_travel_response(body.prompt, assistant_msg_id, collected_cards):
            yield chunk
        # 流结束后持久化多卡片结果
        save_db = SessionLocal()
        try:
            md_text = next((c.get("text", "") for c in collected_cards if c.get("type") == "markdown"), "")
            save_db.add(
                AiMessage(
                    id=assistant_msg_id,
                    session_id=session_id,
                    role="assistant",
                    content_text=md_text,
                    cards_json=json.dumps(collected_cards, ensure_ascii=False),
                )
            )
            save_db.commit()
        finally:
            save_db.close()

    return StreamingResponse(event_generator(), media_type="text/event-stream")


@router.post("/parse-link", summary="粘贴游记文字或网页链接，由后端 DeepSeek 自动抽取结构化 POI 列表")
async def parse_link(body: AiParseLinkRequest, user: User = Depends(get_current_user)):
    return await parse_travel_note(body.raw_text_or_url)


@router.post("/scan-post", summary="发帖后自动调用后端 DeepSeek 扫描正文提取打卡推荐")
async def scan_post(body: AiScanPostRequest, user: User = Depends(get_current_user)):
    return await scan_post_for_spots(body.title, body.body_text, body.fallback_lat, body.fallback_lng)


@router.post("/visit-generate", summary="M6.3 使用后端 DeepSeek 生成双宠串门破冰卡片")
async def visit_generate(body: AiVisitGenerateRequest, user: User = Depends(get_current_user)):
    return await generate_pet_visit_card(
        my_nickname=user.nickname,
        my_pet=body.my_pet,
        target_nickname=body.target_nickname,
        target_pet=body.target_pet,
        intent=body.intent,
        city=body.city,
        featured_place=body.featured_place,
    )


@router.post("/extract-memories", summary="M6.4 从碎碎念中调用 DeepSeek 提炼长期偏好记忆")
async def extract_memories(body: AiExtractMemoriesRequest, user: User = Depends(get_current_user)):
    return await extract_memories_from_memos(body.memos, body.existing_memories)


@router.post("/added-places", summary="记录 AI 聊天卡片中的某个推荐地点已加入指定行程（复刻 PlaceDatabase 能力）")
def mark_place_added(body: AiMarkPlaceAddedRequest, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    exists = db.execute(
        select(AiAddedPlace).where(
            AiAddedPlace.journey_id == body.journey_id,
            AiAddedPlace.message_uuid == body.message_uuid,
            AiAddedPlace.place_id == body.place_id,
        )
    ).scalar_one_or_none()
    if not exists:
        db.add(AiAddedPlace(journey_id=body.journey_id, message_uuid=body.message_uuid, place_id=body.place_id))
        db.commit()
    return {"recorded": True, "journey_id": body.journey_id, "message_uuid": body.message_uuid, "place_id": body.place_id}


@router.get("/added-places/{journey_id}", summary="查询某行程中所有从 AI 卡片加入的地点状态")
def list_added_places(journey_id: str, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    rows = db.execute(select(AiAddedPlace).where(AiAddedPlace.journey_id == journey_id)).scalars().all()
    return {
        "journey_id": journey_id,
        "items": [{"message_uuid": r.message_uuid, "place_id": r.place_id} for r in rows],
    }
