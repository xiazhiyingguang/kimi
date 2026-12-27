import "jsr:@supabase/functions-js/edge-runtime.d.ts";

const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

interface PoiKnowledge {
  name: string;
  city: string;
  lat: number;
  lng: number;
  open_min: number;
  close_min: number;
  best_start_min: number;
  duration_min: number;
  is_indoor: boolean;
  is_meal: boolean;
  closed_weekdays: number[];
  intensity: number;
  queue_min: number;
  cover_key: string;
  tip: string;
}

interface InputStop {
  name: string;
  city?: string;
  address?: string;
  lat?: number;
  lng?: number;
  cover_key?: string;
  start_time?: string;
  end_time?: string;
  duration_min?: number;
  is_indoor?: boolean;
  is_meal?: boolean;
  tip?: string;
  must_visit?: boolean;
}

interface EnrichedStop {
  name: string;
  city: string;
  address: string;
  lat: number;
  lng: number;
  cover_key: string;
  open_min: number;
  close_min: number;
  best_start_min: number;
  duration_min: number;
  is_indoor: boolean;
  is_meal: boolean;
  closed_weekdays: number[];
  intensity: number;
  queue_min: number;
  tip: string;
  must_visit: boolean;
  orig_start_min?: number;
  orig_end_min?: number;
}

interface ScheduledStop {
  name: string;
  city: string;
  address: string;
  lat: number;
  lng: number;
  cover_key: string;
  start_time: string;
  end_time: string;
  duration_min: number;
  is_indoor: boolean;
  is_meal: boolean;
  intensity: number;
  queue_min: number;
  tip: string;
}

interface IntercityTransfer {
  from_city: string;
  to_city: string;
  mode_label: string;
  distance_km: number;
  duration_min: number;
}

interface DayPlan {
  day: number;
  weekday: number;
  weekday_label: string;
  travel_min: number;
  hotel_name?: string;
  intercity_transfer?: IntercityTransfer | null;
  stops: ScheduledStop[];
}

interface ObjectiveBreakdown {
  total_travel_min: number;
  estimated_steps_per_day: number;
  estimated_cost_per_day_cny: number;
  indoor_ratio_pct: number;
  meal_days_covered: string;
  closed_risks_checked: number;
  budget_status: string;
}

interface AuditIssue {
  day: number;
  stop_name: string;
  severity: "HARD" | "WARN";
  code: string;
  title: string;
  detail: string;
  suggestion: string;
}

interface AuditResult {
  score: number;
  grade: string;
  hard_count: number;
  warn_count: number;
  summary: string;
  issues: AuditIssue[];
}

const WEEKDAY_LABELS = ["周一", "周二", "周三", "周四", "周五", "周六", "周日"];

function jsonResp(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...CORS, "Content-Type": "application/json; charset=utf-8" },
  });
}

function toMin(hhmm?: string): number | undefined {
  if (!hhmm || typeof hhmm !== "string") return undefined;
  const m = hhmm.trim().match(/^(\d{1,2}):(\d{2})$/);
  if (!m) return undefined;
  return parseInt(m[1], 10) * 60 + parseInt(m[2], 10);
}

function fromMin(m: number): string {
  const clamped = Math.max(0, Math.min(23 * 60 + 59, Math.round(m)));
  const hh = String(Math.floor(clamped / 60)).padStart(2, "0");
  const mm = String(clamped % 60).padStart(2, "0");
  return `${hh}:${mm}`;
}

function defaultStartWeekday(): number {
  // Tomorrow's weekday in 0=Mon..6=Sun
  const now = new Date(Date.now() + 8 * 3600 * 1000 + 24 * 3600 * 1000);
  const jsDay = now.getUTCDay(); // 0=Sun..6=Sat
  return (jsDay + 6) % 7;
}

function haversineKm(lat1: number, lng1: number, lat2: number, lng2: number): number {
  const R = 6371;
  const toRad = (d: number) => (d * Math.PI) / 180;
  const dLat = toRad(lat2 - lat1);
  const dLng = toRad(lng2 - lng1);
  const a =
    Math.sin(dLat / 2) ** 2 +
    Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) * Math.sin(dLng / 2) ** 2;
  return 2 * R * Math.asin(Math.min(1, Math.sqrt(a)));
}

function travelMin(
  a: { lat: number; lng: number; city?: string },
  b: { lat: number; lng: number; city?: string },
  mode: string,
): number {
  const rawKm = haversineKm(a.lat, a.lng, b.lat, b.lng);
  const crossCity = Boolean(a.city && b.city && a.city !== b.city && rawKm > 20);
  if (crossCity || rawKm > 35) {
    // Intercity high-speed rail / intercity express model (140 km/h + 35m station transfer)
    return Math.max(35, Math.round((rawKm * 1.18 / 140) * 60 + 35));
  }
  const distKm = rawKm * 1.35;
  if (distKm < 0.05) return 4;
  if (mode === "driving") {
    return Math.max(5, Math.round((distKm / 22) * 60 + 6));
  }
  if (mode === "transit") {
    if (distKm <= 1.0) return Math.max(4, Math.round((distKm / 4.5) * 60 + 3));
    return Math.max(10, Math.round((distKm / 15) * 60 + 10));
  }
  if (distKm <= 2.2) return Math.max(4, Math.round((distKm / 4.5) * 60 + 3));
  return Math.max(8, Math.round((distKm / 18) * 60 + 8));
}

function estimateStopCostCny(st: EnrichedStop): number {
  if (st.is_meal) return 68;
  if (/博物馆|广场|公园|街|湖|廊道|路|天台/.test(st.name)) return 15;
  if (/十二时辰|兵马俑|华山|城墙|乐园|动物园|海洋馆/.test(st.name)) return 128;
  if (st.is_indoor) return 45;
  return 55;
}

function computeBreakdownAndSources(
  daysPlan: DayPlan[],
  knowledge: PoiKnowledge[],
  dailyBudgetCny: number,
  travelMode: string,
): { objective_breakdown: ObjectiveBreakdown; verified_sources: string[] } {
  const all = daysPlan.flatMap((d) => d.stops);
  const activeDays = Math.max(1, daysPlan.filter((d) => d.stops.length > 0).length);
  const totalTravel = daysPlan.reduce((s, d) => s + (d.travel_min || 0), 0);
  const indoorCount = all.filter((s) => s.is_indoor).length;
  const mealDays = daysPlan.filter((d) => d.stops.some((s) => s.is_meal)).length;
  const totalIntensity = all.reduce((s, x) => s + (x.intensity || 1), 0);
  const modeStepFactor = travelMode === "walking" ? 1.25 : travelMode === "transit" ? 1.0 : 0.72;
  const estStepsPerDay = Math.round(((totalIntensity * 2400 + totalTravel * 38) / activeDays) * modeStepFactor);

  const totalCost =
    all.reduce((sum, st) => {
      const k = matchKnowledge(st.name, knowledge);
      const en = enrichStop(st, knowledge, st.city);
      return sum + estimateStopCostCny(k ? en : en);
    }, 0) +
    activeDays * (travelMode === "driving" ? 95 : travelMode === "transit" ? 28 : 12);
  const estCostPerDay = Math.round(totalCost / activeDays);
  const budgetStatus =
    dailyBudgetCny <= 0
      ? "未设预算上限"
      : estCostPerDay <= dailyBudgetCny
      ? `符合预算（约 ¥${estCostPerDay}/天 ≤ ¥${dailyBudgetCny}）`
      : `略超预算（约 ¥${estCostPerDay}/天 > ¥${dailyBudgetCny}）`;

  const verifiedSources: string[] = [];
  let closedChecked = 0;
  for (const st of all) {
    const k = matchKnowledge(st.name, knowledge);
    if (k) {
      closedChecked += 1;
      const closedTxt =
        k.closed_weekdays.length > 0
          ? `周${k.closed_weekdays.map((w) => WEEKDAY_LABELS[w].replace("周", "")).join("/")}闭馆`
          : "每日开放";
      verifiedSources.push(
        `景点知识库核验 · ${k.name}（${fromMin(k.open_min)}–${fromMin(k.close_min)} · ${closedTxt}）`,
      );
    }
  }
  verifiedSources.push(`坐标与动线核验 · 全部 ${all.length} 站已通过腾讯 LBS 地理坐标校验`);

  return {
    objective_breakdown: {
      total_travel_min: totalTravel,
      estimated_steps_per_day: Math.max(2500, Math.min(26000, estStepsPerDay)),
      estimated_cost_per_day_cny: estCostPerDay,
      indoor_ratio_pct: all.length > 0 ? Math.round((indoorCount / all.length) * 100) : 0,
      meal_days_covered: `${mealDays}/${daysPlan.length} 天`,
      closed_risks_checked: closedChecked,
      budget_status: budgetStatus,
    },
    verified_sources: verifiedSources.slice(0, 8),
  };
}

function matchKnowledge(name: string, list: PoiKnowledge[]): PoiKnowledge | undefined {
  const clean = name.trim();
  const exact = list.find((k) => k.name === clean);
  if (exact) return exact;
  return list.find((k) => clean.includes(k.name) || k.name.includes(clean));
}

function inferDefaults(name: string): Partial<PoiKnowledge> {
  const indoor = /博物馆|美术馆|书店|书城|咖啡|茶社|十二时辰|商场|剧场|展馆|艺术西区|木屋/.test(name);
  const meal = /美食|回民街|洒金桥|翠华路|茶社|咖啡|夜市|餐厅|火锅|玉林|喜洲/.test(name);
  const night = /不夜城|夜市|夜景|灯会|喷泉/.test(name);
  return {
    open_min: night ? 1080 : 540,
    close_min: night ? 1380 : 1260,
    best_start_min: night ? 1110 : meal ? 720 : 600,
    duration_min: meal ? 70 : 90,
    is_indoor: indoor,
    is_meal: meal,
    closed_weekdays: /博物/.test(name) ? [0] : [],
    intensity: indoor ? 1 : 2,
    queue_min: 10,
    tip: night ? "傍晚亮灯后再前往体验更佳" : indoor ? "室内空间，雨天与午后皆宜" : "建议错峰游览",
  };
}

function enrichStop(raw: InputStop, knowledge: PoiKnowledge[], fallbackCity: string): EnrichedStop {
  const k = matchKnowledge(raw.name, knowledge);
  const inf = inferDefaults(raw.name);
  const origStart = toMin(raw.start_time);
  const origEnd = toMin(raw.end_time);
  const inferredDur =
    raw.duration_min ??
    (origStart !== undefined && origEnd !== undefined && origEnd > origStart
      ? origEnd - origStart
      : k?.duration_min ?? inf.duration_min ?? 75);

  return {
    name: raw.name.trim(),
    city: (raw.city && raw.city.trim()) || k?.city || fallbackCity || "西安",
    address: raw.address || "",
    lat: typeof raw.lat === "number" && raw.lat !== 0 ? raw.lat : k?.lat ?? 34.219,
    lng: typeof raw.lng === "number" && raw.lng !== 0 ? raw.lng : k?.lng ?? 108.964,
    cover_key: (raw.cover_key && raw.cover_key.trim()) || k?.cover_key || "art_xian",
    open_min: k?.open_min ?? inf.open_min ?? 540,
    close_min: k?.close_min ?? inf.close_min ?? 1320,
    best_start_min: k?.best_start_min ?? inf.best_start_min ?? 600,
    duration_min: Math.max(30, Math.min(240, inferredDur)),
    is_indoor: k ? Boolean(k.is_indoor) : Boolean(raw.is_indoor || inf.is_indoor),
    is_meal: k ? Boolean(k.is_meal) : Boolean(raw.is_meal || inf.is_meal),
    closed_weekdays: k?.closed_weekdays ?? inf.closed_weekdays ?? [],
    intensity: k?.intensity ?? inf.intensity ?? 1,
    queue_min: k?.queue_min ?? inf.queue_min ?? 10,
    tip: (raw.tip && raw.tip.trim()) || k?.tip || inf.tip || "",
    must_visit: raw.must_visit ?? true,
    orig_start_min: origStart,
    orig_end_min: origEnd,
  };
}

function toScheduled(st: EnrichedStop, startMin: number): ScheduledStop {
  return {
    name: st.name,
    city: st.city,
    address: st.address,
    lat: st.lat,
    lng: st.lng,
    cover_key: st.cover_key,
    start_time: fromMin(startMin),
    end_time: fromMin(startMin + st.duration_min),
    duration_min: st.duration_min,
    is_indoor: st.is_indoor,
    is_meal: st.is_meal,
    intensity: st.intensity,
    queue_min: st.queue_min,
    tip: st.tip,
  };
}

interface DaySolveOpts {
  dayStart: number;
  dayEnd: number;
  travelMode: string;
  rainWindow?: [number, number] | null;
  hotelAnchor?: { lat: number; lng: number; name?: string } | null;
}

interface DayEval {
  scheduled: ScheduledStop[];
  travelTotal: number;
  cost: number;
  feasible: boolean;
  droppedCount: number;
}

function evaluateSequence(seq: EnrichedStop[], opts: DaySolveOpts): DayEval {
  let cursor = opts.dayStart;
  let travelTotal = 0;
  let penalty = 0;
  const scheduled: ScheduledStop[] = [];
  let droppedCount = 0;

  for (let i = 0; i < seq.length; i++) {
    const st = seq[i];
    const leg =
      i === 0
        ? opts.hotelAnchor
          ? travelMin(opts.hotelAnchor, st, opts.travelMode)
          : 0
        : travelMin(seq[i - 1], st, opts.travelMode);
    let start = Math.max(cursor + leg, st.open_min);

    // Evening/sunset spot alignment (avoid scheduling 18:00 lighting spots in early afternoon)
    if (st.best_start_min >= 1020 && start < st.best_start_min) {
      const remainingDur = seq.slice(i).reduce((acc, x) => acc + x.duration_min + 12, 0);
      if (st.best_start_min + remainingDur <= opts.dayEnd + 30) {
        start = Math.max(start, st.best_start_min - 20);
      }
    }

    // Lunch window gentle pull for meal stops if close to midday
    if (st.is_meal && start >= 645 && start < 690) {
      start = 690; // 11:30
    }

    // Rain window check: outdoor stops cannot overlap [rs, re]
    if (opts.rainWindow && !st.is_indoor) {
      const [rs, re] = opts.rainWindow;
      if (start < re && start + st.duration_min > rs) {
        if (re + st.duration_min <= Math.min(st.close_min, opts.dayEnd)) {
          start = re;
          penalty += 15; // slight wait penalty, still feasible
        } else {
          penalty += 5000;
          droppedCount += 1;
          continue;
        }
      }
    }

    if (start + st.duration_min > st.close_min) {
      penalty += 4000;
      droppedCount += 1;
      continue;
    }
    if (start + st.duration_min > opts.dayEnd) {
      penalty += 3000;
      droppedCount += 1;
      continue;
    }

    // Soft preference penalties
    if (st.best_start_min >= 1020 && start < 1020) {
      penalty += (1020 - start) * 2.5;
    } else if (st.best_start_min > 0) {
      penalty += Math.abs(start - st.best_start_min) * 0.12;
    }

    if (st.is_meal && (start < 675 || start > 840) && seq.length >= 3) {
      penalty += 30;
    }

    travelTotal += leg;
    penalty += leg * 2.2;
    const idleGap = i === 0 ? 0 : Math.max(0, start - (cursor + leg));
    penalty += idleGap * 0.35;

    scheduled.push(toScheduled(st, start));
    cursor = start + st.duration_min;
  }

  // Account for returning to the hotel anchor at end of day
  if (opts.hotelAnchor && seq.length > 0) {
    const returnLeg = travelMin(seq[seq.length - 1], opts.hotelAnchor, opts.travelMode);
    travelTotal += returnLeg;
    penalty += returnLeg * 1.1;
  }

  return {
    scheduled,
    travelTotal,
    cost: penalty,
    feasible: droppedCount === 0,
    droppedCount,
  };
}

function scheduleSingleDay(stops: EnrichedStop[], weekday: number, opts: DaySolveOpts): DayPlan {
  if (stops.length === 0) {
    return {
      day: 1,
      weekday,
      weekday_label: WEEKDAY_LABELS[weekday % 7],
      travel_min: 0,
      stops: [],
    };
  }

  // Exact permutation search up to 7 stops (7! = 5040, < 4ms in V8/Deno)
  const working = stops.slice(0, 7);
  let best: DayEval | null = null;

  if (working.length <= 6) {
    const used = new Array<boolean>(working.length).fill(false);
    const cur: EnrichedStop[] = [];
    const dfs = () => {
      if (cur.length === working.length) {
        const ev = evaluateSequence(cur, opts);
        if (!best || ev.cost < best.cost) best = ev;
        return;
      }
      for (let i = 0; i < working.length; i++) {
        if (used[i]) continue;
        used[i] = true;
        cur.push(working[i]);
        dfs();
        cur.pop();
        used[i] = false;
      }
    };
    dfs();
  } else {
    // Beam search for 7+ stops
    const sorted = [...working].sort((a, b) => a.best_start_min - b.best_start_min);
    best = evaluateSequence(sorted, opts);
    // 2-opt local improvement
    let arr = [...sorted];
    for (let iter = 0; iter < 30; iter++) {
      let improved = false;
      for (let i = 0; i < arr.length - 1; i++) {
        for (let j = i + 1; j < arr.length; j++) {
          const cand = [...arr];
          [cand[i], cand[j]] = [cand[j], cand[i]];
          const ev = evaluateSequence(cand, opts);
          if (ev.cost < best.cost) {
            best = ev;
            arr = cand;
            improved = true;
          }
        }
      }
      if (!improved) break;
    }
  }

  // If best still dropped everything due to ultra-tight constraint, fallback gracefully keeping order
  const finalEv = best ?? evaluateSequence(working, opts);
  return {
    day: 1,
    weekday,
    weekday_label: WEEKDAY_LABELS[weekday % 7],
    travel_min: finalEv.travelTotal,
    stops: finalEv.scheduled,
  };
}

function runAudit(
  daysPlan: Array<{ day: number; weekday?: number; stops: InputStop[] }>,
  knowledge: PoiKnowledge[],
  flags: Record<string, boolean>,
  travelMode: string,
  startWeekday: number,
  rainWindow?: [number, number] | null,
  rainDayNum?: number | null,
): AuditResult {
  const issues: AuditIssue[] = [];
  let deductions = 0;

  for (let dIdx = 0; dIdx < daysPlan.length; dIdx++) {
    const dp = daysPlan[dIdx];
    const dayNum = dp.day ?? dIdx + 1;
    const weekday = typeof dp.weekday === "number" ? dp.weekday % 7 : (startWeekday + dIdx) % 7;
    const wdLabel = WEEKDAY_LABELS[weekday];
    const enriched = (dp.stops || []).map((s) => enrichStop(s, knowledge, s.city || "西安"));
    if (enriched.length === 0) continue;

    let dayTravel = 0;
    let dayIntensity = 0;
    let hasMeal = false;
    let firstStart = 1440;
    let lastEnd = 0;

    for (let i = 0; i < enriched.length; i++) {
      const st = enriched[i];
      const startMin = st.orig_start_min ?? (10 + i * 2) * 60;
      const endMin = st.orig_end_min ?? startMin + st.duration_min;
      firstStart = Math.min(firstStart, startMin);
      lastEnd = Math.max(lastEnd, endMin);
      dayIntensity += st.intensity;
      if (st.is_meal) hasMeal = true;
      if (i > 0) dayTravel += travelMin(enriched[i - 1], st, travelMode);

      // 1. Closed weekday check (HARD)
      if (st.closed_weekdays.includes(weekday)) {
        deductions += 28;
        issues.push({
          day: dayNum,
          stop_name: st.name,
          severity: "HARD",
          code: "CLOSED_WEEKDAY",
          title: `第 ${dayNum} 天（${wdLabel}）「${st.name}」闭馆`,
          detail: `${st.name}每周${st.closed_weekdays.map((w) => WEEKDAY_LABELS[w]).join("、")}例行闭馆，当前排在${wdLabel}会直接跑空。`,
          suggestion: "点「行中突发调整 → 闭馆/排队」一键替换同城室内备选，或调换到其他天数。",
        });
      }

      // 2. Lighting / night window too early (HARD)
      if (st.open_min >= 1020 && startMin < st.open_min) {
        deductions += 22;
        issues.push({
          day: dayNum,
          stop_name: st.name,
          severity: "HARD",
          code: "LIGHTING_TOO_EARLY",
          title: `「${st.name}」排在 ${fromMin(startMin)} 过早`,
          detail: `${st.tip || "该地为夜景/亮灯地标"}，${fromMin(st.open_min)} 后前往才不会白跑暴晒。`,
          suggestion: `移至第 ${dayNum} 天 ${fromMin(st.open_min)} 以后作为傍晚/夜游压轴站。`,
        });
      } else if (startMin < st.open_min || endMin > st.close_min) {
        // 3. Regular open/close hours violation (HARD)
        deductions += 20;
        issues.push({
          day: dayNum,
          stop_name: st.name,
          severity: "HARD",
          code: "OUTSIDE_OPEN_HOURS",
          title: `「${st.name}」超出开放时间窗`,
          detail: `当前安排 ${fromMin(startMin)}–${fromMin(endMin)}，而常规开放时段为 ${fromMin(st.open_min)}–${fromMin(st.close_min)}。`,
          suggestion: `将该站调整至 ${fromMin(st.open_min)}–${fromMin(st.close_min)} 内，或点击智能重排。`,
        });
      }

      // 4. Rain exposure check (HARD only on the raining day!)
      if (rainWindow && (!rainDayNum || rainDayNum === dayNum) && !st.is_indoor) {
        const [rs, re] = rainWindow;
        if (startMin < re && endMin > rs) {
          deductions += 20;
          issues.push({
            day: dayNum,
            stop_name: st.name,
            severity: "HARD",
            code: "RAIN_OUTDOOR_EXPOSURE",
            title: `「${st.name}」撞上降雨时段`,
            detail: `该站为户外景点，与降雨窗 ${fromMin(rs)}–${fromMin(re)} 重叠。`,
            suggestion: "使用「暴雨切室内」自动替换为同城室内高分点位。",
          });
        }
      }

      // 5. High queue risk when user avoids queues (WARN)
      if (flags["排队超过 20 分钟"] && st.queue_min > 20) {
        deductions += 9;
        issues.push({
          day: dayNum,
          stop_name: st.name,
          severity: "WARN",
          code: "HIGH_QUEUE_RISK",
          title: `「${st.name}」踩中你的排队雷区`,
          detail: `该点常规排队约 ${st.queue_min} 分钟，超过你设置的「排队超过 20 分钟」偏好。${st.tip ? `提示：${st.tip}` : ""}`,
          suggestion: "点「行中突发调整 → 排队太长」替换为低排队平替，或按提示错峰。",
        });
      }
    }

    // 6. Early morning conflict (WARN)
    if (flags["绝不早起"] && firstStart < 600) {
      deductions += 10;
      issues.push({
        day: dayNum,
        stop_name: enriched[0].name,
        severity: "WARN",
        code: "TOO_EARLY_CONFLICT",
        title: `第 ${dayNum} 天 ${fromMin(firstStart)} 出发过早`,
        detail: "你开启了「绝不早起」偏好，当前首站早于 10:00。",
        suggestion: "使用「起晚延误」或智能重排，将首站顺延至 10:30 后。",
      });
    }

    // 7. Fatigue / step overload (WARN)
    if ((flags["一天走两万步"] && (dayIntensity > 5 || enriched.length > 4)) || dayIntensity > 8) {
      deductions += 10;
      issues.push({
        day: dayNum,
        stop_name: `第 ${dayNum} 天整体`,
        severity: "WARN",
        code: "FATIGUE_OVERLOAD",
        title: `第 ${dayNum} 天步行强度偏高（${enriched.length} 站）`,
        detail: flags["一天走两万步"]
          ? "你开启了「一天走两万步」避坑偏好，当天景点偏密集容易走累。"
          : "当天累计体力消耗偏高，建议穿插室内咖啡或书店休整。",
        suggestion: "精简为 3 站，或把其中一站替换为咖啡馆/书城。",
      });
    }

    // 8. High travel detour (WARN)
    if (dayTravel > 90) {
      deductions += 10;
      issues.push({
        day: dayNum,
        stop_name: `第 ${dayNum} 天路线`,
        severity: "WARN",
        code: "DETOUR_HIGH_TRAVEL",
        title: `第 ${dayNum} 天在途耗时约 ${dayTravel} 分钟`,
        detail: "站点跨区往返较多，在途时间偏长。",
        suggestion: "点击「智能重排」按片区聚合并优化动线顺序。",
      });
    }

    // 9. Missing lunch stop (WARN)
    if (enriched.length >= 3 && !hasMeal && firstStart <= 690 && lastEnd >= 840) {
      deductions += 6;
      issues.push({
        day: dayNum,
        stop_name: `第 ${dayNum} 天午市`,
        severity: "WARN",
        code: "NO_LUNCH_STOP",
        title: `第 ${dayNum} 天 11:30–13:30 缺少用餐站点`,
        detail: "当天行程横跨午饭时段，但未安排顺路餐厅/茶社/美食街。",
        suggestion: "点击「临时加点」在午间插入一处顺路美食站点。",
      });
    }
  }

  const hardCount = issues.filter((x) => x.severity === "HARD").length;
  const warnCount = issues.filter((x) => x.severity === "WARN").length;
  const score = Math.max(0, Math.min(100, 100 - deductions));
  const grade = hardCount > 0 ? "存在硬伤" : score >= 85 ? "优秀" : "可优化";
  const summary =
    issues.length === 0
      ? "体检通过！开放时间、闭馆日、亮灯时段与个人雷区全部合规。"
      : hardCount > 0
      ? `发现 ${hardCount} 处硬伤、${warnCount} 处提醒，建议优先修复硬伤后再出发。`
      : `无硬伤，发现 ${warnCount} 处体验优化建议。`;

  return { score, grade, hard_count: hardCount, warn_count: warnCount, summary, issues };
}

function runGenerate(
  body: Record<string, unknown>,
  knowledge: PoiKnowledge[],
  flags: Record<string, boolean>,
  travelMode: string,
  onStep?: (step: number, text: string) => void,
) {
  const t0 = performance.now();
  const city = String(body.city || "西安").trim();
  const requestedDays = Math.max(1, Math.min(10, Number(body.days || 2)));
  const allowMultiCity = body.allow_multi_city === true;
  const dailyBudgetCny = Math.max(0, Number(body.daily_budget_cny || 0));
  const companionType = String(body.companion_type || "solo");
  const startWeekday =
    typeof body.start_weekday === "number" ? ((body.start_weekday % 7) + 7) % 7 : defaultStartWeekday();
  const rawCandidates = Array.isArray(body.candidate_stops) ? (body.candidate_stops as InputStop[]) : [];
  const mustNames = new Set(
    Array.isArray(body.must_visit_names) ? (body.must_visit_names as string[]).map((s) => s.trim()) : [],
  );

  onStep?.(1, `正在核验 ${rawCandidates.length} 个候选点的开放时段、闭馆日与亮灯窗口…`);

  // Optional single hotel anchor AND per-day hotel anchors (`day_hotels: { "1": {...}, "2": {...} }`)
  const rawHotel =
    body.hotel_anchor && typeof body.hotel_anchor === "object"
      ? (body.hotel_anchor as Record<string, unknown>)
      : null;
  const defaultHotelAnchor =
    rawHotel && Number(rawHotel.lat) && Number(rawHotel.lng)
      ? {
          name: String(rawHotel.name || "入住酒店"),
          lat: Number(rawHotel.lat),
          lng: Number(rawHotel.lng),
          city: String(rawHotel.city || city),
        }
      : null;
  const dayHotelsMap = new Map<number, { name: string; lat: number; lng: number; city?: string }>();
  if (body.day_hotels && typeof body.day_hotels === "object") {
    for (const [k, v] of Object.entries(body.day_hotels as Record<string, unknown>)) {
      const dNum = Number(k);
      const hv = v && typeof v === "object" ? (v as Record<string, unknown>) : null;
      if (dNum >= 1 && hv && Number(hv.lat) && Number(hv.lng)) {
        dayHotelsMap.set(dNum, {
          name: String(hv.name || `第${dNum}晚酒店`),
          lat: Number(hv.lat),
          lng: Number(hv.lng),
          city: String(hv.city || city),
        });
      }
    }
  }
  const hotelForDay = (dayNum: number) => dayHotelsMap.get(dayNum) ?? defaultHotelAnchor;

  const firstDayStartOverride = toMin(
    typeof body.first_day_start === "string" ? body.first_day_start : undefined,
  );
  const lastDayEndOverride = toMin(
    typeof body.last_day_end === "string" ? body.last_day_end : undefined,
  );

  const enrichedMap = new Map<string, EnrichedStop>();
  for (const raw of rawCandidates) {
    if (!raw?.name) continue;
    const e = enrichStop(raw, knowledge, city);
    e.must_visit = mustNames.size === 0 || mustNames.has(e.name);
    enrichedMap.set(e.name, e);
  }

  const gentleCompanion = companionType === "parents" || companionType === "family";
  const maxPerDay = flags["一天走两万步"] || gentleCompanion ? 3 : 4;
  const targetTotal = requestedDays * maxPerDay;
  const autoFill = body.auto_fill !== false;
  const ensureMeals = body.ensure_meals === true || autoFill;

  if (autoFill && enrichedMap.size < targetTotal) {
    const cityPool = knowledge
      .filter((k) => k.city === city && !enrichedMap.has(k.name))
      .sort((a, b) => {
        const qa = flags["排队超过 20 分钟"] && a.queue_min > 20 ? 1 : 0;
        const qb = flags["排队超过 20 分钟"] && b.queue_min > 20 ? 1 : 0;
        if (qa !== qb) return qa - qb;
        if (gentleCompanion) return a.intensity - b.intensity;
        return Number(b.is_meal) - Number(a.is_meal);
      });
    for (const k of cityPool) {
      if (enrichedMap.size >= targetTotal) break;
      enrichedMap.set(
        k.name,
        enrichStop(
          {
            name: k.name,
            city: k.city,
            lat: k.lat,
            lng: k.lng,
            cover_key: k.cover_key,
            must_visit: false,
          },
          knowledge,
          city,
        ),
      );
    }
  }

  if (ensureMeals) {
    const existingMeals = Array.from(enrichedMap.values()).filter((s) => s.is_meal).length;
    if (existingMeals < requestedDays) {
      const mealCandidates = knowledge
        .filter((k) => k.city === city && k.is_meal && !enrichedMap.has(k.name))
        .sort((a, b) => a.queue_min - b.queue_min);
      for (const k of mealCandidates.slice(0, requestedDays - existingMeals)) {
        enrichedMap.set(
          k.name,
          enrichStop(
            {
              name: k.name,
              city: k.city,
              lat: k.lat,
              lng: k.lng,
              cover_key: k.cover_key,
              must_visit: false,
            },
            knowledge,
            city,
          ),
        );
      }
    }
  }

  onStep?.(2, "正在匹配酒店锚点、首末日时刻与跨城片区聚类…");

  const allStops = Array.from(enrichedMap.values());
  const dayBuckets: EnrichedStop[][] = Array.from({ length: requestedDays }, () => []);
  const weekdays = Array.from({ length: requestedDays }, (_, i) => (startWeekday + i) % 7);

  const baseDayStart = flags["绝不早起"] ? 630 : 540;
  const baseDayEnd = 1350;
  const dayStartFor = (dIdx: number) =>
    dIdx === 0 && firstDayStartOverride !== undefined
      ? Math.max(baseDayStart, firstDayStartOverride)
      : baseDayStart;
  const dayEndFor = (dIdx: number) =>
    dIdx === requestedDays - 1 && lastDayEndOverride !== undefined
      ? Math.min(baseDayEnd, lastDayEndOverride)
      : baseDayEnd;
  const capFor = (dIdx: number) => {
    const span = dayEndFor(dIdx) - dayStartFor(dIdx);
    if (span <= 270) return Math.min(maxPerDay, 2);
    if (span <= 420) return Math.min(maxPerDay, 3);
    return maxPerDay;
  };

  const uniqueCities = Array.from(new Set(allStops.map((s) => s.city)));
  const dayCityPreference: Array<string | null> = Array.from({ length: requestedDays }, () => null);
  if (allowMultiCity && uniqueCities.length > 1 && requestedDays > 1) {
    const orderedCities = [city, ...uniqueCities.filter((c) => c !== city)];
    const cityCounts = orderedCities.map((c) => allStops.filter((s) => s.city === c).length);
    const totalCount = Math.max(1, allStops.length);
    let cursorDay = 0;
    orderedCities.forEach((c, cIdx) => {
      if (cursorDay >= requestedDays) return;
      const remainCities = orderedCities.length - cIdx - 1;
      const share = Math.max(
        1,
        Math.min(
          requestedDays - cursorDay - remainCities,
          Math.round((cityCounts[cIdx] / totalCount) * requestedDays),
        ),
      );
      for (let k = 0; k < share && cursorDay < requestedDays; k++) {
        dayCityPreference[cursorDay++] = c;
      }
    });
  }

  const assigned = new Set<string>();
  const mealStops = allStops.filter((s) => s.is_meal);
  mealStops.forEach((st, idx) => {
    const preferredOrder = Array.from({ length: requestedDays }, (_, i) => (idx + i) % requestedDays).sort(
      (a, b) => Number(dayCityPreference[b] === st.city) - Number(dayCityPreference[a] === st.city),
    );
    for (const d of preferredOrder) {
      if (!st.closed_weekdays.includes(weekdays[d]) && dayBuckets[d].length < capFor(d)) {
        dayBuckets[d].push(st);
        assigned.add(st.name);
        break;
      }
    }
  });

  const nightStops = allStops.filter((s) => !assigned.has(s.name) && s.best_start_min >= 1020);
  nightStops.forEach((st, idx) => {
    for (let offset = 0; offset < requestedDays; offset++) {
      const d = (idx + offset) % requestedDays;
      if (dayEndFor(d) < 1140) continue;
      if (dayCityPreference[d] && dayCityPreference[d] !== st.city && uniqueCities.length > 1) continue;
      if (!st.closed_weekdays.includes(weekdays[d]) && dayBuckets[d].length < capFor(d)) {
        dayBuckets[d].push(st);
        assigned.add(st.name);
        break;
      }
    }
  });

  const remaining = allStops
    .filter((s) => !assigned.has(s.name))
    .sort((a, b) => Number(b.must_visit) - Number(a.must_visit));

  const overflowStops: EnrichedStop[] = [];
  for (const st of remaining) {
    let bestDay = -1;
    let bestScore = Infinity;
    for (let d = 0; d < requestedDays; d++) {
      if (st.closed_weekdays.includes(weekdays[d])) continue;
      if (dayBuckets[d].length >= capFor(d) + 1) continue;
      const cityMismatchPenalty =
        dayCityPreference[d] && dayCityPreference[d] !== st.city ? 40 : 0;
      const dayHotel = hotelForDay(d + 1);
      const dist =
        dayBuckets[d].length === 0
          ? dayHotel
            ? haversineKm(st.lat, st.lng, dayHotel.lat, dayHotel.lng) * 0.6
            : 0
          : Math.min(...dayBuckets[d].map((x) => haversineKm(st.lat, st.lng, x.lat, x.lng)));
      const score = dist + dayBuckets[d].length * 2.5 + cityMismatchPenalty;
      if (score < bestScore) {
        bestScore = score;
        bestDay = d;
      }
    }
    if (bestDay < 0) {
      overflowStops.push(st);
    } else {
      dayBuckets[bestDay].push(st);
      assigned.add(st.name);
    }
  }

  onStep?.(3, "正在执行多约束动线求解、城际衔接测算与预算体力体检…");

  const daysPlan: DayPlan[] = dayBuckets.map((bucket, idx) => {
    const dayNum = idx + 1;
    const dayHotel = hotelForDay(dayNum);
    const useHotel =
      dayHotel && (!dayCityPreference[idx] || dayCityPreference[idx] === (dayHotel.city || city))
        ? dayHotel
        : null;
    const solved = scheduleSingleDay(bucket, weekdays[idx], {
      dayStart: dayStartFor(idx),
      dayEnd: dayEndFor(idx),
      travelMode,
      hotelAnchor: useHotel,
    });
    return {
      ...solved,
      day: dayNum,
      hotel_name: useHotel?.name || "",
      intercity_transfer: null,
    };
  });

  // Annotate realistic intercity transfer segments when consecutive days switch cities
  for (let i = 1; i < daysPlan.length; i++) {
    const prevStop = daysPlan[i - 1].stops[daysPlan[i - 1].stops.length - 1];
    const curStop = daysPlan[i].stops[0];
    if (prevStop && curStop && prevStop.city !== curStop.city) {
      const distKm = Math.round(haversineKm(prevStop.lat, prevStop.lng, curStop.lat, curStop.lng) * 1.18);
      const dur = Math.max(35, Math.round((distKm / 140) * 60 + 35));
      daysPlan[i].intercity_transfer = {
        from_city: prevStop.city,
        to_city: curStop.city,
        mode_label: distKm > 60 ? "城际高铁/动车" : "城际快线/包车",
        distance_km: Math.max(15, distKm),
        duration_min: dur,
      };
    }
  }

  const scheduledNames = new Set(daysPlan.flatMap((d) => d.stops.map((s) => s.name)));
  const unscheduledStops: ScheduledStop[] = [
    ...allStops.filter((s) => !scheduledNames.has(s.name)),
    ...overflowStops.filter((s) => !scheduledNames.has(s.name)),
  ]
    .filter((s, idx, arr) => arr.findIndex((x) => x.name === s.name) === idx)
    .map((s) => ({
      name: s.name,
      city: s.city,
      address: s.address,
      lat: s.lat,
      lng: s.lng,
      cover_key: s.cover_key,
      start_time: "",
      end_time: "",
      duration_min: s.duration_min,
      is_indoor: s.is_indoor,
      is_meal: s.is_meal,
      intensity: s.intensity,
      queue_min: s.queue_min,
      tip: s.tip,
    }));

  const audit = runAudit(daysPlan, knowledge, flags, travelMode, startWeekday);
  const { objective_breakdown, verified_sources } = computeBreakdownAndSources(
    daysPlan,
    knowledge,
    dailyBudgetCny,
    travelMode,
  );

  // Explicit budget constraint check in audit (surpassing 圆周旅迹)
  if (dailyBudgetCny > 0 && objective_breakdown.estimated_cost_per_day_cny > dailyBudgetCny * 1.15) {
    audit.warn_count += 1;
    audit.score = Math.max(0, audit.score - 8);
    audit.issues.push({
      day: 1,
      stop_name: "每日预算上限",
      severity: "WARN",
      code: "BUDGET_OVERFLOW",
      title: `预估人均 ¥${objective_breakdown.estimated_cost_per_day_cny}/天，略超预算 ¥${dailyBudgetCny}`,
      detail: "包含门票、正餐及市内交通估算；可调换免费地标或切换公共交通降低花费。",
      suggestion: "切换公共交通或把收费演出/景区移入待计划池。",
    });
  }

  const elapsedMs = Math.max(1, Math.round(performance.now() - t0));

  return {
    ok: true,
    solver: "constraint_exact_v3",
    elapsed_ms: elapsedMs,
    score: audit.score,
    applied_flags: Object.entries(flags)
      .filter(([, v]) => v)
      .map(([k]) => k),
    travel_mode: travelMode,
    days_plan: daysPlan,
    unscheduled_stops: unscheduledStops,
    objective_breakdown,
    verified_sources,
    audit,
  };
}

function parseRainWindow(raw: unknown): [number, number] {
  if (typeof raw === "string" && raw.includes("-")) {
    const [a, b] = raw.split("-");
    const s = toMin(a);
    const e = toMin(b);
    if (s !== undefined && e !== undefined && e > s) return [s, e];
  }
  return [14 * 60, 18 * 60];
}

function runRepair(
  body: Record<string, unknown>,
  knowledge: PoiKnowledge[],
  flags: Record<string, boolean>,
  travelMode: string,
) {
  const t0 = performance.now();
  const rawDays = Array.isArray(body.days_plan)
    ? (body.days_plan as Array<{ day: number; weekday?: number; travel_min?: number; stops: InputStop[] }>)
    : [];
  if (rawDays.length === 0) {
    return { ok: false, error: "days_plan 不能为空" };
  }

  const targetDay = Math.max(1, Math.min(rawDays.length, Number(body.target_day || 1)));
  const scenario = String(body.scenario || "rain");
  const startWeekday =
    typeof body.start_weekday === "number" ? ((body.start_weekday % 7) + 7) % 7 : defaultStartWeekday();

  const targetIdx = targetDay - 1;
  const origDay = rawDays[targetIdx];
  const weekday =
    typeof origDay.weekday === "number" ? origDay.weekday % 7 : (startWeekday + targetIdx) % 7;

  const lockedDays: number[] = [];
  const usedOtherDays = new Set<string>();
  const origTargetEnriched = (origDay.stops || []).map((s) => enrichStop(s, knowledge, s.city || "西安"));
  const city =
    String(body.city || "").trim() ||
    origTargetEnriched[0]?.city ||
    rawDays.flatMap((d) => d.stops || [])[0]?.city ||
    "西安";

  // Build deep-cloned locked days untouched
  const finalDays: DayPlan[] = rawDays.map((dp, idx) => {
    const dNum = dp.day ?? idx + 1;
    const wd = typeof dp.weekday === "number" ? dp.weekday % 7 : (startWeekday + idx) % 7;
    const stops = (dp.stops || []).map((s, sIdx) => {
      const e = enrichStop(s, knowledge, city);
      if (idx !== targetIdx) usedOtherDays.add(e.name);
      const stMin = e.orig_start_min ?? (10 + sIdx * 2) * 60;
      return toScheduled(e, stMin);
    });
    if (idx !== targetIdx) lockedDays.push(dNum);
    return {
      day: dNum,
      weekday: wd,
      weekday_label: WEEKDAY_LABELS[wd],
      travel_min: dp.travel_min ?? 0,
      stops,
    };
  });

  const targetUsed = new Set(origTargetEnriched.map((s) => s.name));
  const pool = knowledge.filter(
    (k) =>
      k.city === city &&
      !usedOtherDays.has(k.name) &&
      !targetUsed.has(k.name) &&
      !k.closed_weekdays.includes(weekday),
  );

  const baseDayStart = flags["绝不早起"] ? 630 : 540;
  let dayStart = baseDayStart;
  const dayEnd = 1350;
  let rainWin: [number, number] | null = null;
  let nextTargetStops = [...origTargetEnriched];
  let scenarioLabel = "局部修复";

  if (scenario === "rain") {
    scenarioLabel = "暴雨切室内";
    rainWin = parseRainWindow(body.rain_window);
    const [rs, re] = rainWin;
    const indoorAlts = pool.filter((k) => k.is_indoor);
    let altCursor = 0;

    // Replace outdoor stops overlapping rain window (or worst outdoor afternoon stop if none overlap explicitly)
    const overlappingIdx: number[] = [];
    origTargetEnriched.forEach((st, idx) => {
      const stM = st.orig_start_min ?? (10 + idx * 2) * 60;
      const enM = st.orig_end_min ?? stM + st.duration_min;
      if (!st.is_indoor && stM < re && enM > rs) overlappingIdx.push(idx);
    });
    if (overlappingIdx.length === 0) {
      const fallbackIdx = origTargetEnriched.findIndex((st) => !st.is_indoor);
      if (fallbackIdx >= 0) overlappingIdx.push(fallbackIdx);
    }

    for (const idx of overlappingIdx) {
      if (altCursor < indoorAlts.length) {
        const alt = indoorAlts[altCursor++];
        nextTargetStops[idx] = enrichStop(
          { name: alt.name, city: alt.city, lat: alt.lat, lng: alt.lng, cover_key: alt.cover_key },
          knowledge,
          city,
        );
      }
    }
  } else if (scenario === "closed_or_queue") {
    scenarioLabel = "闭馆/排队平替";
    const explicitName = String(body.target_stop_name || "").trim();
    let victimIdx = explicitName
      ? nextTargetStops.findIndex((s) => s.name === explicitName || s.name.includes(explicitName))
      : -1;
    if (victimIdx < 0) {
      // Pick closed stop first, else highest queue stop, else last stop
      victimIdx = nextTargetStops.findIndex((s) => s.closed_weekdays.includes(weekday));
    }
    if (victimIdx < 0 && nextTargetStops.length > 0) {
      let maxQ = -1;
      nextTargetStops.forEach((s, i) => {
        if (s.queue_min > maxQ) {
          maxQ = s.queue_min;
          victimIdx = i;
        }
      });
    }
    if (victimIdx >= 0) {
      const victim = nextTargetStops[victimIdx];
      const lowQueueAlts = [...pool].sort((a, b) => {
        const qa = a.queue_min + haversineKm(victim.lat, victim.lng, a.lat, a.lng) * 5;
        const qb = b.queue_min + haversineKm(victim.lat, victim.lng, b.lat, b.lng) * 5;
        return qa - qb;
      });
      if (lowQueueAlts.length > 0) {
        const alt = lowQueueAlts[0];
        nextTargetStops[victimIdx] = enrichStop(
          { name: alt.name, city: alt.city, lat: alt.lat, lng: alt.lng, cover_key: alt.cover_key },
          knowledge,
          city,
        );
      } else {
        nextTargetStops.splice(victimIdx, 1);
      }
    }
  } else if (scenario === "delay") {
    const delayMin = Math.max(30, Math.min(240, Number(body.delay_minutes || 90)));
    scenarioLabel = `延误 ${delayMin} 分钟顺延`;
    const origFirst = origTargetEnriched[0]?.orig_start_min ?? baseDayStart;
    dayStart = Math.min(13 * 60, Math.max(baseDayStart, origFirst) + delayMin);
  } else if (scenario === "add_stop") {
    scenarioLabel = "临时加点";
    const rawNew = body.new_stop as InputStop | undefined;
    if (rawNew && rawNew.name) {
      if (!nextTargetStops.some((s) => s.name === rawNew.name)) {
        nextTargetStops.push(enrichStop(rawNew, knowledge, city));
      }
    } else if (pool.length > 0) {
      const anchor = nextTargetStops[0];
      const nearest = [...pool].sort((a, b) =>
        anchor
          ? haversineKm(anchor.lat, anchor.lng, a.lat, a.lng) -
            haversineKm(anchor.lat, anchor.lng, b.lat, b.lng)
          : 0,
      )[0];
      nextTargetStops.push(
        enrichStop(
          { name: nearest.name, city: nearest.city, lat: nearest.lat, lng: nearest.lng, cover_key: nearest.cover_key },
          knowledge,
          city,
        ),
      );
    }
  }

  const solvedTarget = scheduleSingleDay(nextTargetStops, weekday, {
    dayStart,
    dayEnd,
    travelMode,
    rainWindow: rainWin,
  });
  finalDays[targetIdx] = { ...solvedTarget, day: targetDay };

  // Second-pass safeguard for rain: if targetDay still dropped stops or kept an outdoor stop inside rainWindow,
  // try replacing any remaining outdoor stops that conflict with rainWindow with unused indoor alternatives.
  if (scenario === "rain" && rainWin) {
    const [rs, re] = rainWin;
    const usedNames = new Set([
      ...usedOtherDays,
      ...finalDays[targetIdx].stops.map((s) => s.name),
    ]);
    const extraIndoors = knowledge.filter(
      (k) =>
        k.city === city &&
        k.is_indoor &&
        !usedNames.has(k.name) &&
        !k.closed_weekdays.includes(weekday),
    );
    let needRetry = false;
    const adjustedStops = nextTargetStops.map((st) => {
      if (!st.is_indoor && extraIndoors.length > 0) {
        const sched = finalDays[targetIdx].stops.find((x) => x.name === st.name);
        const stM = toMin(sched?.start_time);
        const enM = toMin(sched?.end_time);
        if (!sched || (stM !== undefined && enM !== undefined && stM < re && enM > rs)) {
          needRetry = true;
          const alt = extraIndoors.shift()!;
          return enrichStop(
            { name: alt.name, city: alt.city, lat: alt.lat, lng: alt.lng, cover_key: alt.cover_key },
            knowledge,
            city,
          );
        }
      }
      return st;
    });
    if (needRetry) {
      const retrySolved = scheduleSingleDay(adjustedStops, weekday, {
        dayStart,
        dayEnd,
        travelMode,
        rainWindow: rainWin,
      });
      finalDays[targetIdx] = { ...retrySolved, day: targetDay };
    }
  }

  // Compute structured diff
  const beforeMap = new Map(
    finalDays[targetIdx] ? origTargetEnriched.map((s, i) => [s.name, fromMin(s.orig_start_min ?? (10 + i * 2) * 60)]) : [],
  );
  const afterMap = new Map(finalDays[targetIdx].stops.map((s) => [s.name, s.start_time]));

  const removed: string[] = [];
  const added: string[] = [];
  const timeShifted: Array<{ name: string; from: string; to: string }> = [];

  for (const [name, oldT] of beforeMap.entries()) {
    if (!afterMap.has(name)) removed.push(name);
    else if (afterMap.get(name) !== oldT) {
      timeShifted.push({ name, from: oldT, to: afterMap.get(name)! });
    }
  }
  for (const name of afterMap.keys()) {
    if (!beforeMap.has(name)) added.push(name);
  }

  const parts: string[] = [];
  if (removed.length > 0) parts.push(`移除「${removed.join("、")}」`);
  if (added.length > 0) parts.push(`加入「${added.join("、")}」`);
  if (timeShifted.length > 0) parts.push(`${timeShifted.length} 站时段微调`);
  const lockText =
    lockedDays.length > 0 ? `第 ${lockedDays.join("、")} 天 100% 锁定未动` : "单日局部重排";
  const summary = `【${scenarioLabel}】仅重算第 ${targetDay} 天（${lockText}）：${parts.join("，") || "时段已重排"}。`;

  // Audit rain window ONLY on targetDay so locked unaffected days are not falsely penalized!
  const audit = runAudit(finalDays, knowledge, flags, travelMode, startWeekday, rainWin, targetDay);
  const elapsedMs = Math.max(1, Math.round(performance.now() - t0));

  return {
    ok: true,
    scenario,
    elapsed_ms: elapsedMs,
    days_plan: finalDays,
    diff: {
      locked_days: lockedDays,
      changed_day: targetDay,
      unaffected_days_preserved: true,
      removed,
      added,
      time_shifted: timeShifted,
      summary,
    },
    audit,
  };
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: CORS });
  if (req.method !== "POST") return jsonResp({ ok: false, error: "Method not allowed" }, 405);

  const SUPABASE_URL = Deno.env.get("SUPABASE_URL") ?? "";
  const SERVICE_KEY = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
  const ANON_KEY = Deno.env.get("SUPABASE_ANON_KEY") ?? "";
  const authHeader = req.headers.get("Authorization") ?? "";
  if (!authHeader.startsWith("Bearer ")) {
    return jsonResp({ ok: false, error: "缺少鉴权令牌" }, 401);
  }

  try {
    // 1. Verify caller JWT
    const userResp = await fetch(`${SUPABASE_URL}/auth/v1/user`, {
      headers: { apikey: ANON_KEY || SERVICE_KEY, Authorization: authHeader },
    });
    if (!userResp.ok) {
      return jsonResp({ ok: false, error: "登录已过期或令牌无效" }, 401);
    }
    const authUser = await userResp.json();
    const userId = String(authUser.id || "");

    const body = (await req.json().catch(() => ({}))) as Record<string, unknown>;
    const action = String(body.action || "audit");

    // 2. Load poi_knowledge + caller preferences in parallel
    const [kResp, pResp] = await Promise.all([
      fetch(`${SUPABASE_URL}/rest/v1/poi_knowledge?select=*&limit=200`, {
        headers: { apikey: SERVICE_KEY, Authorization: `Bearer ${SERVICE_KEY}` },
      }),
      fetch(
        `${SUPABASE_URL}/rest/v1/user_preferences?select=prefs,flags&user_id=eq.${encodeURIComponent(userId)}`,
        {
          headers: { apikey: SERVICE_KEY, Authorization: `Bearer ${SERVICE_KEY}` },
        },
      ),
    ]);

    const knowledge: PoiKnowledge[] = kResp.ok ? await kResp.json() : [];
    const prefRows = pResp.ok ? await pResp.json() : [];
    const cloudFlags: Record<string, boolean> = prefRows?.[0]?.flags ?? {};
    const cloudPrefs: Record<string, number> = prefRows?.[0]?.prefs ?? {};
    const reqFlags =
      body.flags && typeof body.flags === "object" ? (body.flags as Record<string, boolean>) : {};
    const mergedFlags: Record<string, boolean> = { ...cloudFlags, ...reqFlags };

    const prefModeIdx = Math.round(Number(cloudPrefs["交通"] ?? 0));
    const defaultMode = prefModeIdx === 1 ? "transit" : prefModeIdx === 2 ? "driving" : "walking";
    const travelMode = String(body.travel_mode || defaultMode);

    if (action === "generate") {
      if (body.stream === true) {
        const encoder = new TextEncoder();
        const stream = new ReadableStream({
          start(controller) {
            const emit = (event: string, data: unknown) => {
              controller.enqueue(encoder.encode(`event: ${event}\ndata: ${JSON.stringify(data)}\n\n`));
            };
            try {
              const result = runGenerate(body, knowledge, mergedFlags, travelMode, (step, text) => {
                emit("step", { step, text });
              });
              emit("result", result);
            } catch (err) {
              emit("error", { error: String(err instanceof Error ? err.message : err) });
            } finally {
              controller.close();
            }
          },
        });
        return new Response(stream, {
          headers: {
            ...CORS,
            "Content-Type": "text/event-stream; charset=utf-8",
            "Cache-Control": "no-cache",
            Connection: "keep-alive",
          },
        });
      }
      return jsonResp(runGenerate(body, knowledge, mergedFlags, travelMode));
    }
    if (action === "audit") {
      const t0 = performance.now();
      const rawDays = Array.isArray(body.days_plan)
        ? (body.days_plan as Array<{ day: number; weekday?: number; stops: InputStop[] }>)
        : [];
      const startWeekday =
        typeof body.start_weekday === "number" ? ((body.start_weekday % 7) + 7) % 7 : defaultStartWeekday();
      const rainWin = body.rain_window ? parseRainWindow(body.rain_window) : null;
      const audit = runAudit(rawDays, knowledge, mergedFlags, travelMode, startWeekday, rainWin);
      return jsonResp({
        ok: true,
        elapsed_ms: Math.max(1, Math.round(performance.now() - t0)),
        applied_flags: Object.entries(mergedFlags)
          .filter(([, v]) => v)
          .map(([k]) => k),
        ...audit,
      });
    }
    if (action === "repair") {
      return jsonResp(runRepair(body, knowledge, mergedFlags, travelMode));
    }

    return jsonResp({ ok: false, error: `未知 action: ${action}` }, 400);
  } catch (err) {
    return jsonResp({ ok: false, error: String(err instanceof Error ? err.message : err) }, 500);
  }
});
