from __future__ import annotations

import copy
import math
import time
from dataclasses import dataclass, field
from datetime import datetime, timedelta
from typing import Any

from ortools.sat.python import cp_model

WEEKDAY_LABELS = ["周一", "周二", "周三", "周四", "周五", "周六", "周日"]


@dataclass
class PoiSpec:
    name: str
    city: str
    lat: float
    lng: float
    open_min: int = 540
    close_min: int = 1320
    best_start_min: int = 600
    duration_min: int = 90
    is_indoor: bool = False
    is_meal: bool = False
    closed_weekdays: tuple[int, ...] = ()
    intensity: int = 1
    queue_min: int = 10
    cover_key: str = "art_xian"
    tip: str = ""
    address: str = ""
    weight: int = 1000
    orig_start_min: int | None = None
    orig_end_min: int | None = None


# 内置 24 处 POI 约束知识库（与 Supabase public.poi_knowledge 保持同源）
POI_KNOWLEDGE: list[PoiSpec] = [
    PoiSpec("大雁塔北广场", "西安", 34.2240, 108.9650, 0, 1440, 1080, 60, False, False, (), 1, 5, "art_xian", "18:40 蓝调时刻与音乐喷泉前奏最出片"),
    PoiSpec("大唐不夜城", "西安", 34.2110, 108.9630, 1080, 1380, 1110, 90, False, False, (), 2, 15, "spot_datang", "18:00 后陆续亮灯，切忌白天暴晒空跑"),
    PoiSpec("大悦城天台", "西安", 34.2190, 108.9580, 600, 1320, 1050, 50, False, False, (), 1, 5, "spot_rooftop", "17:30 顺光平视大雁塔，免费机位不排队"),
    PoiSpec("曲江隐世咖啡", "西安", 34.2140, 108.9770, 600, 1320, 840, 75, True, False, (), 1, 5, "art_cafe", "全室内树影小院，雨天和午后避暑极佳"),
    PoiSpec("长安十二时辰", "西安", 34.2160, 108.9690, 600, 1320, 840, 110, True, False, (), 2, 20, "spot_changan12", "全室内唐风街区，雨天最佳室内替代方案"),
    PoiSpec("翠华路", "西安", 34.2250, 108.9500, 540, 1260, 690, 60, False, True, (), 1, 15, "spot_roujiamo", "腊汁肉夹馍午市 12:30 排队较长，建议错峰"),
    PoiSpec("紫云楼", "西安", 34.2120, 108.9840, 540, 1320, 1080, 75, False, False, (), 2, 10, "spot_furong", "大唐芙蓉园西门进人最少，傍晚湖面灯影绝美"),
    PoiSpec("陕西历史博物馆", "西安", 34.2260, 108.9535, 540, 1050, 600, 150, True, False, (0,), 2, 35, "art_xian", "周一闭馆！需提前预约，全室内看展"),
    PoiSpec("西安博物院·小雁塔", "西安", 34.2440, 108.9385, 540, 1020, 600, 90, True, False, (1,), 1, 10, "art_xian", "周二闭馆！园景清静人少，适合慢逛"),
    PoiSpec("碑林博物馆", "西安", 34.2560, 108.9495, 540, 1080, 600, 100, True, False, (), 1, 10, "art_xian", "全室内安静凉快，17:15 停止入园"),
    PoiSpec("曲江书城", "西安", 34.2055, 108.9720, 600, 1320, 840, 80, True, False, (), 1, 0, "art_cafe", "全室内四层美学书店，避雨发呆零排队"),
    PoiSpec("洒金桥美食街", "西安", 34.2645, 108.9175, 390, 900, 570, 60, False, True, (), 1, 15, "spot_roujiamo", "偏早午市，14:30 后很多老摊收摊"),
    PoiSpec("回民街", "西安", 34.2635, 108.9390, 600, 1380, 720, 75, False, True, (), 1, 25, "spot_roujiamo", "饭点人流密集，建议错峰或改去洒金桥"),
    PoiSpec("西安城墙永宁门", "西安", 34.2505, 108.9428, 480, 1320, 990, 110, False, False, (), 2, 30, "xian_sunset", "永宁门排队易超 30 分钟，建议文昌门上墙"),
    PoiSpec("洱海生态廊道", "大理", 25.7200, 100.2000, 0, 1440, 930, 120, False, False, (), 2, 0, "art_dali", "15:30 才村往北骑行最顺风不晒"),
    PoiSpec("龙龛码头", "大理", 25.7060, 100.2010, 0, 1440, 1020, 70, True, False, (), 1, 5, "art_dali", "码头木屋咖啡可避阵雨看苍山云雾"),
    PoiSpec("喜洲古镇", "大理", 25.8540, 100.1320, 540, 1200, 1020, 90, False, True, (), 1, 20, "art_dali", "10:30-15:00 大巴团多，建议傍晚逛麦田吃破酥粑粑"),
    PoiSpec("环岛路", "厦门", 24.4400, 118.1400, 0, 1440, 990, 90, False, False, (), 1, 0, "art_coast", "黄厝到珍珠湾木栈道人少，傍晚落日最美"),
    PoiSpec("沙坡尾艺术西区", "厦门", 24.4360, 118.0860, 600, 1320, 840, 90, True, False, (), 1, 10, "art_coast", "室内独立小店与咖啡馆密集，雨天友好"),
    PoiSpec("人民公园鹤鸣茶社", "成都", 30.6600, 104.0600, 480, 1260, 870, 100, True, True, (), 1, 15, "cover_chengdu", "有棚茶座不怕小雨，下午三点最松弛"),
    PoiSpec("玉林西路", "成都", 30.6290, 104.0580, 600, 1380, 960, 90, False, True, (), 1, 10, "cover_chengdu", "社区咖啡与小酒馆林立，适合慢走"),
    PoiSpec("日月湾", "万宁", 18.6200, 110.1900, 420, 1260, 480, 120, False, False, (), 3, 15, "cover_wanning", "早浪 7:30-10:00 最稳，午后紫外线强"),
    PoiSpec("神州半岛灯塔", "万宁", 18.6710, 110.3380, 0, 1440, 1050, 60, False, False, (), 1, 5, "cover_wanning", "17:40 到刚好接粉色晚霞"),
    PoiSpec("禾木村", "阿勒泰", 48.5700, 87.4400, 0, 1440, 480, 150, False, False, (), 2, 10, "cover_altay", "清晨哈登平台薄雾炊烟最出片"),
]


def to_min(hhmm: str | None) -> int | None:
    if not hhmm:
        return None
    parts = hhmm.strip().split(":")
    if len(parts) != 2:
        return None
    try:
        return int(parts[0]) * 60 + int(parts[1])
    except ValueError:
        return None


def from_min(m: int) -> str:
    m = max(0, min(23 * 60 + 59, int(round(m))))
    return f"{m // 60:02d}:{m % 60:02d}"


def default_start_weekday() -> int:
    return (datetime.now() + timedelta(days=1)).weekday()


def haversine_km(lat1: float, lng1: float, lat2: float, lng2: float) -> float:
    r = 6371.0
    p1, l1, p2, l2 = map(math.radians, [lat1, lng1, lat2, lng2])
    dp, dl = p2 - p1, l2 - l1
    a = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return 2 * r * math.asin(min(1.0, math.sqrt(a)))


def travel_minutes(a: PoiSpec, b: PoiSpec, mode: str = "walking") -> int:
    dist_km = haversine_km(a.lat, a.lng, b.lat, b.lng) * 1.35
    if dist_km < 0.05:
        return 4
    if mode == "driving":
        return max(5, int(round(dist_km / 22.0 * 60 + 6)))
    if mode == "transit":
        if dist_km <= 1.0:
            return max(4, int(round(dist_km / 4.5 * 60 + 3)))
        return max(10, int(round(dist_km / 15.0 * 60 + 10)))
    if dist_km <= 2.2:
        return max(4, int(round(dist_km / 4.5 * 60 + 3)))
    return max(8, int(round(dist_km / 18.0 * 60 + 8)))


def match_knowledge(name: str) -> PoiSpec | None:
    clean = name.strip()
    for k in POI_KNOWLEDGE:
        if k.name == clean:
            return k
    for k in POI_KNOWLEDGE:
        if k.name in clean or clean in k.name:
            return k
    return None


def enrich_stop(raw: dict[str, Any], fallback_city: str = "西安") -> PoiSpec:
    name = str(raw.get("name") or "").strip()
    k = match_knowledge(name)
    orig_start = to_min(raw.get("start_time"))
    orig_end = to_min(raw.get("end_time"))
    dur = raw.get("duration_min")
    if dur is None:
        if orig_start is not None and orig_end is not None and orig_end > orig_start:
            dur = orig_end - orig_start
        elif k:
            dur = k.duration_min
        else:
            dur = 75
    is_night = any(w in name for w in ("不夜城", "夜市", "夜景", "灯会"))
    is_indoor_inf = any(w in name for w in ("博物", "美术", "书城", "书店", "咖啡", "茶社", "十二时辰", "艺术西区"))
    is_meal_inf = any(w in name for w in ("美食", "回民街", "洒金桥", "翠华路", "茶社", "咖啡", "夜市", "餐厅"))

    return PoiSpec(
        name=name,
        city=str(raw.get("city") or (k.city if k else fallback_city) or "西安"),
        lat=float(raw.get("lat") or (k.lat if k else 34.219)),
        lng=float(raw.get("lng") or (k.lng if k else 108.964)),
        open_min=k.open_min if k else (1080 if is_night else 540),
        close_min=k.close_min if k else (1380 if is_night else 1320),
        best_start_min=k.best_start_min if k else (1110 if is_night else 600),
        duration_min=max(30, min(240, int(dur))),
        is_indoor=bool(k.is_indoor) if k else bool(raw.get("is_indoor") or is_indoor_inf),
        is_meal=bool(k.is_meal) if k else bool(raw.get("is_meal") or is_meal_inf),
        closed_weekdays=k.closed_weekdays if k else ((0,) if "博物" in name else ()),
        intensity=k.intensity if k else (1 if is_indoor_inf else 2),
        queue_min=k.queue_min if k else 10,
        cover_key=str(raw.get("cover_key") or (k.cover_key if k else "art_xian")),
        tip=str(raw.get("tip") or (k.tip if k else "")),
        address=str(raw.get("address") or ""),
        weight=1000 if raw.get("must_visit", True) else 80,
        orig_start_min=orig_start,
        orig_end_min=orig_end,
    )


def _to_stop_dict(p: PoiSpec, start_min: int) -> dict[str, Any]:
    return {
        "name": p.name,
        "city": p.city,
        "address": p.address,
        "lat": p.lat,
        "lng": p.lng,
        "cover_key": p.cover_key,
        "start_time": from_min(start_min),
        "end_time": from_min(start_min + p.duration_min),
        "duration_min": p.duration_min,
        "is_indoor": p.is_indoor,
        "is_meal": p.is_meal,
        "intensity": p.intensity,
        "queue_min": p.queue_min,
        "tip": p.tip,
    }


def solve_single_day_cpsat(
    pois: list[PoiSpec],
    weekday: int,
    day_start: int = 540,
    day_end: int = 1350,
    travel_mode: str = "walking",
    max_travel: int = 120,
    rain_window: tuple[int, int] | None = None,
    time_limit_s: float = 0.8,
) -> dict[str, Any]:
    """使用 Google OR-Tools CP-SAT 求解单日最优排程（含开放时间窗、亮灯偏好、降雨避户外、最小化在途时间）。"""
    valid = [p for p in pois if weekday not in p.closed_weekdays]
    n = len(valid)
    if n == 0:
        return {
            "weekday": weekday,
            "weekday_label": WEEKDAY_LABELS[weekday % 7],
            "travel_min": 0,
            "status": "OPTIMAL",
            "stops": [],
        }

    M = 24 * 60
    S, T = n, n + 1
    model = cp_model.CpModel()
    y = [model.NewBoolVar(f"y_{i}") for i in range(n)]
    t = [model.NewIntVar(0, M, f"t_{i}") for i in range(n)]
    tt = [[travel_minutes(valid[i], valid[j], travel_mode) for j in range(n)] for i in range(n)]

    arcs = []
    x_sp = [model.NewBoolVar(f"sp_{i}") for i in range(n)]
    x_pt = [model.NewBoolVar(f"pt_{i}") for i in range(n)]
    x_st = model.NewBoolVar("st")
    xij: dict[tuple[int, int], Any] = {}

    for i in range(n):
        ny = model.NewBoolVar(f"ny_{i}")
        model.Add(ny + y[i] == 1)
        arcs.append((i, i, ny))
    arcs.append((S, T, x_st))
    arcs.append((T, S, model.NewConstant(1)))
    model.Add(sum([x_st] + x_sp) == 1)
    model.Add(sum([x_st] + x_pt) == 1)

    for i in range(n):
        arcs.append((S, i, x_sp[i]))
        arcs.append((i, T, x_pt[i]))
        model.Add(x_sp[i] <= y[i])
        model.Add(x_pt[i] <= y[i])
        model.Add(t[i] >= day_start - M * (1 - x_sp[i]))
        model.Add(t[i] >= valid[i].open_min)
        model.Add(t[i] + valid[i].duration_min <= min(valid[i].close_min, day_end)).OnlyEnforceIf(y[i])

        if rain_window and not valid[i].is_indoor:
            rs, re = rain_window
            before = model.NewBoolVar(f"rb_{i}")
            model.Add(t[i] + valid[i].duration_min <= rs).OnlyEnforceIf([y[i], before])
            model.Add(t[i] >= re).OnlyEnforceIf([y[i], before.Not()])

    for i in range(n):
        for j in range(n):
            if i == j:
                continue
            x = model.NewBoolVar(f"x_{i}_{j}")
            xij[(i, j)] = x
            arcs.append((i, j, x))
            model.Add(t[j] >= t[i] + valid[i].duration_min + tt[i][j] - M * (1 - x))

    model.AddCircuit(arcs)

    trv = model.NewIntVar(0, 600, "travel")
    model.Add(trv == sum(tt[i][j] * xij[(i, j)] for (i, j) in xij))
    model.Add(trv <= max_travel)

    # 软目标：最大化入选权重 - 在途时间 - 与最佳亮灯/体验时段偏差
    dev_terms = []
    for i in range(n):
        dev = model.NewIntVar(0, M, f"dev_{i}")
        model.Add(dev >= t[i] - valid[i].best_start_min).OnlyEnforceIf(y[i])
        model.Add(dev >= valid[i].best_start_min - t[i]).OnlyEnforceIf(y[i])
        model.Add(dev == 0).OnlyEnforceIf(y[i].Not())
        dev_terms.append(dev)

    model.Maximize(
        sum(valid[i].weight * 10 * y[i] for i in range(n))
        - trv * 15
        - sum(dev_terms) * 2
    )

    solver = cp_model.CpSolver()
    solver.parameters.max_time_in_seconds = time_limit_s
    solver.parameters.num_search_workers = 4
    status = solver.Solve(model)
    status_name = solver.StatusName(status)

    stops: list[dict[str, Any]] = []
    travel_val = 0
    if status in (cp_model.OPTIMAL, cp_model.FEASIBLE):
        picked = [(solver.Value(t[i]), valid[i]) for i in range(n) if solver.Value(y[i]) == 1]
        picked.sort(key=lambda pair: pair[0])
        stops = [_to_stop_dict(p, st) for st, p in picked]
        travel_val = int(solver.Value(trv))

    return {
        "weekday": weekday,
        "weekday_label": WEEKDAY_LABELS[weekday % 7],
        "travel_min": travel_val,
        "status": status_name,
        "stops": stops,
    }


def audit_plan(
    days_plan: list[dict[str, Any]],
    flags: dict[str, bool] | None = None,
    travel_mode: str = "walking",
    start_weekday: int | None = None,
    rain_window: tuple[int, int] | None = None,
    rain_day: int | None = None,
) -> dict[str, Any]:
    """M7.2 可解释行程体检判官：检查闭馆日、亮灯/开放窗、降雨暴露、排队雷区、早起/步数/折返/午饭。"""
    t0 = time.perf_counter()
    fl = flags or {}
    sw = default_start_weekday() if start_weekday is None else start_weekday % 7
    issues: list[dict[str, Any]] = []
    deductions = 0

    for d_idx, dp in enumerate(days_plan):
        day_num = int(dp.get("day") or (d_idx + 1))
        wd = int(dp["weekday"]) % 7 if dp.get("weekday") is not None else (sw + d_idx) % 7
        wd_label = WEEKDAY_LABELS[wd]
        enriched = [enrich_stop(s, str(s.get("city") or "西安")) for s in dp.get("stops", [])]
        if not enriched:
            continue

        day_travel = 0
        day_intensity = 0
        has_meal = False
        first_start = 1440
        last_end = 0

        for i, st in enumerate(enriched):
            start_m = st.orig_start_min if st.orig_start_min is not None else (10 + i * 2) * 60
            end_m = st.orig_end_min if st.orig_end_min is not None else start_m + st.duration_min
            first_start = min(first_start, start_m)
            last_end = max(last_end, end_m)
            day_intensity += st.intensity
            if st.is_meal:
                has_meal = True
            if i > 0:
                day_travel += travel_minutes(enriched[i - 1], st, travel_mode)

            if wd in st.closed_weekdays:
                deductions += 28
                closed_names = "、".join(WEEKDAY_LABELS[w] for w in st.closed_weekdays)
                issues.append({
                    "day": day_num,
                    "stop_name": st.name,
                    "severity": "HARD",
                    "code": "CLOSED_WEEKDAY",
                    "title": f"第 {day_num} 天（{wd_label}）「{st.name}」闭馆",
                    "detail": f"{st.name}每周{closed_names}闭馆，当前排在{wd_label}会直接跑空。",
                    "suggestion": "替换为同城室内备选或调整至其他天数。",
                })

            if st.open_min >= 1020 and start_m < st.open_min:
                deductions += 22
                issues.append({
                    "day": day_num,
                    "stop_name": st.name,
                    "severity": "HARD",
                    "code": "LIGHTING_TOO_EARLY",
                    "title": f"「{st.name}」排在 {from_min(start_m)} 过早",
                    "detail": f"{st.tip or '该点位为夜景地标'}，{from_min(st.open_min)} 后前往体验最佳。",
                    "suggestion": f"移至第 {day_num} 天 {from_min(st.open_min)} 以后作为夜游压轴站。",
                })
            elif start_m < st.open_min or end_m > st.close_min:
                deductions += 20
                issues.append({
                    "day": day_num,
                    "stop_name": st.name,
                    "severity": "HARD",
                    "code": "OUTSIDE_OPEN_HOURS",
                    "title": f"「{st.name}」超出开放时间窗",
                    "detail": f"当前安排 {from_min(start_m)}–{from_min(end_m)}，开放时段为 {from_min(st.open_min)}–{from_min(st.close_min)}。",
                    "suggestion": "调整至开放时段内或运行智能重排。",
                })

            if rain_window and (rain_day is None or rain_day == day_num) and not st.is_indoor:
                rs, re = rain_window
                if start_m < re and end_m > rs:
                    deductions += 20
                    issues.append({
                        "day": day_num,
                        "stop_name": st.name,
                        "severity": "HARD",
                        "code": "RAIN_OUTDOOR_EXPOSURE",
                        "title": f"「{st.name}」撞上降雨时段",
                        "detail": f"户外景点与降雨窗 {from_min(rs)}–{from_min(re)} 重叠。",
                        "suggestion": "使用暴雨切室内局部修复。",
                    })

            if fl.get("排队超过 20 分钟") and st.queue_min > 20:
                deductions += 9
                issues.append({
                    "day": day_num,
                    "stop_name": st.name,
                    "severity": "WARN",
                    "code": "HIGH_QUEUE_RISK",
                    "title": f"「{st.name}」踩中排队雷区",
                    "detail": f"常规排队约 {st.queue_min} 分钟，超过 20 分钟阈值。",
                    "suggestion": "替换为低排队平替或按提示错峰。",
                })

        if fl.get("绝不早起") and first_start < 600:
            deductions += 10
            issues.append({
                "day": day_num,
                "stop_name": enriched[0].name,
                "severity": "WARN",
                "code": "TOO_EARLY_CONFLICT",
                "title": f"第 {day_num} 天 {from_min(first_start)} 出发过早",
                "detail": "已开启「绝不早起」，首站早于 10:00。",
                "suggestion": "顺延至 10:30 后出发。",
            })

        if (fl.get("一天走两万步") and (day_intensity > 5 or len(enriched) > 4)) or day_intensity > 8:
            deductions += 10
            issues.append({
                "day": day_num,
                "stop_name": f"第 {day_num} 天整体",
                "severity": "WARN",
                "code": "FATIGUE_OVERLOAD",
                "title": f"第 {day_num} 天步行强度偏高（{len(enriched)} 站）",
                "detail": "当天体力消耗偏大，容易走累。",
                "suggestion": "精简为 3 站或穿插室内咖啡/书店。",
            })

        if day_travel > 90:
            deductions += 10
            issues.append({
                "day": day_num,
                "stop_name": f"第 {day_num} 天路线",
                "severity": "WARN",
                "code": "DETOUR_HIGH_TRAVEL",
                "title": f"第 {day_num} 天在途耗时约 {day_travel} 分钟",
                "detail": "站点跨区折返偏多。",
                "suggestion": "按片区重新聚类排序。",
            })

        if len(enriched) >= 3 and not has_meal and first_start <= 690 and last_end >= 840:
            deductions += 6
            issues.append({
                "day": day_num,
                "stop_name": f"第 {day_num} 天午市",
                "severity": "WARN",
                "code": "NO_LUNCH_STOP",
                "title": f"第 {day_num} 天 11:30–13:30 缺少用餐站点",
                "detail": "行程横跨午饭时段但未安排顺路餐食点。",
                "suggestion": "插入一处顺路美食街或茶社。",
            })

    hard_count = sum(1 for x in issues if x["severity"] == "HARD")
    warn_count = sum(1 for x in issues if x["severity"] == "WARN")
    score = max(0, min(100, 100 - deductions))
    grade = "存在硬伤" if hard_count > 0 else ("优秀" if score >= 85 else "可优化")
    summary = (
        "体检通过！开放时间、闭馆日、亮灯时段与个人雷区全部合规。"
        if not issues
        else (f"发现 {hard_count} 处硬伤、{warn_count} 处提醒，建议优先修复硬伤。" if hard_count > 0 else f"无硬伤，发现 {warn_count} 处可优化点。")
    )
    return {
        "ok": True,
        "elapsed_ms": max(1, int(round((time.perf_counter() - t0) * 1000))),
        "score": score,
        "grade": grade,
        "hard_count": hard_count,
        "warn_count": warn_count,
        "summary": summary,
        "issues": issues,
    }


def generate_plan(
    city: str = "西安",
    days: int = 2,
    candidate_stops: list[dict[str, Any]] | None = None,
    flags: dict[str, bool] | None = None,
    travel_mode: str = "walking",
    start_weekday: int | None = None,
    auto_fill: bool = True,
) -> dict[str, Any]:
    """M7.1 多约束智能排程：按片区与闭馆日分天 + OR-Tools CP-SAT 单日精确求解。"""
    t0 = time.perf_counter()
    fl = flags or {}
    days = max(1, min(5, int(days)))
    sw = default_start_weekday() if start_weekday is None else start_weekday % 7
    weekdays = [(sw + i) % 7 for i in range(days)]

    pool_map: dict[str, PoiSpec] = {}
    for raw in (candidate_stops or []):
        if raw.get("name"):
            p = enrich_stop(raw, city)
            pool_map[p.name] = p

    max_per_day = 3 if fl.get("一天走两万步") else 4
    target_total = days * max_per_day
    if auto_fill and len(pool_map) < target_total:
        city_extras = [k for k in POI_KNOWLEDGE if k.city == city and k.name not in pool_map]
        city_extras.sort(key=lambda x: (1 if fl.get("排队超过 20 分钟") and x.queue_min > 20 else 0, 0 if x.is_meal else 1))
        for k in city_extras:
            if len(pool_map) >= target_total:
                break
            pool_map[k.name] = copy.copy(k)
            pool_map[k.name].weight = 80

    all_pois = list(pool_map.values())
    buckets: list[list[PoiSpec]] = [[] for _ in range(days)]
    assigned: set[str] = set()

    # 1) 美食均分
    for idx, p in enumerate([x for x in all_pois if x.is_meal]):
        d = idx % days
        if weekdays[d] not in p.closed_weekdays and len(buckets[d]) < max_per_day:
            buckets[d].append(p)
            assigned.add(p.name)

    # 2) 夜游分散
    for idx, p in enumerate([x for x in all_pois if x.name not in assigned and x.best_start_min >= 1020]):
        for off in range(days):
            d = (idx + off) % days
            if weekdays[d] not in p.closed_weekdays and len(buckets[d]) < max_per_day:
                buckets[d].append(p)
                assigned.add(p.name)
                break

    # 3) 其余按地理就近分配到未闭馆日
    rem = sorted([x for x in all_pois if x.name not in assigned], key=lambda x: -x.weight)
    for p in rem:
        best_d, best_s = -1, float("inf")
        for d in range(days):
            if weekdays[d] in p.closed_weekdays or len(buckets[d]) >= max_per_day + 1:
                continue
            dist = min((haversine_km(p.lat, p.lng, q.lat, q.lng) for q in buckets[d]), default=0.0)
            sc = dist + len(buckets[d]) * 2.5
            if sc < best_s:
                best_s, best_d = sc, d
        if best_d < 0:
            best_d = min(range(days), key=lambda d: len(buckets[d]))
        buckets[best_d].append(p)
        assigned.add(p.name)

    day_start = 630 if fl.get("绝不早起") else 540
    days_plan = []
    for d in range(days):
        solved = solve_single_day_cpsat(
            buckets[d],
            weekdays[d],
            day_start=day_start,
            day_end=1350,
            travel_mode=travel_mode,
        )
        days_plan.append({
            "day": d + 1,
            "weekday": solved["weekday"],
            "weekday_label": solved["weekday_label"],
            "travel_min": solved["travel_min"],
            "stops": solved["stops"],
        })

    audit = audit_plan(days_plan, fl, travel_mode, sw)
    return {
        "ok": True,
        "solver": "ortools_cp_sat",
        "elapsed_ms": max(1, int(round((time.perf_counter() - t0) * 1000))),
        "score": audit["score"],
        "applied_flags": [k for k, v in fl.items() if v],
        "travel_mode": travel_mode,
        "days_plan": days_plan,
        "audit": audit,
    }


def _parse_rain_window(raw: str | None) -> tuple[int, int]:
    if raw and "-" in raw:
        a, b = raw.split("-", 1)
        s, e = to_min(a), to_min(b)
        if s is not None and e is not None and e > s:
            return (s, e)
    return (14 * 60, 18 * 60)


def repair_day_local(
    days_plan: list[dict[str, Any]],
    target_day: int = 1,
    scenario: str = "rain",
    target_stop_name: str | None = None,
    new_stop: dict[str, Any] | None = None,
    rain_window: str | None = "14:00-18:00",
    delay_minutes: int = 90,
    flags: dict[str, bool] | None = None,
    travel_mode: str = "walking",
    start_weekday: int | None = None,
) -> dict[str, Any]:
    """M7.3 毫秒级局部修复：100% 锁定非目标天，仅用 CP-SAT 重算 target_day 并输出可解释 diff。"""
    t0 = time.perf_counter()
    if not days_plan:
        return {"ok": False, "error": "days_plan 不能为空"}

    fl = flags or {}
    sw = default_start_weekday() if start_weekday is None else start_weekday % 7
    target_day = max(1, min(len(days_plan), int(target_day)))
    t_idx = target_day - 1

    final_days = copy.deepcopy(days_plan)
    locked_days: list[int] = []
    used_other_days: set[str] = set()

    for idx, dp in enumerate(final_days):
        d_num = int(dp.get("day") or (idx + 1))
        dp["day"] = d_num
        wd = int(dp["weekday"]) % 7 if dp.get("weekday") is not None else (sw + idx) % 7
        dp["weekday"] = wd
        dp["weekday_label"] = WEEKDAY_LABELS[wd]
        if idx != t_idx:
            locked_days.append(d_num)
            for s in dp.get("stops", []):
                used_other_days.add(str(s.get("name") or ""))

    orig_day = final_days[t_idx]
    weekday = orig_day["weekday"]
    orig_stops = [enrich_stop(s, str(s.get("city") or "西安")) for s in orig_day.get("stops", [])]
    city = orig_stops[0].city if orig_stops else "西安"
    target_used = {s.name for s in orig_stops}

    pool = [
        copy.copy(k)
        for k in POI_KNOWLEDGE
        if k.city == city and k.name not in used_other_days and k.name not in target_used and weekday not in k.closed_weekdays
    ]

    base_start = 630 if fl.get("绝不早起") else 540
    day_start = base_start
    rain_tuple: tuple[int, int] | None = None
    next_stops = list(orig_stops)
    scenario_label = "局部修复"

    if scenario == "rain":
        scenario_label = "暴雨切室内"
        rain_tuple = _parse_rain_window(rain_window)
        rs, re = rain_tuple
        indoor_alts = [k for k in pool if k.is_indoor]
        alt_i = 0
        overlap_indices = [
            i for i, st in enumerate(orig_stops)
            if not st.is_indoor and (st.orig_start_min or (10 + i * 2) * 60) < re
            and (st.orig_end_min or ((st.orig_start_min or (10 + i * 2) * 60) + st.duration_min)) > rs
        ]
        if not overlap_indices:
            first_out = next((i for i, st in enumerate(orig_stops) if not st.is_indoor), -1)
            if first_out >= 0:
                overlap_indices = [first_out]
        for idx in overlap_indices:
            if alt_i < len(indoor_alts):
                next_stops[idx] = indoor_alts[alt_i]
                next_stops[idx].weight = 1000
                alt_i += 1
    elif scenario == "closed_or_queue":
        scenario_label = "闭馆/排队平替"
        victim = -1
        if target_stop_name:
            victim = next((i for i, s in enumerate(next_stops) if target_stop_name in s.name or s.name in target_stop_name), -1)
        if victim < 0:
            victim = next((i for i, s in enumerate(next_stops) if weekday in s.closed_weekdays), -1)
        if victim < 0 and next_stops:
            victim = max(range(len(next_stops)), key=lambda i: next_stops[i].queue_min)
        if victim >= 0:
            v = next_stops[victim]
            alts = sorted(pool, key=lambda k: k.queue_min + haversine_km(v.lat, v.lng, k.lat, k.lng) * 5)
            if alts:
                alts[0].weight = 1000
                next_stops[victim] = alts[0]
            else:
                next_stops.pop(victim)
    elif scenario == "delay":
        delay_m = max(30, min(240, int(delay_minutes)))
        scenario_label = f"延误 {delay_m} 分钟顺延"
        orig_first = orig_stops[0].orig_start_min if orig_stops and orig_stops[0].orig_start_min is not None else base_start
        day_start = min(13 * 60, max(base_start, orig_first) + delay_m)
    elif scenario == "add_stop":
        scenario_label = "临时加点"
        if new_stop and new_stop.get("name"):
            added = enrich_stop(new_stop, city)
            added.weight = 1200
            if all(s.name != added.name for s in next_stops):
                next_stops.append(added)
        elif pool:
            anchor = next_stops[0] if next_stops else None
            chosen = min(pool, key=lambda k: haversine_km(anchor.lat, anchor.lng, k.lat, k.lng) if anchor else 0.0)
            chosen.weight = 1200
            next_stops.append(chosen)

    solved = solve_single_day_cpsat(
        next_stops,
        weekday,
        day_start=day_start,
        day_end=1350,
        travel_mode=travel_mode,
        max_travel=140,
        rain_window=rain_tuple,
        time_limit_s=0.8,
    )
    final_days[t_idx] = {
        "day": target_day,
        "weekday": solved["weekday"],
        "weekday_label": solved["weekday_label"],
        "travel_min": solved["travel_min"],
        "stops": solved["stops"],
    }

    before_map = {s.name: from_min(s.orig_start_min if s.orig_start_min is not None else (10 + i * 2) * 60) for i, s in enumerate(orig_stops)}
    after_map = {s["name"]: s["start_time"] for s in solved["stops"]}
    removed = [n for n in before_map if n not in after_map]
    added_names = [n for n in after_map if n not in before_map]
    time_shifted = [{"name": n, "from": before_map[n], "to": after_map[n]} for n in before_map if n in after_map and before_map[n] != after_map[n]]

    parts = []
    if removed:
        parts.append(f"移除「{'、'.join(removed)}」")
    if added_names:
        parts.append(f"加入「{'、'.join(added_names)}」")
    if time_shifted:
        parts.append(f"{len(time_shifted)} 站时段微调")
    lock_text = f"第 {'、'.join(map(str, locked_days))} 天 100% 锁定未动" if locked_days else "单日局部重排"

    audit = audit_plan(final_days, fl, travel_mode, sw, rain_tuple, rain_day=target_day)
    return {
        "ok": True,
        "solver": "ortools_cp_sat",
        "scenario": scenario,
        "elapsed_ms": max(1, int(round((time.perf_counter() - t0) * 1000))),
        "days_plan": final_days,
        "diff": {
            "locked_days": locked_days,
            "changed_day": target_day,
            "unaffected_days_preserved": True,
            "removed": removed,
            "added": added_names,
            "time_shifted": time_shifted,
            "summary": f"【{scenario_label}】仅重算第 {target_day} 天（{lock_text}）：{'，'.join(parts) or '时段已优化'}。",
        },
        "audit": audit,
    }
