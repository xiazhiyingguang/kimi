from __future__ import annotations

import uuid
from datetime import datetime, timezone
from typing import Optional

from sqlalchemy import (
    Boolean,
    DateTime,
    Float,
    ForeignKey,
    Integer,
    String,
    Text,
    UniqueConstraint,
)
from sqlalchemy.orm import Mapped, mapped_column

from app.core.database import Base


def new_id(prefix: str) -> str:
    return f"{prefix}_{uuid.uuid4().hex[:12]}"


def utc_now() -> datetime:
    return datetime.now(timezone.utc)


class User(Base):
    __tablename__ = "users"

    id: Mapped[str] = mapped_column(String(40), primary_key=True, default=lambda: new_id("usr"))
    username: Mapped[str] = mapped_column(String(64), unique=True, index=True, nullable=False)
    password_hash: Mapped[str] = mapped_column(String(256), nullable=False)
    nickname: Mapped[str] = mapped_column(String(64), nullable=False)
    avatar_url: Mapped[str] = mapped_column(String(512), default="")
    avatar_emoji: Mapped[str] = mapped_column(String(16), default="🐻")
    avatar_frame: Mapped[str] = mapped_column(String(32), default="cream_circle")
    bio: Mapped[str] = mapped_column(String(256), default="热爱漫游与分享的旅行家")
    home_city: Mapped[str] = mapped_column(String(64), default="上海")
    home_lat: Mapped[float] = mapped_column(Float, default=31.2304)
    home_lng: Mapped[float] = mapped_column(Float, default=121.4737)
    travel_taste_json: Mapped[str] = mapped_column(Text, default='["躺平治愈","美食寻味"]')
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now)


class UserFollow(Base):
    __tablename__ = "user_follows"
    __table_args__ = (UniqueConstraint("follower_id", "followee_id", name="uq_user_follow"),)

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    follower_id: Mapped[str] = mapped_column(String(40), ForeignKey("users.id"), index=True)
    followee_id: Mapped[str] = mapped_column(String(40), ForeignKey("users.id"), index=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now)


class Trip(Base):
    __tablename__ = "trips"

    id: Mapped[str] = mapped_column(String(40), primary_key=True, default=lambda: new_id("trp"))
    owner_id: Mapped[str] = mapped_column(String(40), ForeignKey("users.id"), index=True)
    title: Mapped[str] = mapped_column(String(128), nullable=False)
    city_name: Mapped[str] = mapped_column(String(64), index=True, nullable=False)
    cover_url: Mapped[str] = mapped_column(String(512), default="")
    cover_emoji: Mapped[str] = mapped_column(String(16), default="🗺️")
    center_lat: Mapped[float] = mapped_column(Float, index=True, default=25.70)
    center_lng: Mapped[float] = mapped_column(Float, index=True, default=100.18)
    start_date: Mapped[str] = mapped_column(String(32), default="")
    days_count: Mapped[int] = mapped_column(Integer, default=3)
    style_tags_json: Mapped[str] = mapped_column(Text, default='["躺平治愈"]')
    highlight_note: Mapped[str] = mapped_column(Text, default="")
    visibility: Mapped[str] = mapped_column(String(16), index=True, default="PRIVATE")  # PRIVATE / FRIENDS / PUBLIC
    invite_code: Mapped[str] = mapped_column(String(16), unique=True, index=True, nullable=False)
    forked_from_trip_id: Mapped[Optional[str]] = mapped_column(String(40), nullable=True)
    forked_from_author: Mapped[Optional[str]] = mapped_column(String(64), nullable=True)
    like_count: Mapped[int] = mapped_column(Integer, default=0)
    bookmark_count: Mapped[int] = mapped_column(Integer, default=0)
    fork_count: Mapped[int] = mapped_column(Integer, default=0)
    version: Mapped[int] = mapped_column(Integer, default=1)  # 乐观锁版本号
    is_deleted: Mapped[bool] = mapped_column(Boolean, index=True, default=False)  # 软删除回收站
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now)
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now, onupdate=utc_now)


class TripMember(Base):
    __tablename__ = "trip_members"
    __table_args__ = (UniqueConstraint("trip_id", "user_id", name="uq_trip_member"),)

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    trip_id: Mapped[str] = mapped_column(String(40), ForeignKey("trips.id"), index=True)
    user_id: Mapped[str] = mapped_column(String(40), ForeignKey("users.id"), index=True)
    role: Mapped[str] = mapped_column(String(16), default="EDITOR")  # OWNER / EDITOR / VIEWER
    joined_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now)


class TripEvent(Base):
    __tablename__ = "trip_events"

    id: Mapped[str] = mapped_column(String(40), primary_key=True, default=lambda: new_id("evt"))
    trip_id: Mapped[str] = mapped_column(String(40), ForeignKey("trips.id"), index=True)
    day_index: Mapped[int] = mapped_column(Integer, default=1)
    order_index: Mapped[int] = mapped_column(Integer, default=0)
    event_type: Mapped[str] = mapped_column(String(32), default="PLAY")  # 15 类行程事件枚举
    poi_id: Mapped[str] = mapped_column(String(64), default="")
    title: Mapped[str] = mapped_column(String(128), nullable=False)
    address: Mapped[str] = mapped_column(String(256), default="")
    lat: Mapped[float] = mapped_column(Float, default=0.0)
    lng: Mapped[float] = mapped_column(Float, default=0.0)
    start_time: Mapped[str] = mapped_column(String(16), default="10:00")
    duration_min: Mapped[int] = mapped_column(Integer, default=90)
    note: Mapped[str] = mapped_column(Text, default="")
    cost_estimate: Mapped[float] = mapped_column(Float, default=0.0)
    cover_url: Mapped[str] = mapped_column(String(512), default="")
    created_by: Mapped[str] = mapped_column(String(40), default="")
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now)


class TripVersionSnapshot(Base):
    __tablename__ = "trip_versions"

    id: Mapped[str] = mapped_column(String(40), primary_key=True, default=lambda: new_id("ver"))
    trip_id: Mapped[str] = mapped_column(String(40), ForeignKey("trips.id"), index=True)
    version_no: Mapped[int] = mapped_column(Integer, nullable=False)
    operator_id: Mapped[str] = mapped_column(String(40), default="")
    summary: Mapped[str] = mapped_column(String(256), default="自动保存快照")
    snapshot_json: Mapped[str] = mapped_column(Text, nullable=False)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now)


class CandidatePoi(Base):
    __tablename__ = "candidate_pois"

    id: Mapped[str] = mapped_column(String(40), primary_key=True, default=lambda: new_id("cnd"))
    trip_id: Mapped[str] = mapped_column(String(40), ForeignKey("trips.id"), index=True)
    proposed_by: Mapped[str] = mapped_column(String(40), ForeignKey("users.id"))
    poi_id: Mapped[str] = mapped_column(String(64), default="")
    name: Mapped[str] = mapped_column(String(128), nullable=False)
    event_type: Mapped[str] = mapped_column(String(32), default="PLAY")
    address: Mapped[str] = mapped_column(String(256), default="")
    lat: Mapped[float] = mapped_column(Float, default=0.0)
    lng: Mapped[float] = mapped_column(Float, default=0.0)
    reason: Mapped[str] = mapped_column(Text, default="")
    status: Mapped[str] = mapped_column(String(16), default="OPEN")  # OPEN / SCHEDULED / REJECTED
    scheduled_day: Mapped[Optional[int]] = mapped_column(Integer, nullable=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now)


class PoiVote(Base):
    __tablename__ = "poi_votes"
    __table_args__ = (UniqueConstraint("candidate_id", "user_id", name="uq_candidate_vote"),)

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    candidate_id: Mapped[str] = mapped_column(String(40), ForeignKey("candidate_pois.id"), index=True)
    user_id: Mapped[str] = mapped_column(String(40), ForeignKey("users.id"), index=True)
    vote_type: Mapped[str] = mapped_column(String(16), nullable=False)  # UP / MAYBE / DOWN
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now, onupdate=utc_now)


class Comment(Base):
    __tablename__ = "comments"

    id: Mapped[str] = mapped_column(String(40), primary_key=True, default=lambda: new_id("cmt"))
    trip_id: Mapped[str] = mapped_column(String(40), ForeignKey("trips.id"), index=True)
    target_type: Mapped[str] = mapped_column(String(16), default="TRIP")  # TRIP / EVENT / CANDIDATE
    target_id: Mapped[Optional[str]] = mapped_column(String(40), nullable=True)
    user_id: Mapped[str] = mapped_column(String(40), ForeignKey("users.id"), index=True)
    content: Mapped[str] = mapped_column(Text, nullable=False)
    sticker_id: Mapped[Optional[str]] = mapped_column(String(64), nullable=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now)


class TripLike(Base):
    __tablename__ = "trip_likes"
    __table_args__ = (UniqueConstraint("trip_id", "user_id", name="uq_trip_like"),)

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    trip_id: Mapped[str] = mapped_column(String(40), ForeignKey("trips.id"), index=True)
    user_id: Mapped[str] = mapped_column(String(40), ForeignKey("users.id"), index=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now)


class TripBookmark(Base):
    __tablename__ = "trip_bookmarks"
    __table_args__ = (UniqueConstraint("trip_id", "user_id", name="uq_trip_bookmark"),)

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    trip_id: Mapped[str] = mapped_column(String(40), ForeignKey("trips.id"), index=True)
    user_id: Mapped[str] = mapped_column(String(40), ForeignKey("users.id"), index=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now)


class ChecklistItem(Base):
    __tablename__ = "checklist_items"

    id: Mapped[str] = mapped_column(String(40), primary_key=True, default=lambda: new_id("chk"))
    trip_id: Mapped[str] = mapped_column(String(40), ForeignKey("trips.id"), index=True)
    category: Mapped[str] = mapped_column(String(64), default="常用物品")
    title: Mapped[str] = mapped_column(String(128), nullable=False)
    assignee_user_id: Mapped[Optional[str]] = mapped_column(String(40), ForeignKey("users.id"), nullable=True)
    is_checked: Mapped[bool] = mapped_column(Boolean, default=False)
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now, onupdate=utc_now)


class RouteCache(Base):
    """参考逆向 RouteDatabase 设计的服务端共享算路缓存表"""

    __tablename__ = "route_cache"
    __table_args__ = (UniqueConstraint("origin_poi_id", "dest_poi_id", "travel_type", name="uq_route_cache"),)

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    origin_poi_id: Mapped[str] = mapped_column(String(64), index=True)
    dest_poi_id: Mapped[str] = mapped_column(String(64), index=True)
    travel_type: Mapped[str] = mapped_column(String(16), default="DRIVING")  # WALKING / DRIVING / TRANSIT / CYCLING
    distance_meters: Mapped[int] = mapped_column(Integer, nullable=False)
    duration_seconds: Mapped[int] = mapped_column(Integer, nullable=False)
    public_transit_info: Mapped[str] = mapped_column(Text, default="")
    polyline_json: Mapped[str] = mapped_column(Text, default="[]")
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now)


class PlaceCollection(Base):
    __tablename__ = "place_collections"

    id: Mapped[str] = mapped_column(String(40), primary_key=True, default=lambda: new_id("col"))
    owner_id: Mapped[str] = mapped_column(String(40), ForeignKey("users.id"), index=True)
    title: Mapped[str] = mapped_column(String(128), nullable=False)
    description: Mapped[str] = mapped_column(Text, default="")
    city_name: Mapped[str] = mapped_column(String(64), default="")
    is_public: Mapped[bool] = mapped_column(Boolean, default=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now)


class PlaceCollectionItem(Base):
    __tablename__ = "place_collection_items"

    id: Mapped[str] = mapped_column(String(40), primary_key=True, default=lambda: new_id("pci"))
    collection_id: Mapped[str] = mapped_column(String(40), ForeignKey("place_collections.id"), index=True)
    poi_id: Mapped[str] = mapped_column(String(64), default="")
    name: Mapped[str] = mapped_column(String(128), nullable=False)
    category: Mapped[str] = mapped_column(String(32), default="PLAY")
    lat: Mapped[float] = mapped_column(Float, default=0.0)
    lng: Mapped[float] = mapped_column(Float, default=0.0)
    remark: Mapped[str] = mapped_column(Text, default="")
    added_by: Mapped[str] = mapped_column(String(40), default="")
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now)


class LedgerExpense(Base):
    __tablename__ = "ledger_expenses"

    id: Mapped[str] = mapped_column(String(40), primary_key=True, default=lambda: new_id("exp"))
    trip_id: Mapped[str] = mapped_column(String(40), ForeignKey("trips.id"), index=True)
    payer_user_id: Mapped[str] = mapped_column(String(40), ForeignKey("users.id"))
    title: Mapped[str] = mapped_column(String(128), nullable=False)
    category: Mapped[str] = mapped_column(String(32), default="餐饮")  # 餐饮/住宿/交通/门票/购物/其他
    amount: Mapped[float] = mapped_column(Float, nullable=False)
    currency: Mapped[str] = mapped_column(String(8), default="CNY")
    amount_cny: Mapped[float] = mapped_column(Float, nullable=False)
    exchange_rate: Mapped[float] = mapped_column(Float, default=1.0)
    poi_id: Mapped[Optional[str]] = mapped_column(String(64), nullable=True)
    split_mode: Mapped[str] = mapped_column(String(16), default="EQUAL")  # EQUAL / CUSTOM
    splits_json: Mapped[str] = mapped_column(Text, default="{}")  # {user_id: share_cny}
    receipt_url: Mapped[str] = mapped_column(String(512), default="")
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now)


class TravelDiary(Base):
    __tablename__ = "travel_diaries"

    id: Mapped[str] = mapped_column(String(40), primary_key=True, default=lambda: new_id("dry"))
    user_id: Mapped[str] = mapped_column(String(40), ForeignKey("users.id"), index=True)
    trip_id: Mapped[Optional[str]] = mapped_column(String(40), ForeignKey("trips.id"), nullable=True)
    title: Mapped[str] = mapped_column(String(128), nullable=False)
    city_name: Mapped[str] = mapped_column(String(64), default="")
    content_markdown: Mapped[str] = mapped_column(Text, default="")
    photos_json: Mapped[str] = mapped_column(Text, default="[]")
    theme_color: Mapped[str] = mapped_column(String(16), default="#FFF9F0")
    is_public: Mapped[bool] = mapped_column(Boolean, default=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now)


class StampCollect(Base):
    __tablename__ = "stamps"

    id: Mapped[str] = mapped_column(String(40), primary_key=True, default=lambda: new_id("stp"))
    user_id: Mapped[str] = mapped_column(String(40), ForeignKey("users.id"), index=True)
    album_name: Mapped[str] = mapped_column(String(64), default="默认集章册")
    title: Mapped[str] = mapped_column(String(128), nullable=False)
    image_url: Mapped[str] = mapped_column(String(512), default="")
    country: Mapped[str] = mapped_column(String(64), default="中国")
    city_name: Mapped[str] = mapped_column(String(64), default="")
    lat: Mapped[float] = mapped_column(Float, default=0.0)
    lng: Mapped[float] = mapped_column(Float, default=0.0)
    note: Mapped[str] = mapped_column(Text, default="")
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now)


class Footprint(Base):
    __tablename__ = "footprints"
    __table_args__ = (UniqueConstraint("user_id", "city_name", name="uq_user_footprint"),)

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    user_id: Mapped[str] = mapped_column(String(40), ForeignKey("users.id"), index=True)
    city_name: Mapped[str] = mapped_column(String(64), index=True, nullable=False)
    country: Mapped[str] = mapped_column(String(64), default="中国")
    emoji: Mapped[str] = mapped_column(String(16), default="📍")
    lat: Mapped[float] = mapped_column(Float, default=0.0)
    lng: Mapped[float] = mapped_column(Float, default=0.0)
    visit_count: Mapped[int] = mapped_column(Integer, default=1)
    first_visited_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now)


class AiSession(Base):
    __tablename__ = "ai_sessions"

    id: Mapped[str] = mapped_column(String(40), primary_key=True, default=lambda: new_id("ais"))
    user_id: Mapped[str] = mapped_column(String(40), ForeignKey("users.id"), index=True)
    trip_id: Mapped[Optional[str]] = mapped_column(String(40), nullable=True)
    title: Mapped[str] = mapped_column(String(128), default="新旅行对话")
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now)


class AiMessage(Base):
    __tablename__ = "ai_messages"

    id: Mapped[str] = mapped_column(String(40), primary_key=True, default=lambda: new_id("aim"))
    session_id: Mapped[str] = mapped_column(String(40), ForeignKey("ai_sessions.id"), index=True)
    role: Mapped[str] = mapped_column(String(16), nullable=False)  # user / assistant
    content_text: Mapped[str] = mapped_column(Text, default="")
    cards_json: Mapped[str] = mapped_column(Text, default="[]")
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now)


class AiAddedPlace(Base):
    """参考逆向 PlaceDatabase 设计的 AI 推荐地点入库映射表"""

    __tablename__ = "ai_added_places"
    __table_args__ = (UniqueConstraint("journey_id", "message_uuid", "place_id", name="uq_ai_added_place"),)

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    journey_id: Mapped[str] = mapped_column(String(40), index=True)
    message_uuid: Mapped[str] = mapped_column(String(40), index=True)
    place_id: Mapped[str] = mapped_column(String(64), index=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now)


class ChatRoom(Base):
    """微信式即时聊天会话：支持单聊（DIRECT）与多人旅行群聊（GROUP）"""

    __tablename__ = "chat_rooms"

    id: Mapped[str] = mapped_column(String(40), primary_key=True, default=lambda: new_id("cht"))
    room_type: Mapped[str] = mapped_column(String(16), default="DIRECT")  # DIRECT / GROUP
    name: Mapped[str] = mapped_column(String(128), default="")
    avatar_color_idx: Mapped[int] = mapped_column(Integer, default=0)
    owner_id: Mapped[str] = mapped_column(String(40), ForeignKey("users.id"))
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now)


class ChatRoomMember(Base):
    __tablename__ = "chat_room_members"
    __table_args__ = (UniqueConstraint("room_id", "user_id", name="uq_chat_room_member"),)

    id: Mapped[int] = mapped_column(Integer, primary_key=True, autoincrement=True)
    room_id: Mapped[str] = mapped_column(String(40), ForeignKey("chat_rooms.id"), index=True)
    user_id: Mapped[str] = mapped_column(String(40), ForeignKey("users.id"), index=True)
    role: Mapped[str] = mapped_column(String(16), default="MEMBER")  # OWNER / MEMBER
    joined_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now)


class ChatMessage(Base):
    __tablename__ = "chat_messages"

    id: Mapped[str] = mapped_column(String(40), primary_key=True, default=lambda: new_id("msg"))
    room_id: Mapped[str] = mapped_column(String(40), ForeignKey("chat_rooms.id"), index=True)
    sender_id: Mapped[str] = mapped_column(String(40), ForeignKey("users.id"), index=True)
    msg_type: Mapped[str] = mapped_column(String(16), default="TEXT")  # TEXT / SPOT_CARD / TRIP_CARD
    content: Mapped[str] = mapped_column(Text, nullable=False)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now)


class Spot(Base):
    """地图空间地点桶（1 个地点可聚合 N 篇不同用户的真实帖子，带 Geohash 空间索引）"""

    __tablename__ = "spots"

    id: Mapped[str] = mapped_column(String(40), primary_key=True, default=lambda: new_id("spt"))
    city_name: Mapped[str] = mapped_column(String(64), index=True, nullable=False)
    district_name: Mapped[str] = mapped_column(String(64), index=True, default="")
    name: Mapped[str] = mapped_column(String(128), nullable=False)
    short_name: Mapped[str] = mapped_column(String(32), nullable=False)
    category: Mapped[str] = mapped_column(String(32), index=True, default="必逛街区")
    address_hint: Mapped[str] = mapped_column(String(160), default="")
    lat: Mapped[float] = mapped_column(Float, index=True, nullable=False)
    lng: Mapped[float] = mapped_column(Float, index=True, nullable=False)
    geohash: Mapped[str] = mapped_column(String(12), index=True, default="")
    card_bg_hex: Mapped[int] = mapped_column(Integer, default=0xFFFFECEA)
    card_accent_hex: Mapped[int] = mapped_column(Integer, default=0xFFE04843)
    cover_key: Mapped[str] = mapped_column(String(128), default="spot_datang")
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now)


class Post(Base):
    """用户发布的图文帖子（归属某个 Spot 地点桶，支持 1~9 图 + AI 自动扫描结果）"""

    __tablename__ = "posts"

    id: Mapped[str] = mapped_column(String(40), primary_key=True, default=lambda: new_id("pst"))
    spot_id: Mapped[str] = mapped_column(String(40), ForeignKey("spots.id"), index=True)
    author_id: Mapped[str] = mapped_column(String(40), ForeignKey("users.id"), index=True)
    title: Mapped[str] = mapped_column(String(128), nullable=False)
    body_text: Mapped[str] = mapped_column(Text, default="")
    images_json: Mapped[str] = mapped_column(Text, default="[]")
    style_tag: Mapped[str] = mapped_column(String(32), default="随手拍")
    ai_scan_summary: Mapped[Optional[str]] = mapped_column(String(160), nullable=True)
    ai_stops_json: Mapped[str] = mapped_column(Text, default="[]")
    like_count: Mapped[int] = mapped_column(Integer, default=0)
    bookmark_count: Mapped[int] = mapped_column(Integer, default=0)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now)


class PostComment(Base):
    __tablename__ = "post_comments"

    id: Mapped[str] = mapped_column(String(40), primary_key=True, default=lambda: new_id("pcm"))
    post_id: Mapped[str] = mapped_column(String(40), ForeignKey("posts.id"), index=True)
    author_id: Mapped[str] = mapped_column(String(40), ForeignKey("users.id"), index=True)
    content: Mapped[str] = mapped_column(Text, nullable=False)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utc_now)
