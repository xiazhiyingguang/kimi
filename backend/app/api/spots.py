from __future__ import annotations

import json
import math
from fastapi import APIRouter, Depends, HTTPException, Query
from sqlalchemy import desc, select
from sqlalchemy.orm import Session

from app.core.database import get_db
from app.core.security import get_current_user
from app.models.entities import Post, PostComment, Spot, User, UserFollow
from app.schemas.dto import SpotPostCommentCreateRequest, SpotPostCreateRequest
from app.services.ai_service import scan_post_for_spots
from app.services.route_service import haversine_meters

router = APIRouter(prefix="/api/v1/spots", tags=["空间地图探索（三级 LOD 聚合 + 同地多帖 + 空间索引）"])

_GEOHASH_BASE32 = "0123456789bcdefghjkmnpqrstuvwxyz"


def encode_geohash(lat: float, lng: float, precision: int = 7) -> str:
    lat_lo, lat_hi = -90.0, 90.0
    lng_lo, lng_hi = -180.0, 180.0
    bits = []
    even = True
    while len(bits) < precision * 5:
        if even:
            mid = (lng_lo + lng_hi) / 2
            if lng >= mid:
                bits.append(1)
                lng_lo = mid
            else:
                bits.append(0)
                lng_hi = mid
        else:
            mid = (lat_lo + lat_hi) / 2
            if lat >= mid:
                bits.append(1)
                lat_lo = mid
            else:
                bits.append(0)
                lat_hi = mid
        even = not even
    chars = []
    for i in range(0, len(bits), 5):
        val = 0
        for b in bits[i : i + 5]:
            val = (val << 1) | b
        chars.append(_GEOHASH_BASE32[val])
    return "".join(chars)


def _compute_spot_score(posts: list[Post], friend_ids: set[str]) -> float:
    total_likes = sum(p.like_count for p in posts)
    total_bookmarks = sum(p.bookmark_count for p in posts)
    has_friend = any(p.author_id in friend_ids for p in posts)
    score = (
        2.0 * math.log1p(total_likes)
        + 1.5 * math.log1p(total_bookmarks)
        + 0.85 * len(posts)
        + (4.5 if has_friend else 0.0)
    )
    return round(score, 3)


def _serialize_spot_bundle(
    spot: Spot,
    posts: list[Post],
    users_map: dict[str, User],
    comments_by_post: dict[str, list[PostComment]],
    friend_ids: set[str],
) -> dict:
    sorted_posts = sorted(
        posts,
        key=lambda p: (
            1 if p.author_id in friend_ids else 0,
            p.like_count + p.bookmark_count * 2,
            p.created_at,
        ),
        reverse=True,
    )
    serialized_posts = []
    for p in sorted_posts:
        author = users_map.get(p.author_id)
        cmts = comments_by_post.get(p.id, [])
        serialized_posts.append(
            {
                "id": p.id,
                "spot_id": p.spot_id,
                "author_id": p.author_id,
                "author_name": author.nickname if author else "旅友",
                "author_username": author.username if author else "traveler",
                "title": p.title,
                "body_text": p.body_text,
                "images": json.loads(p.images_json or "[]"),
                "style_tag": p.style_tag,
                "ai_scan_summary": p.ai_scan_summary,
                "ai_stops": json.loads(p.ai_stops_json or "[]"),
                "like_count": p.like_count,
                "bookmark_count": p.bookmark_count,
                "created_at": p.created_at.strftime("%m-%d %H:%M"),
                "comments": [
                    {
                        "id": c.id,
                        "author_name": users_map[c.author_id].nickname if c.author_id in users_map else "旅友",
                        "content": c.content,
                        "time_text": c.created_at.strftime("%m-%d %H:%M"),
                    }
                    for c in cmts
                ],
            }
        )

    top_post = sorted_posts[0] if sorted_posts else None
    top_author = users_map.get(top_post.author_id) if top_post else None
    return {
        "id": spot.id,
        "city_name": spot.city_name,
        "district_name": spot.district_name,
        "name": spot.name,
        "short_name": spot.short_name,
        "category": spot.category,
        "address_hint": spot.address_hint,
        "lat": spot.lat,
        "lng": spot.lng,
        "geohash": spot.geohash,
        "card_bg_hex": spot.card_bg_hex,
        "card_accent_hex": spot.card_accent_hex,
        "cover_key": spot.cover_key,
        "post_count": len(sorted_posts),
        "heat_score": _compute_spot_score(sorted_posts, friend_ids),
        "has_friend_post": any(p.author_id in friend_ids for p in sorted_posts),
        "top_author_name": top_author.nickname if top_author else "旅友",
        "posts": serialized_posts,
    }


def _load_full_spot_bundles(db: Session, friend_ids: set[str], category: str | None = None) -> list[dict]:
    stmt = select(Spot)
    if category and category != "全部":
        stmt = stmt.where(Spot.category == category)
    spots = db.execute(stmt).scalars().all()
    if not spots:
        return []
    spot_ids = [s.id for s in spots]
    posts = db.execute(select(Post).where(Post.spot_id.in_(spot_ids)).order_by(desc(Post.created_at))).scalars().all()
    post_ids = [p.id for p in posts]
    comments = (
        db.execute(select(PostComment).where(PostComment.post_id.in_(post_ids)).order_by(desc(PostComment.created_at))).scalars().all()
        if post_ids
        else []
    )
    user_ids = list({p.author_id for p in posts} | {c.author_id for c in comments})
    users_map = {
        u.id: u for u in db.execute(select(User).where(User.id.in_(user_ids))).scalars().all()
    } if user_ids else {}

    posts_by_spot: dict[str, list[Post]] = {}
    for p in posts:
        posts_by_spot.setdefault(p.spot_id, []).append(p)

    comments_by_post: dict[str, list[PostComment]] = {}
    for c in comments:
        comments_by_post.setdefault(c.post_id, []).append(c)

    bundles = [
        _serialize_spot_bundle(s, posts_by_spot.get(s.id, []), users_map, comments_by_post, friend_ids)
        for s in spots
        if posts_by_spot.get(s.id)
    ]
    bundles.sort(key=lambda b: b["heat_score"], reverse=True)
    return bundles


@router.get("/all", summary="获取全量地点桶与多帖数据（供移动端本地 60fps 空间 LOD 引擎预热）")
def list_all_spots(
    category: str | None = Query(default=None),
    db: Session = Depends(get_db),
):
    bundles = _load_full_spot_bundles(db, friend_ids=set(), category=category)
    return {
        "total_spots": len(bundles),
        "total_posts": sum(b["post_count"] for b in bundles),
        "items": bundles,
    }


@router.get("/viewport", summary="三级缩放 LOD 视口空间查询（zoom<8.5城市聚合 / 8.5~13.5商圈聚合 / >=13.5街区小店）")
def query_viewport(
    min_lat: float = Query(default=15.0),
    max_lat: float = Query(default=55.0),
    min_lng: float = Query(default=70.0),
    max_lng: float = Query(default=140.0),
    zoom: float = Query(default=14.5),
    category: str | None = Query(default=None),
    db: Session = Depends(get_db),
):
    all_bundles = _load_full_spot_bundles(db, friend_ids=set(), category=category)
    in_view = [b for b in all_bundles if min_lat <= b["lat"] <= max_lat and min_lng <= b["lng"] <= max_lng]

    if zoom < 8.5:
        by_city: dict[str, list[dict]] = {}
        for b in in_view:
            by_city.setdefault(b["city_name"], []).append(b)
        clusters = []
        for city, group in by_city.items():
            top = max(group, key=lambda x: x["heat_score"])
            clusters.append(
                {
                    "id": f"city_{city}",
                    "level": "CITY",
                    "label": city,
                    "spot_count": len(group),
                    "post_count": sum(x["post_count"] for x in group),
                    "lat": round(sum(x["lat"] for x in group) / len(group), 5),
                    "lng": round(sum(x["lng"] for x in group) / len(group), 5),
                    "cover_key": top["cover_key"],
                    "accent_hex": top["card_accent_hex"],
                    "target_zoom": 12.2,
                }
            )
        clusters.sort(key=lambda c: c["post_count"], reverse=True)
        return {"level": "CITY", "clusters": clusters, "spots": []}

    if zoom < 13.5:
        by_dist: dict[tuple[str, str], list[dict]] = {}
        for b in in_view:
            by_dist.setdefault((b["city_name"], b["district_name"] or b["city_name"]), []).append(b)
        clusters = []
        for (city, dist), group in by_dist.items():
            top = max(group, key=lambda x: x["heat_score"])
            clusters.append(
                {
                    "id": f"dist_{city}_{dist}",
                    "level": "DISTRICT",
                    "label": dist,
                    "city_name": city,
                    "spot_count": len(group),
                    "post_count": sum(x["post_count"] for x in group),
                    "lat": round(sum(x["lat"] for x in group) / len(group), 5),
                    "lng": round(sum(x["lng"] for x in group) / len(group), 5),
                    "cover_key": top["cover_key"],
                    "bg_hex": top["card_bg_hex"],
                    "accent_hex": top["card_accent_hex"],
                    "target_zoom": 15.2,
                }
            )
        clusters.sort(key=lambda c: c["post_count"], reverse=True)
        return {"level": "DISTRICT", "clusters": clusters, "spots": []}

    return {"level": "SPOT", "clusters": [], "spots": in_view}


@router.post("/posts", summary="发布新帖（自动 40m 空间归并到已有地点桶 + 后端 DeepSeek 自动扫描提取打卡点）")
async def create_spot_post(
    body: SpotPostCreateRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    # 1. 调用后端 DeepSeek 扫描正文
    scanned = await scan_post_for_spots(body.title, body.body_text, body.lat, body.lng)
    ai_stops = scanned["spots"] if scanned.get("has_spots") else []
    ai_summary = scanned.get("summary") if ai_stops else None

    target_lat = ai_stops[0]["lat"] if ai_stops else body.lat
    target_lng = ai_stops[0]["lng"] if ai_stops else body.lng
    spot_label = body.spot_name.strip() or (ai_stops[0]["title"] if ai_stops else body.title.strip()[:10] or "街区新发现")

    # 2. Snap-to-Spot 空间归并：若距离已有地点 < 45 米或同名，自动并入同一个地点桶（实现同地多帖聚合）
    existing_spots = db.execute(select(Spot).where(Spot.city_name == body.city_name)).scalars().all()
    matched_spot: Spot | None = None
    for s in existing_spots:
        dist = haversine_meters(target_lat, target_lng, s.lat, s.lng)
        if dist <= 45 or s.short_name == spot_label or s.name == spot_label:
            matched_spot = s
            break

    if matched_spot is None:
        matched_spot = Spot(
            city_name=body.city_name,
            district_name=body.district_name or body.city_name,
            name=spot_label,
            short_name=spot_label[:8],
            category=body.style_tag,
            address_hint=f"{body.city_name} · {body.district_name}",
            lat=target_lat,
            lng=target_lng,
            geohash=encode_geohash(target_lat, target_lng),
            card_bg_hex=body.card_bg_hex,
            card_accent_hex=body.card_accent_hex,
            cover_key=(body.images[0] if body.images else "res:spot_datang"),
        )
        db.add(matched_spot)
        db.flush()

    post = Post(
        spot_id=matched_spot.id,
        author_id=user.id,
        title=body.title.strip() or spot_label,
        body_text=body.body_text.strip(),
        images_json=json.dumps(body.images[:9] or ["res:spot_datang"], ensure_ascii=False),
        style_tag=body.style_tag,
        ai_scan_summary=ai_summary,
        ai_stops_json=json.dumps(ai_stops, ensure_ascii=False),
        like_count=1,
        bookmark_count=0,
    )
    db.add(post)
    db.commit()

    friend_ids = set(
        db.execute(select(UserFollow.followee_id).where(UserFollow.follower_id == user.id)).scalars().all()
    )
    bundles = _load_full_spot_bundles(db, friend_ids=friend_ids)
    spot_bundle = next((b for b in bundles if b["id"] == matched_spot.id), None)
    return {"post_id": post.id, "spot_id": matched_spot.id, "merged_into_existing": len(spot_bundle["posts"]) > 1 if spot_bundle else False, "spot": spot_bundle}


@router.post("/posts/{post_id}/like", summary="点赞帖子（持久化写入数据库）")
def like_post(post_id: str, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    post = db.get(Post, post_id)
    if not post:
        raise HTTPException(status_code=404, detail="帖子不存在")
    post.like_count += 1
    db.commit()
    return {"post_id": post.id, "like_count": post.like_count}


@router.post("/posts/{post_id}/bookmark", summary="收藏帖子（持久化写入数据库）")
def bookmark_post(post_id: str, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    post = db.get(Post, post_id)
    if not post:
        raise HTTPException(status_code=404, detail="帖子不存在")
    post.bookmark_count += 1
    db.commit()
    return {"post_id": post.id, "bookmark_count": post.bookmark_count}


@router.post("/posts/{post_id}/comments", summary="发表帖子评论（持久化写入数据库）")
def add_post_comment(
    post_id: str,
    body: SpotPostCommentCreateRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    post = db.get(Post, post_id)
    if not post:
        raise HTTPException(status_code=404, detail="帖子不存在")
    cmt = PostComment(post_id=post.id, author_id=user.id, content=body.content.strip())
    db.add(cmt)
    db.commit()
    db.refresh(cmt)
    return {
        "id": cmt.id,
        "author_name": user.nickname,
        "content": cmt.content,
        "time_text": "刚刚",
    }
