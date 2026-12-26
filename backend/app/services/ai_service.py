from __future__ import annotations

import asyncio
import json
import re
from typing import AsyncGenerator

import httpx

from app.core.config import get_settings
from app.services.planner_service import audit_plan
from app.services.route_service import haversine_meters

KNOWN_POIS = [
    {"city": "西安", "poi_id": "poi_xa_dayanta", "name": "大雁塔北广场", "event_type": "PLAY", "lat": 34.2224, "lng": 108.9642, "highlight": "傍晚蓝调时刻看音乐喷泉与古塔剪影"},
    {"city": "西安", "poi_id": "poi_xa_datang", "name": "大唐不夜城步行街", "event_type": "WALKING", "lat": 34.2122, "lng": 108.9642, "highlight": "唐风诗词灯廊与盛唐密盒互动演出"},
    {"city": "西安", "poi_id": "poi_xa_changan12", "name": "长安十二时辰主题街区", "event_type": "PLAY", "lat": 34.2156, "lng": 108.9698, "highlight": "沉浸式唐风市井街区与国风演艺"},
    {"city": "西安", "poi_id": "poi_xa_roujiamo", "name": "翠华路老米家腊汁肉夹馍", "event_type": "RESTAURANT", "lat": 34.2116, "lng": 108.9574, "highlight": "本地人排队 20 年的酥皮肉夹馍"},
    {"city": "大理", "poi_id": "poi_dali_sbay", "name": "磻溪村 S 弯生态廊道", "event_type": "BICYCLE", "lat": 25.7640, "lng": 100.1725, "highlight": "下午 5 点光线最柔，骑小电驴追日落绝美"},
    {"city": "大理", "poi_id": "poi_dali_xizhou", "name": "喜洲古镇 · 稻田咖啡", "event_type": "PLAY", "lat": 25.8535, "lng": 100.1301, "highlight": "金黄麦浪配苍山背景，必吃现烤破酥粑粑"},
    {"city": "大理", "poi_id": "poi_dali_shuanglang", "name": "双廊古镇太阳宫", "event_type": "RESTAURANT", "lat": 25.9102, "lng": 100.1945, "highlight": "洱海东北岸看苍山十九峰倒影"},
    {"city": "大理", "poi_id": "poi_dali_shaxi", "name": "沙溪古镇先锋书局", "event_type": "PLAY", "lat": 26.3182, "lng": 99.8490, "highlight": "茶马古道古戏台与粮仓改造的宝藏书店"},
    {"city": "厦门", "poi_id": "poi_xm_shapowei", "name": "沙坡尾艺术西区", "event_type": "WALKING", "lat": 24.4388, "lng": 118.0865, "highlight": "复古避风坞 + 双子塔机位 + 独立咖啡店"},
    {"city": "厦门", "poi_id": "poi_xm_huangcuo", "name": "黄厝海滩孤独的树", "event_type": "PLAY", "lat": 24.4420, "lng": 118.1592, "highlight": "17:15 橘子海日落最佳打卡点"},
    {"city": "厦门", "poi_id": "poi_xm_gulangyu", "name": "鼓浪屿日光岩与最美转角", "event_type": "SHIP", "lat": 24.4472, "lng": 118.0675, "highlight": "乘轮渡登岛漫步万国老别墅"},
    {"city": "厦门", "poi_id": "poi_xm_bashi", "name": "八市海鲜与沙茶面老街", "event_type": "RESTAURANT", "lat": 24.4561, "lng": 118.0744, "highlight": "阿杰五香、手撕鸡、沙茶面一站吃齐"},
    {"city": "成都", "poi_id": "poi_cd_panda", "name": "成都大熊猫繁育研究基地", "event_type": "PLAY", "lat": 30.7330, "lng": 104.1450, "highlight": "早起 7:45 南门进直奔 6 号别墅看花花"},
    {"city": "成都", "poi_id": "poi_cd_yulin", "name": "玉林西路独立小店街区", "event_type": "WALKING", "lat": 30.6312, "lng": 104.0588, "highlight": "松弛感老社区 + 复古插画与精酿小酒馆"},
    {"city": "成都", "poi_id": "poi_cd_jianshe", "name": "建设路美食夜市", "event_type": "RESTAURANT", "lat": 30.6742, "lng": 104.1021, "highlight": "烤苕皮、蛋烘糕、冰粉全安排"},
    {"city": "京都", "poi_id": "poi_kyoto_kiyomizu", "name": "清水寺 & 二三年坂", "event_type": "PLAY", "lat": 34.9949, "lng": 135.7850, "highlight": "清晨 8 点避开人潮拍古街"},
    {"city": "京都", "poi_id": "poi_kyoto_kamogawa", "name": "鸭川傍晚野餐吹风", "event_type": "WALKING", "lat": 35.0088, "lng": 135.7712, "highlight": "买便利店饭团坐河边看落日跳乌龟"},
    {"city": "京都", "poi_id": "poi_kyoto_arashiyama", "name": "岚山嵯峨野小火车", "event_type": "TRAIN", "lat": 35.0185, "lng": 135.6812, "highlight": "5 号露天富贵号车厢穿过枫叶峡谷"},
    {"city": "阿勒泰", "poi_id": "poi_altay_hemu", "name": "禾木村白桦林小木屋", "event_type": "CUSTOM_HOTEL", "lat": 48.5750, "lng": 87.4410, "highlight": "哈登观景台看晨雾与夜晚银河"},
    {"city": "阿勒泰", "poi_id": "poi_altay_kanas", "name": "喀纳斯三湾木栈道徒步", "event_type": "WALKING", "lat": 48.6631, "lng": 87.0320, "highlight": "神仙湾→月亮湾→卧龙湾 4km 仙境徒步"},
]

CITY_COORDS = {
    "西安": (34.2148, 108.9658),
    "大理": (25.7145, 100.1932),
    "厦门": (24.4420, 118.1100),
    "成都": (30.6586, 104.0648),
    "京都": (35.0116, 135.7681),
    "阿勒泰": (48.5750, 87.4410),
    "万宁": (18.6221, 110.2035),
    "三亚": (18.2528, 109.5119),
    "重庆": (29.5630, 106.5516),
    "上海": (31.2304, 121.4737),
    "北京": (39.9042, 116.4074),
    "杭州": (30.2741, 120.1551),
    "青岛": (36.0671, 120.3826),
    "广州": (23.1291, 113.2644),
    "深圳": (22.5431, 114.0579),
    "南京": (32.0603, 118.7969),
    "苏州": (31.2990, 120.5853),
    "长沙": (28.2282, 112.9388),
    "哈尔滨": (45.8038, 126.5350),
    "丽江": (26.8721, 100.2330),
    "拉萨": (29.6500, 91.1000),
}

VALID_EVENT_TYPES = {
    "PLAY", "RESTAURANT", "HOTEL", "CUSTOM_HOTEL", "PLAIN", "TRAIN",
    "BUS", "SHIP", "AUTOMOBILE", "BICYCLE", "WALKING", "TRANSPORT_OTHER",
    "LOCATION_OTHER", "CUSTOM", "UNKNOWN",
}


def _sse_pack(event: str, data: dict) -> str:
    return f"event: {event}\ndata: {json.dumps(data, ensure_ascii=False)}\n\n"


def _detect_city(text: str) -> str | None:
    for c in CITY_COORDS:
        if c in text:
            return c
    return None


async def _call_deepseek_json(system_prompt: str, user_prompt: str, timeout: float = 20.0) -> dict | None:
    """在后端安全调用 DeepSeek JSON 模式（API Key 仅存于后端 .env，绝不暴露给前端）"""
    settings = get_settings()
    if not settings.llm_api_key:
        return None
    url = settings.llm_base_url.rstrip("/") + "/chat/completions"
    headers = {
        "Authorization": f"Bearer {settings.llm_api_key}",
        "Content-Type": "application/json",
    }
    body = {
        "model": settings.llm_model,
        "temperature": 0.3,
        "response_format": {"type": "json_object"},
        "messages": [
            {"role": "system", "content": system_prompt},
            {"role": "user", "content": user_prompt},
        ],
    }
    try:
        async with httpx.AsyncClient(timeout=timeout) as client:
            resp = await client.post(url, headers=headers, json=body)
            if resp.status_code != 200:
                return None
            content = resp.json()["choices"][0]["message"]["content"]
            return json.loads(content)
    except Exception:
        return None


async def _extract_structured_trip_from_reply(prompt: str, reply_text: str) -> dict | None:
    """从 DeepSeek 的自然语言路线回答中抽取结构化 POI 卡片与可保存行程草案"""
    system = (
        "你是旅行数据结构化抽取助手。判断用户问题和助手回复是否包含具体的目的地景点/小店/美食路线。"
        "如果包含，返回严格 JSON："
        '{"has_plan": true, "city": "城市名", "days_count": 2, "title": "简洁行程标题", '
        '"pois": [{"day_index": 1, "name": "具体地点/店名", "event_type": "PLAY|RESTAURANT|WALKING|HOTEL|BICYCLE", '
        '"start_time": "10:00", "highlight": "15字以内亮点", "lat": 30.25, "lng": 120.15}]}。'
        "pois 最多 5 个，给出该地点较准确的经纬度。如果只是闲聊、预算/清单问答或不含具体地点，返回 {\"has_plan\": false}。"
    )
    data = await _call_deepseek_json(system, f"用户提问：{prompt}\n\nAI 回复：{reply_text[:2000]}", timeout=15.0)
    if not data or not data.get("has_plan"):
        return None
    raw_pois = data.get("pois") or []
    if not isinstance(raw_pois, list) or not raw_pois:
        return None

    city = str(data.get("city") or _detect_city(prompt + reply_text) or "探索目的地").strip()
    base_lat, base_lng = CITY_COORDS.get(city, (34.2148, 108.9658))
    clean_pois = []
    for idx, p in enumerate(raw_pois[:5]):
        name = str(p.get("name") or "").strip()
        if not name:
            continue
        etype = str(p.get("event_type") or "PLAY").upper()
        if etype not in VALID_EVENT_TYPES:
            etype = "PLAY"
        try:
            lat = float(p.get("lat"))
            lng = float(p.get("lng"))
            if not (-90 <= lat <= 90 and -180 <= lng <= 180) or (lat == 0.0 and lng == 0.0):
                raise ValueError()
        except Exception:
            lat = base_lat + idx * 0.008
            lng = base_lng + idx * 0.008
        clean_pois.append(
            {
                "poi_id": f"ai_{abs(hash(city + name)) % 1000000}",
                "day_index": max(1, min(14, int(p.get("day_index") or (1 + idx // 2)))),
                "name": name,
                "event_type": etype,
                "lat": round(lat, 5),
                "lng": round(lng, 5),
                "start_time": str(p.get("start_time") or f"{10 + (idx % 2) * 4:02d}:00"),
                "highlight": str(p.get("highlight") or "AI 推荐打卡点")[:40],
            }
        )
    if not clean_pois:
        return None
    return {
        "city": city,
        "title": str(data.get("title") or f"{city} · AI 定制路线")[:32],
        "days_count": max(1, min(14, int(data.get("days_count") or max(p["day_index"] for p in clean_pois)))),
        "pois": clean_pois,
    }


async def stream_ai_travel_response(
    prompt: str,
    message_id: str,
    on_finished_cards: list[dict],
) -> AsyncGenerator[str, None]:
    """
    输出符合前端多卡片协议的 SSE 流：
    thinking -> text_delta* -> (可选 poi_list_card & journey_plan_card) -> done
    后端使用 DeepSeek API 真实流式生成，API Key 仅在后端使用，前端完全不可见。
    """
    settings = get_settings()
    detected_city = _detect_city(prompt)

    thinking_text = (
        f"正在结合「{detected_city}」片区距离与游玩节奏为你规划顺路方案…"
        if detected_city
        else "正在分析你的出行需求并整理实用建议…"
    )
    yield _sse_pack("thinking", {"summary": thinking_text})
    on_finished_cards.append({"type": "thinking", "summary": thinking_text})

    full_markdown = ""
    used_real_llm = False
    if settings.llm_api_key:
        url = settings.llm_base_url.rstrip("/") + "/chat/completions"
        headers = {"Authorization": f"Bearer {settings.llm_api_key}", "Content-Type": "application/json"}
        body = {
            "model": settings.llm_model,
            "stream": True,
            "temperature": 0.7,
            "messages": [
                {
                    "role": "system",
                    "content": (
                        "你是 WanderPop 的 AI 旅行搭子，擅长规划顺路不累的城市微度假、宝藏小店、地道美食与多人出行攻略。"
                        "请用自然、简洁、有温度的中文回复，重点清晰、分段易读，不要使用过多冗长客套话。"
                    ),
                },
                {"role": "user", "content": prompt},
            ],
        }
        try:
            async with httpx.AsyncClient(timeout=45.0) as client:
                async with client.stream("POST", url, headers=headers, json=body) as resp:
                    if resp.status_code == 200:
                        used_real_llm = True
                        async for line in resp.aiter_lines():
                            if not line.startswith("data:"):
                                continue
                            payload = line[5:].strip()
                            if payload == "[DONE]":
                                break
                            try:
                                chunk = json.loads(payload)
                                delta = chunk["choices"][0]["delta"].get("content")
                                if delta:
                                    full_markdown += delta
                                    yield _sse_pack("text_delta", {"delta": delta})
                            except Exception:
                                continue
        except Exception:
            used_real_llm = False

    if not used_real_llm or not full_markdown.strip():
        city = detected_city or "大理"
        matched_pois = [p for p in KNOWN_POIS if p["city"] == city] or KNOWN_POIS[:3]
        lines = [f"为你定制了 **{city} 顺路慢游方案**（已按地理片区聚类，减少折返）："]
        for idx, p in enumerate(matched_pois, start=1):
            day_no = 1 if idx <= 2 else 2
            lines.append(f"- **Day {day_no}**：{p['name']} — {p['highlight']}")
        full_markdown = "\n".join(lines)
        for i in range(0, len(full_markdown), 12):
            piece = full_markdown[i : i + 12]
            yield _sse_pack("text_delta", {"delta": piece})
            await asyncio.sleep(0.015)

    on_finished_cards.append({"type": "markdown", "text": full_markdown})

    # 基于真实回答抽取结构化地点卡片与可保存行程草案
    structured = None
    if used_real_llm:
        structured = await _extract_structured_trip_from_reply(prompt, full_markdown)
    elif detected_city:
        fallback_pois = [p for p in KNOWN_POIS if p["city"] == detected_city]
        if fallback_pois:
            structured = {
                "city": detected_city,
                "title": f"{detected_city} · AI 定制路线",
                "days_count": max(1, (len(fallback_pois) + 1) // 2),
                "pois": [
                    {
                        **p,
                        "day_index": 1 + idx // 2,
                        "start_time": f"{10 + (idx % 2) * 4:02d}:00",
                    }
                    for idx, p in enumerate(fallback_pois)
                ],
            }

    if structured and structured["pois"]:
        pois = structured["pois"]
        poi_card = {"type": "poi_list", "message_id": message_id, "city": structured["city"], "pois": pois}
        yield _sse_pack("poi_list_card", poi_card)
        on_finished_cards.append(poi_card)

        plan_card = {
            "type": "journey_plan",
            "title": structured["title"],
            "city": structured["city"],
            "days_count": structured["days_count"],
            "style_tag": "自由探索",
            "stops": [
                {
                    "day_index": p["day_index"],
                    "title": p["name"],
                    "event_type": p["event_type"],
                    "poi_id": p["poi_id"],
                    "lat": p["lat"],
                    "lng": p["lng"],
                    "start_time": p["start_time"],
                    "note": p["highlight"],
                }
                for p in pois
            ],
        }
        yield _sse_pack("journey_plan_card", plan_card)
        on_finished_cards.append(plan_card)

    yield _sse_pack("done", {"message_id": message_id, "card_count": len(on_finished_cards)})


async def parse_travel_note(raw_text_or_url: str) -> dict:
    """
    游记文本/链接解析转行程 POI：
    优先使用后端 DeepSeek JSON 模式精准抽取地点、天数与时间；若网络异常则平滑降级本地规则。
    """
    text = raw_text_or_url.strip()
    url_match = re.search(r"https?://\S+", text)
    fetched_snippet = ""
    if url_match:
        try:
            async with httpx.AsyncClient(timeout=6.0, follow_redirects=True) as client:
                r = await client.get(url_match.group(0), headers={"User-Agent": "WanderPopBot/1.0"})
                if r.status_code == 200:
                    clean = re.sub(r"<[^>]+>", " ", r.text)
                    clean = re.sub(r"\s+", " ", clean)
                    fetched_snippet = clean[:1500]
        except Exception:
            fetched_snippet = ""

    combined = f"{text}\n{fetched_snippet}".strip()

    # 优先用真实 DeepSeek 提取结构化行程
    system = (
        "你是旅行游记解析专家。从用户粘贴的游记正文或攻略中提取所有具体景点、餐厅、咖啡馆、街区，按游玩顺序排入天数。"
        "严格返回 JSON："
        '{"detected_city": "城市名", "suggested_title": "攻略解析 · 简洁路线名", "suggested_days": 2, '
        '"extracted_pois": [{"day_index": 1, "title": "地点名", "event_type": "PLAY|RESTAURANT|WALKING|HOTEL|BICYCLE", '
        '"lat": 34.21, "lng": 108.96, "start_time": "10:00", "note": "简短亮点"}]}'
    )
    llm_res = await _call_deepseek_json(system, combined[:3000], timeout=20.0)
    if llm_res and isinstance(llm_res.get("extracted_pois"), list) and llm_res["extracted_pois"]:
        city = str(llm_res.get("detected_city") or _detect_city(combined) or "探索目的地")
        base_lat, base_lng = CITY_COORDS.get(city, (34.2148, 108.9658))
        out_pois = []
        for idx, p in enumerate(llm_res["extracted_pois"][:8]):
            title = str(p.get("title") or "").strip()
            if not title:
                continue
            etype = str(p.get("event_type") or "PLAY").upper()
            if etype not in VALID_EVENT_TYPES:
                etype = "PLAY"
            try:
                lat = float(p.get("lat"))
                lng = float(p.get("lng"))
                if not (-90 <= lat <= 90 and -180 <= lng <= 180) or (lat == 0.0 and lng == 0.0):
                    raise ValueError()
            except Exception:
                lat = base_lat + idx * 0.008
                lng = base_lng + idx * 0.008
            out_pois.append(
                {
                    "day_index": max(1, min(14, int(p.get("day_index") or (1 + idx // 2)))),
                    "poi_id": f"poi_ds_{idx}_{abs(hash(title)) % 100000}",
                    "title": title,
                    "event_type": etype,
                    "lat": round(lat, 5),
                    "lng": round(lng, 5),
                    "start_time": str(p.get("start_time") or f"{10 + (idx % 2) * 4:02d}:00"),
                    "note": str(p.get("note") or "AI 从游记中提取")[:45],
                }
            )
        if out_pois:
            days_map: dict[int, list[dict]] = {}
            for p in out_pois:
                days_map.setdefault(p["day_index"], []).append(
                    {
                        "name": p["title"],
                        "city": city,
                        "lat": p["lat"],
                        "lng": p["lng"],
                        "start_time": p["start_time"],
                    }
                )
            days_plan = [{"day": d, "stops": st} for d, st in sorted(days_map.items())]
            return {
                "detected_city": city,
                "suggested_title": str(llm_res.get("suggested_title") or f"攻略解析 · {city}精华路线")[:32],
                "suggested_days": max(1, min(14, int(llm_res.get("suggested_days") or max(p["day_index"] for p in out_pois)))),
                "extracted_pois": out_pois,
                "audit": audit_plan(days_plan),
            }

    # 降级本地规则抽取
    city = _detect_city(combined) or "大理"
    extracted = []
    for p in KNOWN_POIS:
        keyword = p["name"].split("·")[0].split(" ")[0][:2]
        if keyword in combined or p["name"] in combined:
            extracted.append(p)

    if not extracted:
        candidates = re.findall(r"[\u4e00-\u9fa5]{2,8}(?:古镇|海滩|沙滩|公园|博物馆|寺|山|湖|街|夜市|广场|书店|咖啡)", combined)
        seen: set[str] = set()
        base_lat, base_lng = CITY_COORDS.get(city, (34.2148, 108.9658))
        for idx, name in enumerate(candidates):
            if name in seen:
                continue
            seen.add(name)
            extracted.append(
                {
                    "city": city,
                    "poi_id": f"poi_parsed_{idx}_{abs(hash(name)) % 100000}",
                    "name": name,
                    "event_type": "RESTAURANT" if any(k in name for k in ("夜市", "咖啡", "街")) else "PLAY",
                    "lat": base_lat + idx * 0.008,
                    "lng": base_lng + idx * 0.008,
                    "highlight": "从粘贴游记自动识别",
                }
            )

    if not extracted:
        extracted = [p for p in KNOWN_POIS if p["city"] == city][:3] or KNOWN_POIS[:3]

    out_fallback = [
        {
            "day_index": 1 + idx // 2,
            "poi_id": p["poi_id"],
            "title": p["name"],
            "event_type": p["event_type"],
            "lat": p["lat"],
            "lng": p["lng"],
            "start_time": f"{10 + (idx % 2) * 4:02d}:00",
            "note": p["highlight"],
        }
        for idx, p in enumerate(extracted)
    ]
    days_map: dict[int, list[dict]] = {}
    for p in out_fallback:
        days_map.setdefault(p["day_index"], []).append(
            {"name": p["title"], "city": city, "lat": p["lat"], "lng": p["lng"], "start_time": p["start_time"]}
        )
    return {
        "detected_city": city,
        "suggested_title": f"攻略解析 · {city}精华路线",
        "suggested_days": max(1, (len(extracted) + 1) // 2),
        "extracted_pois": out_fallback,
        "audit": audit_plan([{"day": d, "stops": st} for d, st in sorted(days_map.items())]),
    }


async def generate_pet_visit_card(
    my_nickname: str,
    my_pet: str,
    target_nickname: str,
    target_pet: str,
    intent: str = "交换私藏去处",
    city: str = "西安",
    featured_place: str = "曲江隐世咖啡",
) -> dict:
    """M6.3 使用后端 DeepSeek 生成真实双宠串门破冰卡片（支持无 Key 时的确定性降级）。"""
    system = (
        "你是 WanderPop 的 AI 宠物社交串门导演，请编写一段两只宠物自然破冰的 JSON 卡片："
        '{"match_score": 92, "tags": ["标签1", "标签2", "标签3"], '
        '"pet_opening": "我方宠物开场白", "target_reply": "对方宠物回复", "topic": "共同话题标题"}'
    )
    user_msg = (
        f"意图：{intent}；我方：{my_nickname}（宠物{my_pet}）；"
        f"对方：{target_nickname}（宠物{target_pet}，常驻{city}，私藏去处{featured_place}）。"
    )
    llm_res = await _call_deepseek_json(system, user_msg, timeout=18.0)
    if llm_res and llm_res.get("pet_opening") and llm_res.get("target_reply"):
        score = max(78, min(99, int(llm_res.get("match_score") or 91)))
        return {
            "source": "deepseek",
            "match_score": score,
            "match_badge": f"契合度 {score}%",
            "tags": [str(x) for x in (llm_res.get("tags") or [intent, city])[:3]],
            "pet_opening": str(llm_res["pet_opening"]),
            "target_reply": str(llm_res["target_reply"]),
            "topic": str(llm_res.get("topic") or intent)[:20],
            "spot_place": featured_place,
        }
    return {
        "source": "fallback",
        "match_score": 91,
        "match_badge": "契合度 91%",
        "tags": [intent[:6], city, "慢游同频"],
        "pet_opening": f"嗨 {target_pet}！我家{my_nickname}今天想「{intent}」，听说你们很懂{city}的小众好去处～",
        "target_reply": f"太巧啦！我家{target_nickname}最近超爱去{featured_place}，氛围超松弛，要不要聊聊？",
        "topic": f"一起探访{featured_place}"[:20],
        "spot_place": featured_place,
    }


async def extract_memories_from_memos(memos: list[str], existing_memories: list[str] | None = None) -> dict:
    """M6.4 从用户碎碎念中调用 DeepSeek 提炼长期有效的旅行偏好记忆。"""
    existing = existing_memories or []
    clean_memos = [m.strip() for m in memos if m and m.strip()]
    if not clean_memos:
        return {"source": "empty", "memories": [], "summary": "暂无新碎碎念可提炼"}

    system = (
        "你是旅行偏好提炼助手。阅读用户碎碎念，提炼 1-3 条简短长期偏好（每条 8-16 字），勿与已有记忆重复。"
        '严格返回 JSON：{"memories": ["偏好1", "偏好2"], "summary": "一句温暖总结"}'
    )
    user_msg = f"已有记忆：{'；'.join(existing) or '无'}\n近期碎碎念：\n" + "\n".join(f"- {m}" for m in clean_memos[:10])
    llm_res = await _call_deepseek_json(system, user_msg, timeout=18.0)
    if llm_res and isinstance(llm_res.get("memories"), list):
        fresh = [str(x).strip() for x in llm_res["memories"] if str(x).strip()][:3]
        return {
            "source": "deepseek",
            "memories": fresh,
            "summary": str(llm_res.get("summary") or f"已提炼 {len(fresh)} 条偏好记忆"),
        }
    fallback = []
    joined = " ".join(clean_memos)
    if "海" in joined or "日落" in joined:
        fallback.append("偏爱傍晚去海边看日落拍照")
    if "咖啡" in joined or "雨" in joined:
        fallback.append("雨天喜欢躲进安静的咖啡馆听雨")
    if not fallback:
        fallback.append(clean_memos[0][:16])
    return {"source": "fallback", "memories": fallback[:3], "summary": f"已为你提炼 {len(fallback)} 条旅行偏好"}


async def scan_post_for_spots(title: str, body_text: str, fallback_lat: float, fallback_lng: float) -> dict:
    """
    发帖后自动 AI 扫描：使用后端 DeepSeek 判断帖子是否包含具体店铺/景点/位置信息。
    - 有具体打卡点：返回 has_spots=True 及提取出的打卡推荐列表；
    - 纯心情/随手拍文字：返回 has_spots=False, spots=[]，前端只干净展示原文。
    """
    system = (
        "你是旅行社区帖子内容扫描助手。判断用户的帖子标题和正文是否包含具体的现实地点、景点、店铺、咖啡馆、餐馆或街道名称。"
        "如果包含，提取最多 3 个最核心的打卡点，返回严格 JSON："
        '{"has_spots": true, "summary": "AI 已从正文中识别出 N 处打卡推荐", '
        '"spots": [{"title": "具体店名或景点名", "event_type": "PLAY|RESTAURANT|WALKING|HOTEL|BICYCLE", '
        '"start_time": "推荐时段如18:30", "note": "一句话亮点", "lat": 34.215, "lng": 108.965}]}。'
        "如果帖子只是纯心情、感悟、天气随笔或不含明确可去打卡的具体地名/店名，务必返回："
        '{"has_spots": false, "summary": null, "spots": []}。'
    )
    user_msg = f"标题：{title}\n正文：{body_text}"
    llm_res = await _call_deepseek_json(system, user_msg, timeout=18.0)
    if llm_res is not None:
        if not llm_res.get("has_spots"):
            return {"has_spots": False, "summary": None, "spots": []}
        raw = llm_res.get("spots") or []
        spots = []
        for idx, s in enumerate(raw[:3]):
            name = str(s.get("title") or "").strip()
            if not name:
                continue
            etype = str(s.get("event_type") or "PLAY").upper()
            if etype not in VALID_EVENT_TYPES:
                etype = "PLAY"
            try:
                lat = float(s.get("lat"))
                lng = float(s.get("lng"))
                if not (-90 <= lat <= 90 and -180 <= lng <= 180) or (lat == 0.0 and lng == 0.0):
                    raise ValueError()
            except Exception:
                lat = fallback_lat + idx * 0.002
                lng = fallback_lng + idx * 0.002
            spots.append(
                {
                    "day_index": 1,
                    "title": name,
                    "event_type": etype,
                    "lat": round(lat, 5),
                    "lng": round(lng, 5),
                    "start_time": str(s.get("start_time") or "16:30"),
                    "note": str(s.get("note") or "AI 从正文提取的打卡点")[:40],
                }
            )
        if spots:
            return {
                "has_spots": True,
                "summary": str(llm_res.get("summary") or f"AI 已从正文中识别出 {len(spots)} 处打卡推荐"),
                "spots": spots,
            }
        return {"has_spots": False, "summary": None, "spots": []}

    # 网络不可达时降级规则
    return {"has_spots": False, "summary": None, "spots": []}


def cluster_photos_to_diary_drafts(
    photos: list[dict],
    home_lat: float,
    home_lng: float,
    min_distance_from_home_km: float = 50.0,
    split_gap_hours: float = 48.0,
) -> list[dict]:
    away_photos = []
    for p in photos:
        dist_km = haversine_meters(home_lat, home_lng, p["lat"], p["lng"]) / 1000.0
        if dist_km >= min_distance_from_home_km:
            away_photos.append({**p, "distance_from_home_km": round(dist_km, 1)})

    if not away_photos:
        return []

    away_photos.sort(key=lambda x: x["taken_at"])
    gap_sec = split_gap_hours * 3600
    clusters: list[list[dict]] = [[away_photos[0]]]
    for item in away_photos[1:]:
        if item["taken_at"] - clusters[-1][-1]["taken_at"] > gap_sec:
            clusters.append([item])
        else:
            clusters[-1].append(item)

    drafts = []
    for idx, group in enumerate(clusters, start=1):
        city = next((g["city_hint"] for g in group if g.get("city_hint")), f"神秘目的地 #{idx}")
        avg_lat = sum(g["lat"] for g in group) / len(group)
        avg_lng = sum(g["lng"] for g in group) / len(group)
        span_days = max(1, int((group[-1]["taken_at"] - group[0]["taken_at"]) // 86400) + 1)
        drafts.append(
            {
                "draft_index": idx,
                "suggested_title": f"{city} · {span_days} 天旅行回忆",
                "city_name": city,
                "photo_count": len(group),
                "days_span": span_days,
                "center_lat": round(avg_lat, 5),
                "center_lng": round(avg_lng, 5),
                "start_timestamp": group[0]["taken_at"],
                "end_timestamp": group[-1]["taken_at"],
                "photos": group,
            }
        )
    return drafts
