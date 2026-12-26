from __future__ import annotations

from typing import Any, Literal, Optional
from pydantic import BaseModel, Field

EventTypeLiteral = Literal[
    "PLAY",
    "RESTAURANT",
    "HOTEL",
    "CUSTOM_HOTEL",
    "PLAIN",
    "TRAIN",
    "BUS",
    "SHIP",
    "AUTOMOBILE",
    "BICYCLE",
    "WALKING",
    "TRANSPORT_OTHER",
    "LOCATION_OTHER",
    "CUSTOM",
    "UNKNOWN",
]

VisibilityLiteral = Literal["PRIVATE", "FRIENDS", "PUBLIC"]
RoleLiteral = Literal["OWNER", "EDITOR", "VIEWER"]
VoteLiteral = Literal["UP", "MAYBE", "DOWN"]
TravelModeLiteral = Literal["WALKING", "DRIVING", "TRANSIT", "CYCLING"]


# ---------- Auth & Profile ----------
class RegisterRequest(BaseModel):
    username: str = Field(min_length=3, max_length=64)
    password: str = Field(min_length=6, max_length=128)
    nickname: str = Field(min_length=1, max_length=64)
    avatar_emoji: str = "🐻"


class LoginRequest(BaseModel):
    username: str
    password: str


class UpdateProfileRequest(BaseModel):
    nickname: Optional[str] = None
    avatar_url: Optional[str] = None
    avatar_emoji: Optional[str] = None
    avatar_frame: Optional[str] = None
    bio: Optional[str] = None
    home_city: Optional[str] = None
    home_lat: Optional[float] = None
    home_lng: Optional[float] = None
    travel_taste_tags: Optional[list[str]] = None


class UserProfileOut(BaseModel):
    id: str
    username: str
    nickname: str
    avatar_url: str
    avatar_emoji: str
    avatar_frame: str
    bio: str
    home_city: str
    home_lat: float
    home_lng: float
    travel_taste_tags: list[str]


class TokenResponse(BaseModel):
    access_token: str
    token_type: str = "bearer"
    user: UserProfileOut


class FootprintCreateRequest(BaseModel):
    city_name: str
    country: str = "中国"
    emoji: str = "📍"
    lat: float = 0.0
    lng: float = 0.0


# ---------- Trips & Events ----------
class TripCreateRequest(BaseModel):
    title: str = Field(min_length=1, max_length=128)
    city_name: str = Field(min_length=1, max_length=64)
    cover_url: str = ""
    cover_emoji: str = "🗺️"
    center_lat: float = 25.70
    center_lng: float = 100.18
    start_date: str = ""
    days_count: int = Field(default=3, ge=1, le=30)
    style_tags: list[str] = Field(default_factory=lambda: ["躺平治愈"])
    highlight_note: str = ""
    visibility: VisibilityLiteral = "PRIVATE"


class TripUpdateRequest(BaseModel):
    title: Optional[str] = None
    city_name: Optional[str] = None
    cover_url: Optional[str] = None
    cover_emoji: Optional[str] = None
    start_date: Optional[str] = None
    days_count: Optional[int] = Field(default=None, ge=1, le=30)
    style_tags: Optional[list[str]] = None
    highlight_note: Optional[str] = None
    visibility: Optional[VisibilityLiteral] = None
    expected_version: Optional[int] = None  # 可选乐观锁检查


class JoinTripRequest(BaseModel):
    invite_code: str = Field(min_length=4, max_length=16)


class UpdateMemberRoleRequest(BaseModel):
    role: RoleLiteral


class TripEventCreateRequest(BaseModel):
    day_index: int = Field(ge=1, le=30)
    order_index: Optional[int] = None
    event_type: EventTypeLiteral = "PLAY"
    poi_id: str = ""
    title: str = Field(min_length=1, max_length=128)
    address: str = ""
    lat: float = 0.0
    lng: float = 0.0
    start_time: str = "10:00"
    duration_min: int = Field(default=90, ge=5, le=1440)
    note: str = ""
    cost_estimate: float = 0.0
    cover_url: str = ""


class TripEventUpdateRequest(BaseModel):
    day_index: Optional[int] = Field(default=None, ge=1, le=30)
    order_index: Optional[int] = None
    event_type: Optional[EventTypeLiteral] = None
    title: Optional[str] = None
    address: Optional[str] = None
    lat: Optional[float] = None
    lng: Optional[float] = None
    start_time: Optional[str] = None
    duration_min: Optional[int] = None
    note: Optional[str] = None
    cost_estimate: Optional[float] = None


class ReorderItem(BaseModel):
    event_id: str
    day_index: int = Field(ge=1, le=30)
    order_index: int = Field(ge=0)


class BatchReorderRequest(BaseModel):
    items: list[ReorderItem]


class SnapshotCreateRequest(BaseModel):
    summary: str = "手动保存历史版本"


class RouteCalcRequest(BaseModel):
    origin_poi_id: str
    origin_lat: float
    origin_lng: float
    dest_poi_id: str
    dest_lat: float
    dest_lng: float
    travel_type: TravelModeLiteral = "DRIVING"


# ---------- Collaboration: Voting, Comments, Checklist ----------
class CandidateCreateRequest(BaseModel):
    name: str = Field(min_length=1, max_length=128)
    poi_id: str = ""
    event_type: EventTypeLiteral = "PLAY"
    address: str = ""
    lat: float = 0.0
    lng: float = 0.0
    reason: str = ""


class VoteRequest(BaseModel):
    vote_type: VoteLiteral


class PromoteCandidateRequest(BaseModel):
    day_index: int = Field(ge=1, le=30)
    start_time: str = "14:30"


class CommentCreateRequest(BaseModel):
    target_type: Literal["TRIP", "EVENT", "CANDIDATE"] = "TRIP"
    target_id: Optional[str] = None
    content: str = Field(min_length=1, max_length=1000)
    sticker_id: Optional[str] = None


class ChecklistCreateRequest(BaseModel):
    category: str = "常用物品"
    title: str = Field(min_length=1, max_length=128)
    assignee_user_id: Optional[str] = None


class ChecklistUpdateRequest(BaseModel):
    category: Optional[str] = None
    title: Optional[str] = None
    assignee_user_id: Optional[str] = None
    is_checked: Optional[bool] = None


class ChecklistImportTemplateRequest(BaseModel):
    template_key: Literal["general", "island", "plateau", "abroad"] = "general"


# ---------- Social Extras: Collections, Ledger, Diary, Stamps ----------
class CollectionCreateRequest(BaseModel):
    title: str = Field(min_length=1, max_length=128)
    description: str = ""
    city_name: str = ""
    is_public: bool = True


class CollectionItemCreateRequest(BaseModel):
    poi_id: str = ""
    name: str
    category: EventTypeLiteral = "PLAY"
    lat: float = 0.0
    lng: float = 0.0
    remark: str = ""


class ExpenseCreateRequest(BaseModel):
    title: str = Field(min_length=1, max_length=128)
    category: str = "餐饮"
    amount: float = Field(gt=0)
    currency: str = "CNY"
    payer_user_id: Optional[str] = None  # 默认为当前登录用户
    poi_id: Optional[str] = None
    split_mode: Literal["EQUAL", "CUSTOM"] = "EQUAL"
    participant_user_ids: list[str] = Field(default_factory=list)
    custom_splits: dict[str, float] = Field(default_factory=dict)  # 原币种或人民币自定义分摊
    receipt_url: str = ""


class DiaryCreateRequest(BaseModel):
    trip_id: Optional[str] = None
    title: str = Field(min_length=1, max_length=128)
    city_name: str = ""
    content_markdown: str = ""
    photos: list[dict[str, Any]] = Field(default_factory=list)
    theme_color: str = "#FFF9F0"
    is_public: bool = True


class PhotoExifItem(BaseModel):
    uri: str
    taken_at: int  # Unix timestamp (seconds)
    lat: float
    lng: float
    city_hint: str = ""


class PhotoClusterRequest(BaseModel):
    home_lat: float = 31.2304
    home_lng: float = 121.4737
    min_distance_from_home_km: float = 50.0
    split_gap_hours: float = 48.0
    photos: list[PhotoExifItem]


class StampCreateRequest(BaseModel):
    album_name: str = "默认集章册"
    title: str = Field(min_length=1, max_length=128)
    image_url: str = ""
    country: str = "中国"
    city_name: str = ""
    lat: float = 0.0
    lng: float = 0.0
    note: str = ""


# ---------- AI Companion ----------
class AiChatRequest(BaseModel):
    session_id: Optional[str] = None
    trip_id: Optional[str] = None
    prompt: str = Field(min_length=1, max_length=4000)


class AiParseLinkRequest(BaseModel):
    raw_text_or_url: str = Field(min_length=2, max_length=8000)


class AiMarkPlaceAddedRequest(BaseModel):
    journey_id: str
    message_uuid: str
    place_id: str


class AiScanPostRequest(BaseModel):
    title: str = ""
    body_text: str = Field(min_length=1, max_length=6000)
    fallback_lat: float = 34.2148
    fallback_lng: float = 108.9658


# ---------- WeChat-style Social Chat (DM & Group) ----------
class DirectChatCreateRequest(BaseModel):
    target_user_id: str


class GroupChatCreateRequest(BaseModel):
    name: str = Field(min_length=1, max_length=64)
    member_user_ids: list[str] = Field(default_factory=list)


class GroupAddMembersRequest(BaseModel):
    user_ids: list[str] = Field(min_length=1)


class GroupRenameRequest(BaseModel):
    name: str = Field(min_length=1, max_length=64)


class ChatMessageCreateRequest(BaseModel):
    content: str = Field(min_length=1, max_length=4000)
    msg_type: Literal["TEXT", "IMAGE", "LOCATION", "SPOT_CARD", "TRIP_CARD", "POST_CARD"] = "TEXT"


# ---------- Spatial Spots & Multi-Post Community ----------
class SpotPostCreateRequest(BaseModel):
    title: str = ""
    body_text: str = Field(min_length=1, max_length=6000)
    images: list[str] = Field(default_factory=list)
    style_tag: str = "随手拍"
    city_name: str = "西安"
    district_name: str = "大唐不夜城"
    spot_name: str = ""
    lat: float = 34.2148
    lng: float = 108.9658
    card_bg_hex: int = 0xFFFFECEA
    card_accent_hex: int = 0xFFE04843


class SpotPostCommentCreateRequest(BaseModel):
    content: str = Field(min_length=1, max_length=1000)
