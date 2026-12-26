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


def decompress_tencent_polyline(raw: list[float] | None) -> list[list[float]]:
    if not raw or len(raw) < 2:
        return []
    coors = list(raw)
    for i in range(2, len(coors)):
        coors[i] = coors[i - 2] + coors[i] / 1_000_000.0
    pts = [[round(coors[i], 6), round(coors[i + 1], 6)] for i in range(0, len(coors) - 1, 2)]
    if len(pts) <= 120:
        return pts
    step = max(1, len(pts) // 120)
    sampled = pts[::step]
    if sampled[-1] != pts[-1]:
        sampled.append(pts[-1])
    return sampled


async def search_tencent_pois(keyword: str, city: str = "", lat: float | None = None, lng: float | None = None) -> list[dict]:
    settings = get_settings()
    if not settings.tencent_map_web_key or not keyword.strip():
        return []
    params: dict[str, str] = {
        "keyword": keyword.strip(),
        "page_size": "12",
        "key": settings.tencent_map_web_key,
    }
    if city.strip():
        params["region"] = city.strip()
        params["region_fix"] = "0"
    if lat is not None and lng is not None:
        params["location"] = f"{lat},{lng}"
    async with httpx.AsyncClient(timeout=8.0) as client:
        resp = await client.get("https://apis.map.qq.com/ws/place/v1/suggestion", params=params)
        data = resp.json()
    if data.get("status") != 0:
        return []
    out: list[dict] = []
    for item in data.get("data") or []:
        loc = item.get("location") or {}
        p_lat = float(loc.get("lat") or 0)
        p_lng = float(loc.get("lng") or 0)
        if not item.get("title") or p_lat == 0 or p_lng == 0:
            continue
        raw_city = str(item.get("city") or city).rstrip("市省")
        dist = haversine_meters(lat, lng, p_lat, p_lng) if (lat is not None and lng is not None) else None
        out.append({
            "id": str(item.get("id") or ""),
            "title": str(item.get("title") or ""),
            "address": str(item.get("address") or ""),
            "city": raw_city,
            "district": str(item.get("district") or ""),
            "category": str(item.get("category") or ""),
            "lat": p_lat,
            "lng": p_lng,
            "distance_meters": dist,
        })
    return out


async def reverse_geocode_tencent(lat: float, lng: float) -> dict:
    settings = get_settings()
    if not settings.tencent_map_web_key:
        return {"city": "", "district": "", "address": "", "landmark": "", "lat": lat, "lng": lng}
    params = {"location": f"{lat},{lng}", "get_poi": "1", "key": settings.tencent_map_web_key}
    async with httpx.AsyncClient(timeout=8.0) as client:
        resp = await client.get("https://apis.map.qq.com/ws/geocoder/v1/", params=params)
        data = resp.json()
    if data.get("status") != 0:
        return {"city": "", "district": "", "address": "", "landmark": "", "lat": lat, "lng": lng}
    res = data.get("result") or {}
    ac = res.get("address_component") or {}
    fmt = res.get("formatted_addresses") or {}
    raw_city = str(ac.get("city") or ac.get("province") or "").rstrip("市省")
    return {
        "city": raw_city,
        "district": str(ac.get("district") or ""),
        "address": str(res.get("address") or ""),
        "landmark": str(fmt.get("recommend") or fmt.get("rough") or res.get("address") or ""),
        "lat": lat,
        "lng": lng,
    }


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

    # 优先使用腾讯位置服务 WebServiceAPI（KIMI Key）
    if settings.tencent_map_web_key:
        try:
            tx_mode = {
                "WALKING": "walking",
                "DRIVING": "driving",
                "CYCLING": "bicycling",
                "TRANSIT": "transit",
            }.get(travel_type.upper(), "driving")
            params = {
                "from": f"{origin_lat},{origin_lng}",
                "to": f"{dest_lat},{dest_lng}",
                "key": settings.tencent_map_web_key,
            }
            async with httpx.AsyncClient(timeout=8.0) as client:
                resp = await client.get(f"https://apis.map.qq.com/ws/direction/v1/{tx_mode}/", params=params)
                data = resp.json()
            if data.get("status") == 0:
                routes = (data.get("result") or {}).get("routes") or []
                if routes:
                    r0 = routes[0]
                    distance_m = int(round(float(r0.get("distance") or 0)))
                    duration_s = max(60, int(round(float(r0.get("duration") or 1) * 60)))
                    if tx_mode == "transit":
                        lines: list[str] = []
                        pts: list[list[float]] = []
                        for step in r0.get("steps") or []:
                            if step.get("mode") == "WALKING":
                                pts.extend(decompress_tencent_polyline(step.get("polyline")))
                            elif step.get("mode") == "TRANSIT":
                                step_lines = step.get("lines") or []
                                if step_lines:
                                    if step_lines[0].get("title"):
                                        lines.append(str(step_lines[0]["title"]))
                                    pts.extend(decompress_tencent_polyline(step_lines[0].get("polyline")))
                        polyline = pts
                        transit_info = " → ".join(lines) if lines else f"公共交通约 {max(1, duration_s // 60)} 分钟"
                    else:
                        polyline = decompress_tencent_polyline(r0.get("polyline"))
        except Exception:
            distance_m = 0

    # 兜底：高精度 Haversine + 道路绕行系数估算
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
