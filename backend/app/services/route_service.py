from __future__ import annotations

import json
import math
from datetime import datetime, timedelta, timezone

import httpx
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.core.config import get_settings
from app.models.entities import RouteCache

CACHE_TTL_DAYS = 7


def haversine_meters(lat1: float, lng1: float, lat2: float, lng2: float) -> int:
    r = 6_371_000.0
    d_lat = math.radians(lat2 - lat1)
    d_lng = math.radians(lng2 - lng1)
    a = (
        math.sin(d_lat / 2) ** 2
        + math.cos(math.radians(lat1)) * math.cos(math.radians(lat2)) * math.sin(d_lng / 2) ** 2
    )
    return int(round(2 * r * math.atan2(math.sqrt(a), math.sqrt(max(0.0, 1.0 - a)))))


async def compute_or_get_route(
    db: Session,
    origin_poi_id: str,
    origin_lat: float,
    origin_lng: float,
    dest_poi_id: str,
    dest_lat: float,
    dest_lng: float,
    travel_type: str = "DRIVING",
) -> dict:
    stmt = select(RouteCache).where(
        RouteCache.origin_poi_id == origin_poi_id,
        RouteCache.dest_poi_id == dest_poi_id,
        RouteCache.travel_type == travel_type,
    )
    cached = db.execute(stmt).scalar_one_or_none()
    now = datetime.now(timezone.utc)
    if cached is not None:
        updated = cached.updated_at
        if updated.tzinfo is None:
            updated = updated.replace(tzinfo=timezone.utc)
        if now - updated < timedelta(days=CACHE_TTL_DAYS):
            return {
                "origin_poi_id": cached.origin_poi_id,
                "dest_poi_id": cached.dest_poi_id,
                "travel_type": cached.travel_type,
                "distance_meters": cached.distance_meters,
                "duration_seconds": cached.duration_seconds,
                "duration_minutes": max(1, round(cached.duration_seconds / 60)),
                "public_transit_info": cached.public_transit_info,
                "polyline": json.loads(cached.polyline_json or "[]"),
                "from_cache": True,
            }

    settings = get_settings()
    distance_m = 0
    duration_s = 0
    transit_info = ""
    polyline: list[list[float]] = []

    # 如配置了高德 Web Key，优先请求高德真实算路
    if settings.amap_web_key:
        try:
            endpoint = {
                "WALKING": "https://restapi.amap.com/v3/direction/walking",
                "DRIVING": "https://restapi.amap.com/v3/direction/driving",
                "CYCLING": "https://restapi.amap.com/v4/direction/bicycling",
                "TRANSIT": "https://restapi.amap.com/v3/direction/transit/integrated",
            }.get(travel_type, "https://restapi.amap.com/v3/direction/driving")
            params = {
                "key": settings.amap_web_key,
                "origin": f"{origin_lng},{origin_lat}",
                "destination": f"{dest_lng},{dest_lat}",
            }
            async with httpx.AsyncClient(timeout=8.0) as client:
                resp = await client.get(endpoint, params=params)
                data = resp.json()
                route = data.get("route") or data.get("data") or {}
                paths = route.get("paths") or route.get("transits") or []
                if paths:
                    first = paths[0]
                    distance_m = int(float(first.get("distance", 0)))
                    duration_s = int(float(first.get("duration", 0)))
                    polyline = [[origin_lat, origin_lng], [dest_lat, dest_lng]]
        except Exception:
            distance_m = 0

    # 未配置 Key 或高德无返回时，使用高精度 Haversine + 道路系数估算并生成平滑插值折线
    if distance_m <= 0:
        straight = max(250, haversine_meters(origin_lat, origin_lng, dest_lat, dest_lng))
        road_factor = {"WALKING": 1.18, "CYCLING": 1.22, "DRIVING": 1.32, "TRANSIT": 1.4}.get(travel_type, 1.3)
        speed_mps = {"WALKING": 1.35, "CYCLING": 4.2, "DRIVING": 9.5, "TRANSIT": 7.0}.get(travel_type, 8.5)
        distance_m = int(round(straight * road_factor))
        duration_s = max(120, int(round(distance_m / speed_mps)))
        mid_lat = (origin_lat + dest_lat) / 2.0 + 0.0012
        mid_lng = (origin_lng + dest_lng) / 2.0
        polyline = [[origin_lat, origin_lng], [round(mid_lat, 6), round(mid_lng, 6)], [dest_lat, dest_lng]]
        if travel_type == "TRANSIT":
            transit_info = f"建议公共交通直达，预计 {max(5, round(duration_s / 60))} 分钟"

    polyline_str = json.dumps(polyline, ensure_ascii=False)
    if cached is None:
        cached = RouteCache(
            origin_poi_id=origin_poi_id,
            dest_poi_id=dest_poi_id,
            travel_type=travel_type,
            distance_meters=distance_m,
            duration_seconds=duration_s,
            public_transit_info=transit_info,
            polyline_json=polyline_str,
            updated_at=now,
        )
        db.add(cached)
    else:
        cached.distance_meters = distance_m
        cached.duration_seconds = duration_s
        cached.public_transit_info = transit_info
        cached.polyline_json = polyline_str
        cached.updated_at = now
    db.commit()

    return {
        "origin_poi_id": origin_poi_id,
        "dest_poi_id": dest_poi_id,
        "travel_type": travel_type,
        "distance_meters": distance_m,
        "duration_seconds": duration_s,
        "duration_minutes": max(1, round(duration_s / 60)),
        "public_transit_info": transit_info,
        "polyline": polyline,
        "from_cache": False,
    }
