from __future__ import annotations

from fastapi import APIRouter, Query

from app.services.route_service import reverse_geocode_tencent, search_tencent_pois

router = APIRouter(prefix="/api/v1/lbs", tags=["腾讯位置服务 LBS"])


@router.get("/search", summary="调用腾讯位置服务 WebServiceAPI 搜索全国真实 POI")
async def lbs_search(
    keyword: str = Query(..., min_length=1, max_length=64),
    city: str = Query(default="", max_length=32),
    lat: float | None = Query(default=None),
    lng: float | None = Query(default=None),
):
    items = await search_tencent_pois(keyword=keyword, city=city, lat=lat, lng=lng)
    return {"ok": True, "count": len(items), "items": items}


@router.get("/reverse-geocode", summary="经纬度逆地理编码，识别当前城市与商圈地标")
async def lbs_reverse_geocode(lat: float = Query(...), lng: float = Query(...)):
    res = await reverse_geocode_tencent(lat=lat, lng=lng)
    return {"ok": True, **res}
