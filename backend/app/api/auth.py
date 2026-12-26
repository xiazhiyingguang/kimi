from __future__ import annotations

import json
from fastapi import APIRouter, Depends, HTTPException, status
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.core.database import get_db
from app.core.security import create_access_token, get_current_user, hash_password, verify_password
from app.models.entities import Footprint, User, UserFollow
from app.schemas.dto import (
    FootprintCreateRequest,
    LoginRequest,
    RegisterRequest,
    TokenResponse,
    UpdateProfileRequest,
    UserProfileOut,
)

router = APIRouter(prefix="/api/v1/auth", tags=["账号、资料与好友足迹"])


def serialize_user(user: User) -> UserProfileOut:
    return UserProfileOut(
        id=user.id,
        username=user.username,
        nickname=user.nickname,
        avatar_url=user.avatar_url,
        avatar_emoji=user.avatar_emoji,
        avatar_frame=user.avatar_frame,
        bio=user.bio,
        home_city=user.home_city,
        home_lat=user.home_lat,
        home_lng=user.home_lng,
        travel_taste_tags=json.loads(user.travel_taste_json or "[]"),
    )


@router.post("/register", response_model=TokenResponse, summary="注册新账号并签发 JWT")
def register(body: RegisterRequest, db: Session = Depends(get_db)):
    exists = db.execute(select(User).where(User.username == body.username)).scalar_one_or_none()
    if exists:
        raise HTTPException(status_code=status.HTTP_409_CONFLICT, detail="用户名已存在")
    user = User(
        username=body.username,
        password_hash=hash_password(body.password),
        nickname=body.nickname,
        avatar_emoji=body.avatar_emoji,
    )
    db.add(user)
    db.commit()
    db.refresh(user)
    return TokenResponse(access_token=create_access_token(user.id), user=serialize_user(user))


@router.post("/login", response_model=TokenResponse, summary="用户名密码登录（演示账号 bear / password123）")
def login(body: LoginRequest, db: Session = Depends(get_db)):
    user = db.execute(select(User).where(User.username == body.username)).scalar_one_or_none()
    if not user or not verify_password(body.password, user.password_hash):
        raise HTTPException(status_code=status.HTTP_401_UNAUTHORIZED, detail="用户名或密码错误")
    return TokenResponse(access_token=create_access_token(user.id), user=serialize_user(user))


@router.get("/me", response_model=UserProfileOut, summary="获取当前登录用户资料")
def get_me(user: User = Depends(get_current_user)):
    return serialize_user(user)


@router.get("/users", summary="获取平台已注册用户列表（含各用户足迹，客户端零延迟瞬开主页）")
def list_users(db: Session = Depends(get_db)):
    users = db.execute(select(User).order_by(User.created_at.asc())).scalars().all()
    all_fps = db.execute(select(Footprint)).scalars().all()
    fps_by_user: dict[str, list[dict]] = {}
    for f in all_fps:
        fps_by_user.setdefault(f.user_id, []).append(
            {
                "city_name": f.city_name,
                "country": f.country,
                "emoji": f.emoji,
                "lat": f.lat,
                "lng": f.lng,
                "visit_count": f.visit_count,
            }
        )
    items = []
    for u in users:
        data = serialize_user(u).model_dump()
        data["footprints"] = fps_by_user.get(u.id, [])
        items.append(data)
    return {
        "total": len(items),
        "items": items,
    }


@router.get("/users/{target_user_id}/profile", summary="获取指定真实用户的公开主页资料与足迹地图")
def get_user_public_profile(target_user_id: str, db: Session = Depends(get_db)):
    target = db.get(User, target_user_id)
    if not target:
        raise HTTPException(status_code=404, detail="用户不存在")
    fps = db.execute(select(Footprint).where(Footprint.user_id == target.id)).scalars().all()
    follower_count = len(db.execute(select(UserFollow).where(UserFollow.followee_id == target.id)).scalars().all())
    following_count = len(db.execute(select(UserFollow).where(UserFollow.follower_id == target.id)).scalars().all())
    return {
        "user": serialize_user(target).model_dump(),
        "follower_count": follower_count,
        "following_count": following_count,
        "footprints": [
            {
                "city_name": f.city_name,
                "country": f.country,
                "emoji": f.emoji,
                "lat": f.lat,
                "lng": f.lng,
                "visit_count": f.visit_count,
            }
            for f in fps
        ],
    }


@router.patch("/me", response_model=UserProfileOut, summary="更新个人资料与旅行偏好标签")
def update_me(body: UpdateProfileRequest, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    if body.nickname is not None:
        user.nickname = body.nickname
    if body.avatar_url is not None:
        user.avatar_url = body.avatar_url
    if body.avatar_emoji is not None:
        user.avatar_emoji = body.avatar_emoji
    if body.avatar_frame is not None:
        user.avatar_frame = body.avatar_frame
    if body.bio is not None:
        user.bio = body.bio
    if body.home_city is not None:
        user.home_city = body.home_city
    if body.home_lat is not None:
        user.home_lat = body.home_lat
    if body.home_lng is not None:
        user.home_lng = body.home_lng
    if body.travel_taste_tags is not None:
        user.travel_taste_json = json.dumps(body.travel_taste_tags, ensure_ascii=False)
    db.commit()
    db.refresh(user)
    return serialize_user(user)


@router.post("/follow/{target_user_id}", summary="关注/取关旅行好友")
def toggle_follow(target_user_id: str, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    if target_user_id == user.id:
        raise HTTPException(status_code=400, detail="不能关注自己")
    target = db.get(User, target_user_id)
    if not target:
        raise HTTPException(status_code=404, detail="目标用户不存在")
    existing = db.execute(
        select(UserFollow).where(UserFollow.follower_id == user.id, UserFollow.followee_id == target_user_id)
    ).scalar_one_or_none()
    if existing:
        db.delete(existing)
        db.commit()
        return {"following": False, "target_user_id": target_user_id}
    db.add(UserFollow(follower_id=user.id, followee_id=target_user_id))
    db.commit()
    return {"following": True, "target_user_id": target_user_id}


@router.post("/footprints", summary="点亮个人城市足迹（重复城市自动累加到访次数）")
def add_footprint(body: FootprintCreateRequest, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    fp = db.execute(
        select(Footprint).where(Footprint.user_id == user.id, Footprint.city_name == body.city_name)
    ).scalar_one_or_none()
    if fp:
        fp.visit_count += 1
        fp.emoji = body.emoji or fp.emoji
    else:
        fp = Footprint(
            user_id=user.id,
            city_name=body.city_name,
            country=body.country,
            emoji=body.emoji,
            lat=body.lat,
            lng=body.lng,
            visit_count=1,
        )
        db.add(fp)
    db.commit()
    db.refresh(fp)
    return {
        "city_name": fp.city_name,
        "country": fp.country,
        "emoji": fp.emoji,
        "lat": fp.lat,
        "lng": fp.lng,
        "visit_count": fp.visit_count,
    }


@router.get("/footprints/shared", summary="获取我的足迹及好友共同去过的城市共鸣列表")
def get_shared_footprints(user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    my_fps = db.execute(select(Footprint).where(Footprint.user_id == user.id)).scalars().all()
    friend_ids = db.execute(select(UserFollow.followee_id).where(UserFollow.follower_id == user.id)).scalars().all()
    friends_map = {u.id: u for u in db.execute(select(User).where(User.id.in_(friend_ids))).scalars().all()} if friend_ids else {}
    friend_fps = (
        db.execute(select(Footprint).where(Footprint.user_id.in_(friend_ids))).scalars().all()
        if friend_ids
        else []
    )
    by_city: dict[str, list[dict]] = {}
    for fp in friend_fps:
        fu = friends_map.get(fp.user_id)
        if fu:
            by_city.setdefault(fp.city_name, []).append(
                {"user_id": fu.id, "nickname": fu.nickname, "avatar_emoji": fu.avatar_emoji, "visit_count": fp.visit_count}
            )
    return {
        "total_cities": len(my_fps),
        "items": [
            {
                "city_name": fp.city_name,
                "country": fp.country,
                "emoji": fp.emoji,
                "lat": fp.lat,
                "lng": fp.lng,
                "visit_count": fp.visit_count,
                "friends_also_visited": by_city.get(fp.city_name, []),
            }
            for fp in my_fps
        ],
    }
