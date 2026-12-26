from __future__ import annotations

from datetime import datetime, timezone
from fastapi import APIRouter, Depends, HTTPException
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.core.database import get_db
from app.core.security import get_current_user
from app.models.entities import ChatMessage, ChatRoom, ChatRoomMember, User
from app.schemas.dto import (
    ChatMessageCreateRequest,
    DirectChatCreateRequest,
    GroupAddMembersRequest,
    GroupChatCreateRequest,
    GroupRenameRequest,
)

router = APIRouter(prefix="/api/v1/chats", tags=["微信式社交私聊与群聊"])


def _fmt_time(dt: datetime | None) -> str:
    if not dt:
        return ""
    return dt.strftime("%H:%M")


def _serialize_room(db: Session, room: ChatRoom, current_user_id: str) -> dict:
    member_rows = db.execute(
        select(ChatRoomMember).where(ChatRoomMember.room_id == room.id)
    ).scalars().all()
    member_ids = [m.user_id for m in member_rows]
    users_map = {
        u.id: u
        for u in db.execute(select(User).where(User.id.in_(member_ids))).scalars().all()
    } if member_ids else {}

    last_msg = db.execute(
        select(ChatMessage)
        .where(ChatMessage.room_id == room.id)
        .order_by(ChatMessage.created_at.desc())
        .limit(1)
    ).scalar_one_or_none()

    display_name = room.name
    if room.room_type == "DIRECT":
        peer = next((users_map[uid] for uid in member_ids if uid != current_user_id and uid in users_map), None)
        if peer:
            display_name = peer.nickname

    members_out = [
        {
            "id": uid,
            "username": users_map[uid].username,
            "nickname": users_map[uid].nickname,
            "avatar_emoji": users_map[uid].avatar_emoji,
            "home_city": users_map[uid].home_city,
            "bio": users_map[uid].bio,
        }
        for uid in member_ids
        if uid in users_map
    ]

    last_sender_name = ""
    if last_msg and last_msg.sender_id in users_map:
        last_sender_name = users_map[last_msg.sender_id].nickname

    return {
        "id": room.id,
        "room_type": room.room_type,
        "name": display_name or "新聊天",
        "owner_id": room.owner_id,
        "member_count": len(members_out),
        "members": members_out,
        "last_message": last_msg.content if last_msg else "点击开始聊天",
        "last_sender_name": last_sender_name,
        "last_time": _fmt_time(last_msg.created_at if last_msg else room.updated_at),
        "updated_at": (last_msg.created_at if last_msg else room.updated_at).isoformat(),
    }


def _assert_member(db: Session, room_id: str, user_id: str) -> ChatRoom:
    room = db.get(ChatRoom, room_id)
    if not room:
        raise HTTPException(status_code=404, detail="聊天会话不存在")
    mem = db.execute(
        select(ChatRoomMember).where(
            ChatRoomMember.room_id == room_id,
            ChatRoomMember.user_id == user_id,
        )
    ).scalar_one_or_none()
    if not mem:
        raise HTTPException(status_code=403, detail="你不在该聊天会话中")
    return room


@router.get("", summary="获取当前用户的私聊与群聊会话列表")
def list_my_chats(user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    room_ids = db.execute(
        select(ChatRoomMember.room_id).where(ChatRoomMember.user_id == user.id)
    ).scalars().all()
    if not room_ids:
        return {"items": []}
    rooms = db.execute(
        select(ChatRoom).where(ChatRoom.id.in_(room_ids)).order_by(ChatRoom.updated_at.desc())
    ).scalars().all()
    return {"items": [_serialize_room(db, r, user.id) for r in rooms]}


@router.post("/direct", summary="发起或打开与指定用户的 1 对 1 私聊")
def open_or_create_direct_chat(
    body: DirectChatCreateRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    if body.target_user_id == user.id:
        raise HTTPException(status_code=400, detail="不能和自己发起私聊")
    target = db.get(User, body.target_user_id)
    if not target:
        raise HTTPException(status_code=404, detail="目标用户不存在")

    my_room_ids = db.execute(
        select(ChatRoomMember.room_id).where(ChatRoomMember.user_id == user.id)
    ).scalars().all()
    if my_room_ids:
        candidate_rooms = db.execute(
            select(ChatRoom).where(ChatRoom.id.in_(my_room_ids), ChatRoom.room_type == "DIRECT")
        ).scalars().all()
        for r in candidate_rooms:
            mids = set(
                db.execute(select(ChatRoomMember.user_id).where(ChatRoomMember.room_id == r.id)).scalars().all()
            )
            if mids == {user.id, target.id}:
                return _serialize_room(db, r, user.id)

    room = ChatRoom(room_type="DIRECT", name=target.nickname, owner_id=user.id)
    db.add(room)
    db.flush()
    db.add_all(
        [
            ChatRoomMember(room_id=room.id, user_id=user.id, role="OWNER"),
            ChatRoomMember(room_id=room.id, user_id=target.id, role="MEMBER"),
        ]
    )
    db.commit()
    db.refresh(room)
    return _serialize_room(db, room, user.id)


@router.post("/group", summary="发起多人旅行群聊")
def create_group_chat(
    body: GroupChatCreateRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    room = ChatRoom(room_type="GROUP", name=body.name.strip(), owner_id=user.id)
    db.add(room)
    db.flush()

    unique_ids = [uid for uid in dict.fromkeys([user.id] + body.member_user_ids) if db.get(User, uid)]
    for uid in unique_ids:
        db.add(ChatRoomMember(room_id=room.id, user_id=uid, role="OWNER" if uid == user.id else "MEMBER"))

    db.add(
        ChatMessage(
            room_id=room.id,
            sender_id=user.id,
            msg_type="TEXT",
            content=f"我创建了群聊「{room.name}」，欢迎各位旅行搭子加入！",
        )
    )
    db.commit()
    db.refresh(room)
    return _serialize_room(db, room, user.id)


@router.post("/{room_id}/members", summary="拉新好友进入群聊")
def add_group_members(
    room_id: str,
    body: GroupAddMembersRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    room = _assert_member(db, room_id, user.id)
    if room.room_type != "GROUP":
        raise HTTPException(status_code=400, detail="单聊不支持直接加人，请发起群聊")
    existing = set(
        db.execute(select(ChatRoomMember.user_id).where(ChatRoomMember.room_id == room_id)).scalars().all()
    )
    added_names: list[str] = []
    for uid in body.user_ids:
        if uid not in existing:
            u = db.get(User, uid)
            if u:
                db.add(ChatRoomMember(room_id=room_id, user_id=uid, role="MEMBER"))
                added_names.append(u.nickname)
    if added_names:
        room.updated_at = datetime.now(timezone.utc)
        db.add(
            ChatMessage(
                room_id=room_id,
                sender_id=user.id,
                msg_type="TEXT",
                content=f"邀请了 {'、'.join(added_names)} 加入群聊",
            )
        )
        db.commit()
    return _serialize_room(db, room, user.id)


@router.patch("/{room_id}", summary="修改群聊名称")
def rename_group_chat(
    room_id: str,
    body: GroupRenameRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    room = _assert_member(db, room_id, user.id)
    room.name = body.name.strip()
    room.updated_at = datetime.now(timezone.utc)
    db.commit()
    return _serialize_room(db, room, user.id)


@router.get("/{room_id}/messages", summary="获取会话历史消息")
def list_messages(room_id: str, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    _assert_member(db, room_id, user.id)
    msgs = db.execute(
        select(ChatMessage)
        .where(ChatMessage.room_id == room_id)
        .order_by(ChatMessage.created_at.asc())
    ).scalars().all()
    sender_ids = list({m.sender_id for m in msgs})
    users_map = {
        u.id: u for u in db.execute(select(User).where(User.id.in_(sender_ids))).scalars().all()
    } if sender_ids else {}
    return {
        "room_id": room_id,
        "items": [
            {
                "id": m.id,
                "room_id": m.room_id,
                "sender_id": m.sender_id,
                "sender_name": users_map[m.sender_id].nickname if m.sender_id in users_map else "旅友",
                "sender_emoji": users_map[m.sender_id].avatar_emoji if m.sender_id in users_map else "🐻",
                "msg_type": m.msg_type,
                "content": m.content,
                "time_text": _fmt_time(m.created_at),
                "created_at": m.created_at.isoformat(),
            }
            for m in msgs
        ],
    }


@router.post("/{room_id}/messages", summary="发送聊天消息")
def send_message(
    room_id: str,
    body: ChatMessageCreateRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    room = _assert_member(db, room_id, user.id)
    now = datetime.now(timezone.utc)
    msg = ChatMessage(
        room_id=room_id,
        sender_id=user.id,
        msg_type=body.msg_type,
        content=body.content.strip(),
        created_at=now,
    )
    room.updated_at = now
    db.add(msg)
    db.commit()
    db.refresh(msg)
    return {
        "id": msg.id,
        "room_id": msg.room_id,
        "sender_id": msg.sender_id,
        "sender_name": user.nickname,
        "sender_emoji": user.avatar_emoji,
        "msg_type": msg.msg_type,
        "content": msg.content,
        "time_text": _fmt_time(msg.created_at),
        "created_at": msg.created_at.isoformat(),
    }


@router.delete("/{room_id}/messages", summary="清空该会话聊天记录")
def clear_messages(room_id: str, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    _assert_member(db, room_id, user.id)
    msgs = db.execute(select(ChatMessage).where(ChatMessage.room_id == room_id)).scalars().all()
    for m in msgs:
        db.delete(m)
    db.commit()
    return {"cleared": len(msgs)}
