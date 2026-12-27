import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "npm:@supabase/supabase-js@2.49.1";
import postgres from "npm:postgres@3.4.5";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Content-Type": "application/json; charset=utf-8",
};

function jsonResp(body: Record<string, unknown>, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: corsHeaders });
}

let cachedWebKey: string | null = null;

async function getTencentWebKey(): Promise<string> {
  const fromEnv = Deno.env.get("TENCENT_MAP_WEB_KEY")?.trim();
  if (fromEnv) return fromEnv;
  if (cachedWebKey) return cachedWebKey;

  const dbUrl = Deno.env.get("SUPABASE_DB_URL");
  if (!dbUrl) throw new Error("Missing SUPABASE_DB_URL for Vault lookup");

  const sql = postgres(dbUrl, { max: 1, prepare: false });
  try {
    const rows = await sql<{ decrypted_secret: string }[]>`
      select decrypted_secret from vault.decrypted_secrets
      where name = 'tencent_map_web_key'
      limit 1
    `;
    const secret = rows[0]?.decrypted_secret?.trim();
    if (!secret) throw new Error("tencent_map_web_key not found in Vault");
    cachedWebKey = secret;
    return secret;
  } finally {
    await sql.end({ timeout: 2 });
  }
}

function decompressPolyline(raw: number[] | undefined): [number, number][] {
  if (!Array.isArray(raw) || raw.length < 2) return [];
  const coors = raw.slice();
  for (let i = 2; i < coors.length; i++) {
    coors[i] = coors[i - 2] + coors[i] / 1_000_000;
  }
  const pts: [number, number][] = [];
  for (let i = 0; i + 1 < coors.length; i += 2) {
    pts.push([Number(coors[i].toFixed(6)), Number(coors[i + 1].toFixed(6))]);
  }
  if (pts.length <= 120) return pts;
  const step = Math.ceil(pts.length / 120);
  const sampled: [number, number][] = [];
  for (let i = 0; i < pts.length; i += step) sampled.push(pts[i]);
  const last = pts[pts.length - 1];
  if (sampled[sampled.length - 1] !== last) sampled.push(last);
  return sampled;
}

function haversineMeters(lat1: number, lng1: number, lat2: number, lng2: number): number {
  const R = 6371000;
  const toRad = (d: number) => (d * Math.PI) / 180;
  const dLat = toRad(lat2 - lat1);
  const dLng = toRad(lng2 - lng1);
  const a =
    Math.sin(dLat / 2) ** 2 +
    Math.cos(toRad(lat1)) * Math.cos(toRad(lat2)) * Math.sin(dLng / 2) ** 2;
  return Math.round(2 * R * Math.atan2(Math.sqrt(a), Math.sqrt(Math.max(0, 1 - a))));
}

function normalizeCity(raw: string): string {
  return raw.replace(/(省|市|特别行政区|自治区|自治州)$/, "").trim();
}

interface RouteResult {
  distance_meters: number;
  duration_minutes: number;
  mode: string;
  summary: string;
  polyline: [number, number][];
  from_cache: boolean;
}

async function computeSingleRoute(
  admin: ReturnType<typeof createClient>,
  key: string,
  oLat: number,
  oLng: number,
  dLat: number,
  dLng: number,
  rawMode: string,
): Promise<RouteResult> {
  const mode = ["walking", "driving", "transit", "bicycling"].includes(rawMode) ? rawMode : "walking";
  const cacheKey = `${oLat.toFixed(4)},${oLng.toFixed(4)}|${dLat.toFixed(4)},${dLng.toFixed(4)}|${mode}`;

  // 1. Check 7-day shared Postgres route_cache
  const cutoffIso = new Date(Date.now() - 7 * 86400 * 1000).toISOString();
  const { data: cached } = await admin
    .from("route_cache")
    .select("distance_meters,duration_minutes,summary,polyline,updated_at")
    .eq("cache_key", cacheKey)
    .gte("updated_at", cutoffIso)
    .maybeSingle();

  if (cached) {
    return {
      distance_meters: cached.distance_meters,
      duration_minutes: cached.duration_minutes,
      mode,
      summary: cached.summary ?? "",
      polyline: Array.isArray(cached.polyline) ? cached.polyline : [],
      from_cache: true,
    };
  }

  // 2. Call real Tencent WebServiceAPI Direction endpoint
  const params = new URLSearchParams({
    from: `${oLat},${oLng}`,
    to: `${dLat},${dLng}`,
    key,
  });
  const url = `https://apis.map.qq.com/ws/direction/v1/${mode}/?${params.toString()}`;
  let distanceMeters = 0;
  let durationMinutes = 0;
  let summary = "";
  let polyline: [number, number][] = [];

  try {
    const resp = await fetch(url);
    const data = await resp.json();
    if (data?.status === 0 && Array.isArray(data?.result?.routes) && data.result.routes.length > 0) {
      const r0 = data.result.routes[0];
      distanceMeters = Math.round(Number(r0.distance ?? 0));
      durationMinutes = Math.max(1, Math.round(Number(r0.duration ?? 0)));

      if (mode === "transit" && Array.isArray(r0.steps)) {
        const lines: string[] = [];
        const allPts: [number, number][] = [];
        for (const step of r0.steps) {
          if (step.mode === "WALKING" && Array.isArray(step.polyline)) {
            allPts.push(...decompressPolyline(step.polyline));
          } else if (step.mode === "TRANSIT" && Array.isArray(step.lines) && step.lines.length > 0) {
            const line = step.lines[0];
            if (line.title) lines.push(String(line.title));
            if (Array.isArray(line.polyline)) {
              allPts.push(...decompressPolyline(line.polyline));
            }
          }
        }
        polyline = allPts.length > 120 ? allPts.filter((_, idx) => idx % Math.ceil(allPts.length / 120) === 0) : allPts;
        summary = lines.length > 0 ? lines.join(" → ") : `公共交通约 ${durationMinutes} 分钟`;
      } else {
        polyline = decompressPolyline(r0.polyline);
        const modeLabel = mode === "walking" ? "步行" : mode === "driving" ? "驾车" : "骑行";
        const km = distanceMeters >= 1000 ? `${(distanceMeters / 1000).toFixed(1)} km` : `${distanceMeters} m`;
        summary = `${modeLabel} ${km} · 约 ${durationMinutes} 分钟`;
      }
    }
  } catch (err) {
    console.error("Tencent direction error:", err);
  }

  // Fallback if straight-line too close or API unavailable
  if (distanceMeters <= 0) {
    const straight = Math.max(120, haversineMeters(oLat, oLng, dLat, dLng));
    const factor = mode === "walking" ? 1.2 : mode === "driving" ? 1.32 : 1.38;
    const speed = mode === "walking" ? 1.3 : mode === "driving" ? 9.0 : 6.5;
    distanceMeters = Math.round(straight * factor);
    durationMinutes = Math.max(2, Math.round(distanceMeters / speed / 60));
    polyline = [[oLat, oLng], [dLat, dLng]];
    const modeLabel = mode === "walking" ? "步行" : mode === "driving" ? "驾车" : mode === "transit" ? "公交" : "骑行";
    const km = distanceMeters >= 1000 ? `${(distanceMeters / 1000).toFixed(1)} km` : `${distanceMeters} m`;
    summary = `${modeLabel} ${km} · 约 ${durationMinutes} 分钟`;
  }

  // 3. Persist in shared Postgres route_cache
  await admin.from("route_cache").upsert({
    cache_key: cacheKey,
    mode,
    origin_lat: oLat,
    origin_lng: oLng,
    dest_lat: dLat,
    dest_lng: dLng,
    distance_meters: distanceMeters,
    duration_minutes: durationMinutes,
    summary,
    polyline,
    updated_at: new Date().toISOString(),
  }, { onConflict: "cache_key" });

  return {
    distance_meters: distanceMeters,
    duration_minutes: durationMinutes,
    mode,
    summary,
    polyline,
    from_cache: false,
  };
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return jsonResp({ error: "Method not allowed" }, 405);

  const supabaseUrl = Deno.env.get("SUPABASE_URL") ?? "";
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
  const admin = createClient(supabaseUrl, serviceKey, {
    auth: { autoRefreshToken: false, persistSession: false },
  });

  let body: Record<string, unknown>;
  try {
    body = await req.json();
  } catch {
    return jsonResp({ error: "Invalid JSON body" }, 400);
  }

  const action = String(body.action ?? "").trim();
  const key = await getTencentWebKey();

  if (action === "poi_search") {
    const keyword = String(body.keyword ?? "").trim();
    if (!keyword) return jsonResp({ ok: true, items: [] });
    const region = normalizeCity(String(body.city ?? body.region ?? "").trim());
    const strictCity = body.strict_city !== false && region.length > 0;
    const lat = typeof body.lat === "number" ? body.lat : null;
    const lng = typeof body.lng === "number" ? body.lng : null;

    const params = new URLSearchParams({
      keyword,
      page_size: "15",
      key,
    });
    if (region) {
      params.set("region", region);
      // strict_city=true locks Tencent suggestion strictly inside the target city!
      params.set("region_fix", strictCity ? "1" : "0");
    }
    // Never pass a user's physical GPS from another city when strictCity is enabled!
    if (!strictCity && lat !== null && lng !== null) {
      params.set("location", `${lat},${lng}`);
    }

    const resp = await fetch(`https://apis.map.qq.com/ws/place/v1/suggestion?${params.toString()}`);
    const data = await resp.json();
    if (data?.status !== 0) {
      return jsonResp({ ok: false, error: data?.message ?? "POI 搜索失败", status: data?.status }, 502);
    }

    const rawList = Array.isArray(data.data) ? data.data : [];
    const mapped = rawList.map((p: Record<string, unknown>) => {
      const loc = (p.location ?? {}) as Record<string, unknown>;
      const pLat = Number(loc.lat ?? 0);
      const pLng = Number(loc.lng ?? 0);
      const itemCity = normalizeCity(String(p.city ?? region));
      const dist = lat !== null && lng !== null && pLat !== 0
        ? haversineMeters(lat, lng, pLat, pLng)
        : (typeof p._distance === "number" ? Math.round(p._distance) : null);
      return {
        id: String(p.id ?? ""),
        title: String(p.title ?? ""),
        address: String(p.address ?? ""),
        city: itemCity,
        district: String(p.district ?? ""),
        category: String(p.category ?? ""),
        lat: pLat,
        lng: pLng,
        distance_meters: dist,
      };
    }).filter((x: { title: string; lat: number; lng: number; city: string }) => {
      if (!x.title || x.lat === 0 || x.lng === 0) return false;
      if (strictCity && region && x.city && x.city !== region && !x.city.includes(region) && !region.includes(x.city)) {
        return false;
      }
      return true;
    });

    return jsonResp({ ok: true, items: mapped, strict_city: strictCity, region });
  }

  if (action === "city_hot_spots") {
    const region = normalizeCity(String(body.city ?? body.region ?? "").trim());
    if (!region) return jsonResp({ ok: false, error: "缺少城市名称 city" }, 400);
    const category = String(body.category ?? "all").trim().toLowerCase();
    const limit = Math.min(20, Math.max(4, Number(body.limit ?? 12)));
    const lat = typeof body.lat === "number" ? body.lat : null;
    const lng = typeof body.lng === "number" ? body.lng : null;

    const searchQueries: { kw: string; filter: string; tag: string }[] =
      category === "food"
        ? [{ kw: "美食街", filter: "category=美食", tag: "地道美食" }]
        : category === "indoor"
        ? [{ kw: "博物馆", filter: "category=旅游景点", tag: "室内逛馆" }]
        : category === "scenic"
        ? [{ kw: "风景名胜", filter: "category=旅游景点", tag: "必去景点" }]
        : [
            { kw: "景点", filter: "category=旅游景点", tag: "必去景点" },
            { kw: "美食街", filter: "", tag: "人气街区" },
          ];

    const seen = new Set<string>();
    const results: Record<string, unknown>[] = [];

    for (const qSpec of searchQueries) {
      const params = new URLSearchParams({
        keyword: qSpec.kw,
        boundary: `region(${region},0)`,
        page_size: "12",
        key,
      });
      if (qSpec.filter) params.set("filter", qSpec.filter);

      try {
        const resp = await fetch(`https://apis.map.qq.com/ws/place/v1/search?${params.toString()}`);
        const data = await resp.json();
        if (data?.status === 0 && Array.isArray(data.data)) {
          for (const p of data.data as Record<string, unknown>[]) {
            const title = String(p.title ?? "").trim();
            const loc = (p.location ?? {}) as Record<string, unknown>;
            const pLat = Number(loc.lat ?? 0);
            const pLng = Number(loc.lng ?? 0);
            const adInfo = (p.ad_info ?? {}) as Record<string, unknown>;
            const itemCity = normalizeCity(String(adInfo.city ?? region));
            if (!title || pLat === 0 || pLng === 0) continue;
            if (itemCity && itemCity !== region && !itemCity.includes(region) && !region.includes(itemCity)) continue;
            // Skip parking lots / ticket offices / entrances / toilets
            if (/(停车场|售票处|游客中心|检票口|出入口|卫生间|公厕|东门|西门|南门|北门|入口|出口)$/.test(title)) continue;
            const normKey = title.replace(/[\s·\-()（）]/g, "");
            if (seen.has(normKey)) continue;
            seen.add(normKey);

            const dist = lat !== null && lng !== null
              ? haversineMeters(lat, lng, pLat, pLng)
              : null;
            const cat = String(p.category ?? qSpec.tag);
            const district = String(adInfo.district ?? "");
            results.push({
              id: String(p.id ?? `hot_${region}_${results.length + 1}`),
              title,
              address: String(p.address ?? `${region}${district}`),
              city: region,
              district,
              category: cat.split(":")[0] || qSpec.tag,
              lat: pLat,
              lng: pLng,
              distance_meters: dist,
            });
            if (results.length >= limit) break;
          }
        }
      } catch (err) {
        console.error("city_hot_spots search error:", err);
      }
      if (results.length >= limit) break;
    }

    return jsonResp({ ok: true, city: region, category, items: results.slice(0, limit) });
  }

  if (action === "reverse_geocode") {
    const lat = Number(body.lat);
    const lng = Number(body.lng);
    if (!Number.isFinite(lat) || !Number.isFinite(lng)) {
      return jsonResp({ error: "缺少有效经纬度 lat/lng" }, 400);
    }
    const params = new URLSearchParams({
      location: `${lat},${lng}`,
      get_poi: "1",
      key,
    });
    const resp = await fetch(`https://apis.map.qq.com/ws/geocoder/v1/?${params.toString()}`);
    const data = await resp.json();
    if (data?.status !== 0) {
      return jsonResp({ ok: false, error: data?.message ?? "逆地理编码失败" }, 502);
    }
    const r = data.result ?? {};
    const ac = r.address_component ?? {};
    const formatted = r.formatted_addresses ?? {};
    return jsonResp({
      ok: true,
      city: normalizeCity(String(ac.city ?? ac.province ?? "")),
      district: String(ac.district ?? ""),
      address: String(r.address ?? ""),
      landmark: String(formatted.recommend ?? formatted.rough ?? r.address ?? ""),
      lat,
      lng,
    });
  }

  if (action === "route") {
    const oLat = Number(body.origin_lat);
    const oLng = Number(body.origin_lng);
    const dLat = Number(body.dest_lat);
    const dLng = Number(body.dest_lng);
    if (![oLat, oLng, dLat, dLng].every(Number.isFinite)) {
      return jsonResp({ error: "缺少有效起终点经纬度" }, 400);
    }
    const mode = String(body.mode ?? "walking").toLowerCase();
    const result = await computeSingleRoute(admin, key, oLat, oLng, dLat, dLng, mode);
    return jsonResp({ ok: true, ...result });
  }

  if (action === "batch_route") {
    const stops = Array.isArray(body.stops) ? body.stops : [];
    const mode = String(body.mode ?? "walking").toLowerCase();
    if (stops.length < 2) {
      return jsonResp({ ok: true, legs: [], total_distance_meters: 0, total_duration_minutes: 0, combined_polyline: [] });
    }
    const tasks: Promise<RouteResult>[] = [];
    for (let i = 0; i < stops.length - 1; i++) {
      const a = stops[i] as Record<string, unknown>;
      const b = stops[i + 1] as Record<string, unknown>;
      const rawLegMode = String(b.leg_mode ?? "").trim().toLowerCase();
      const legMode = rawLegMode === "taxi" ? "driving" : (rawLegMode || mode);
      tasks.push(computeSingleRoute(admin, key, Number(a.lat), Number(a.lng), Number(b.lat), Number(b.lng), legMode));
    }
    const legs = await Promise.all(tasks);
    const combined: [number, number][] = [];
    for (const leg of legs) {
      for (const pt of leg.polyline) combined.push(pt);
    }
    return jsonResp({
      ok: true,
      mode,
      legs,
      total_distance_meters: legs.reduce((s, l) => s + l.distance_meters, 0),
      total_duration_minutes: legs.reduce((s, l) => s + l.duration_minutes, 0),
      combined_polyline: combined,
    });
  }

  if (action === "viewport_posts") {
    const minLat = Number(body.min_lat);
    const maxLat = Number(body.max_lat);
    const minLng = Number(body.min_lng);
    const maxLng = Number(body.max_lng);
    let q = admin
      .from("explore_posts")
      .select("*")
      .eq("is_public", true)
      .order("created_at", { ascending: false })
      .limit(100);
    if ([minLat, maxLat, minLng, maxLng].every(Number.isFinite)) {
      q = q.gte("lat", minLat).lte("lat", maxLat).gte("lng", minLng).lte("lng", maxLng);
    }
    const { data: posts, error } = await q;
    if (error) return jsonResp({ ok: false, error: error.message }, 500);

    // 45m Snap-to-Spot clustering
    const buckets: { place: string; city: string; lat: number; lng: number; count: number; post_ids: string[] }[] = [];
    for (const p of posts ?? []) {
      const match = buckets.find((b) => haversineMeters(b.lat, b.lng, p.lat, p.lng) <= 45);
      if (match) {
        match.count += 1;
        match.post_ids.push(p.id);
      } else {
        buckets.push({ place: p.place, city: p.city, lat: p.lat, lng: p.lng, count: 1, post_ids: [p.id] });
      }
    }
    return jsonResp({ ok: true, posts: posts ?? [], buckets });
  }

  return jsonResp({ error: "未知 action，仅支持 poi_search / reverse_geocode / route / batch_route / viewport_posts" }, 400);
});
