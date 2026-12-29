import { allowsTrial, allowsPosts, petStyle, projectPublicProfile, rankMatch } from "./matching.ts";
import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "npm:@supabase/supabase-js@2.49.1";
import postgres from "npm:postgres@3.4.5";

const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

const DEEPSEEK_URL = "https://api.deepseek.com/v1/chat/completions";
const DEEPSEEK_MODEL = "deepseek-chat";

function jsonResp(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...CORS, "Content-Type": "application/json; charset=utf-8" },
  });
}

const secretCache = new Map<string, string>();

async function getVaultSecret(name: string, envFallback?: string): Promise<string> {
  if (envFallback) {
    const ev = Deno.env.get(envFallback)?.trim();
    if (ev) return ev;
  }
  const hit = secretCache.get(name);
  if (hit) return hit;

  const dbUrl = Deno.env.get("SUPABASE_DB_URL");
  if (!dbUrl) throw new Error("Missing SUPABASE_DB_URL for Vault lookup");
  const sql = postgres(dbUrl, { max: 1, prepare: false });
  try {
    const rows = await sql<{ decrypted_secret: string }[]>`
      select decrypted_secret from vault.decrypted_secrets
      where name = ${name}
      limit 1
    `;
    const secret = rows[0]?.decrypted_secret?.trim();
    if (!secret) throw new Error(`Secret ${name} not found in Vault`);
    secretCache.set(name, secret);
    return secret;
  } finally {
    await sql.end({ timeout: 2 });
  }
}

interface ChatMessage {
  role: "system" | "user" | "assistant";
  content: string;
}

async function callDeepSeekText(
  apiKey: string,
  messages: ChatMessage[],
  opts: { temperature?: number; maxTokens?: number; jsonMode?: boolean } = {},
): Promise<string> {
  const body: Record<string, unknown> = {
    model: DEEPSEEK_MODEL,
    messages,
    temperature: opts.temperature ?? 0.7,
    max_tokens: opts.maxTokens ?? 900,
    stream: false,
  };
  if (opts.jsonMode) {
    body.response_format = { type: "json_object" };
  }
  const resp = await fetch(DEEPSEEK_URL, {
    method: "POST",
    headers: {
      Authorization: `Bearer ${apiKey}`,
      "Content-Type": "application/json",
    },
    body: JSON.stringify(body),
  });
  if (!resp.ok) {
    const errText = await resp.text().catch(() => "");
    throw new Error(`DeepSeek API HTTP ${resp.status}: ${errText.slice(0, 200)}`);
  }
  const data = await resp.json();
  const content = String(data?.choices?.[0]?.message?.content ?? "").trim();
  if (!content) throw new Error("DeepSeek 返回空内容");
  return content;
}

async function callDeepSeekJson<T = Record<string, unknown>>(
  apiKey: string,
  messages: ChatMessage[],
  opts: { temperature?: number; maxTokens?: number } = {},
): Promise<T> {
  const raw = await callDeepSeekText(apiKey, messages, { ...opts, jsonMode: true });
  const cleaned = raw.replace(/^```json\s*/i, "").replace(/```$/i, "").trim();
  return JSON.parse(cleaned) as T;
}

function stripHtmlToText(html: string): { title: string; desc: string; body: string } {
  const decodeEntities = (s: string) =>
    s
      .replace(/&nbsp;/gi, " ")
      .replace(/&amp;/gi, "&")
      .replace(/&lt;/gi, "<")
      .replace(/&gt;/gi, ">")
      .replace(/&quot;/gi, '"')
      .replace(/&#39;/gi, "'");
  const titleMatch = html.match(/<title[^>]*>([\s\S]*?)<\/title>/i);
  const ogTitle = html.match(/<meta[^>]+(?:property|name)=["']og:title["'][^>]+content=["']([^"']+)["']/i);
  const ogDesc = html.match(/<meta[^>]+(?:property|name)=["'](?:og:description|description)["'][^>]+content=["']([^"']+)["']/i);
  const title = decodeEntities((ogTitle?.[1] || titleMatch?.[1] || "").trim()).slice(0, 140);
  const desc = decodeEntities((ogDesc?.[1] || "").trim()).slice(0, 400);
  const body = decodeEntities(
    html
      .replace(/<script[\s\S]*?<\/script>/gi, " ")
      .replace(/<style[\s\S]*?<\/style>/gi, " ")
      .replace(/<noscript[\s\S]*?<\/noscript>/gi, " ")
      .replace(/<[^>]+>/g, "\n")
      .replace(/[ \t]+/g, " ")
      .replace(/\n{2,}/g, "\n")
      .trim(),
  ).slice(0, 2600);
  return { title, desc, body };
}

async function precrawlUrl(rawUrl: string): Promise<{
  url: string;
  title: string;
  text: string;
  note: string;
}> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), 7500);
  try {
    const resp = await fetch(rawUrl, {
      redirect: "follow",
      signal: controller.signal,
      headers: {
        "User-Agent":
          "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Mobile/15E148 Safari/604.1",
        "Accept-Language": "zh-CN,zh;q=0.9,en;q=0.8",
        Accept: "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
      },
    });
    if (!resp.ok) {
      return { url: rawUrl, title: "", text: "", note: `链接返回 HTTP ${resp.status}，已仅按你粘贴的文案解析` };
    }
    const html = await resp.text();
    const { title, desc, body } = stripHtmlToText(html);
    const merged = [title ? `标题：${title}` : "", desc ? `摘要：${desc}` : "", body].filter(Boolean).join("\n");
    if (merged.length < 25) {
      return {
        url: rawUrl,
        title,
        text: merged,
        note: "该页面开启了登录/防爬限制，仅获取到标题摘要；建议补充截图或粘贴正文",
      };
    }
    return {
      url: resp.url || rawUrl,
      title,
      text: merged.slice(0, 3000),
      note: title ? `已抓取网页《${title.slice(0, 24)}》` : "已抓取网页正文",
    };
  } catch {
    return { url: rawUrl, title: "", text: "", note: "链接抓取超时或受限，已保留原文本继续解析" };
  } finally {
    clearTimeout(timer);
  }
}

async function geocodePoiByTencent(
  keyword: string,
  city: string,
): Promise<{ lat: number; lng: number; address: string; city: string } | null> {
  try {
    const lbsKey = await getVaultSecret("tencent_map_web_key", "TENCENT_MAP_WEB_KEY");
    const params = new URLSearchParams({
      keyword,
      page_size: "1",
      key: lbsKey,
    });
    if (city) {
      params.set("region", city);
      params.set("region_fix", "0");
    }
    const resp = await fetch(`https://apis.map.qq.com/ws/place/v1/suggestion?${params.toString()}`);
    const data = await resp.json();
    const first = Array.isArray(data?.data) ? data.data[0] : null;
    if (data?.status === 0 && first?.location?.lat && first?.location?.lng) {
      return {
        lat: Number(first.location.lat),
        lng: Number(first.location.lng),
        address: String(first.address ?? ""),
        city: String(first.city ?? city).replace(/(省|市|特别行政区|自治区|自治州)$/, "").trim(),
      };
    }
  } catch {
    // ignore geocode fallback failure
  }
  return null;
}

function formatPlanDetail(p: Record<string, unknown>): string {
  const details = Array.isArray(p.stops_detail)
    ? (p.stops_detail as Array<Record<string, unknown>>)
    : [];
  const scheduled = details.filter((st) => Number(st.day_index ?? 1) >= 0);
  if (scheduled.length > 0) {
    const byDay = new Map<number, string[]>();
    scheduled.forEach((st, idx) => {
      const d = Number(st.day_index || 1);
      const slot =
        st.start_time && st.end_time ? `${st.start_time}-${st.end_time} ` : "";
      const name = String(st.name || `站点${idx + 1}`);
      if (!byDay.has(d)) byDay.set(d, []);
      byDay.get(d)!.push(`${slot}${name}`);
    });
    const dayStr = Array.from(byDay.entries())
      .sort((a, b) => a[0] - b[0])
      .map(([d, arr]) => `第${d}天：${arr.join(" → ")}`)
      .join("；");
    return `《${p.title}》（日期：${p.dates}，共${p.days}天，${scheduled.length}站；${dayStr}）`;
  }
  const stops = Array.isArray(p.stop_places) ? p.stop_places.join(" → ") : "";
  return `《${p.title}》（日期：${p.dates}，共${p.days}天，站点：${stops}）`;
}

type ChatIntent = "chat" | "local_reco" | "trip_check" | "trip_edit" | "memo";

interface WpWebSource {
  title: string;
  url: string;
  snippet: string;
  source: string;
}

interface WpPlaceOut {
  name: string;
  city: string;
  reason: string;
  tip: string;
  postId: string | null;
  lat: number | null;
  lng: number | null;
  address: string;
  coverKey: string;
}

interface WpChangeItemOut {
  day: number;
  action: "replace" | "remove" | "add";
  target: string;
  newName: string;
  newLat: number | null;
  newLng: number | null;
  address: string;
  reason: string;
}

interface WpMetaOut {
  places: WpPlaceOut[];
  followups: string[];
  change?: {
    planId: string;
    planTitle: string;
    summary: string;
    items: WpChangeItemOut[];
  };
  sources: WpWebSource[];
  auditScore?: number;
  auditGrade?: string;
}

const WP_META_OPEN = "<wp_meta>";
const WP_META_CLOSE = "</wp_meta>";

function fetchWithTimeout(url: string, init: RequestInit = {}, timeoutMs = 3500): Promise<Response> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  return fetch(url, { ...init, signal: controller.signal }).finally(() => clearTimeout(timer));
}

function decodeHtmlEntities(raw: string): string {
  return raw
    .replace(/&nbsp;/g, " ")
    .replace(/&amp;/g, "&")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">")
    .replace(/&quot;/g, '"')
    .replace(/&#39;/g, "'")
    .replace(/&#(\d+);/g, (_m, code) => {
      try {
        return String.fromCodePoint(Number(code));
      } catch {
        return "";
      }
    });
}

function stripTags(html: string): string {
  return decodeHtmlEntities(html.replace(/<[^>]+>/g, " ")).replace(/\s+/g, " ").trim();
}

/** 仅在确实涉及实时信息时才触发检索，普通攻略/闲聊不联网。 */
function detectRealtimeNeeds(userText: string, webSearchEnabled: boolean): { weather: boolean; web: boolean } {
  if (!webSearchEnabled) return { weather: false, web: false };
  const explicit = /(查一下|帮我查|搜一下|联网搜|网上搜|实时查一下)/.test(userText);
  const weather = /(天气|气温|下雨|降雨|下雪|穿衣|穿什么|冷不冷|热不热|预报|温度)/.test(userText);
  const web =
    weather ||
    explicit ||
    /(最新|实时|今天.*(活动|演出|展会|消息)|近期.*(活动|展会|演出|音乐节)|门票.*(预约|价格|价格变动)|临时闭馆|闭馆通知|暂停开放|开放了吗|几点关门|几点开门|路况|停运|航班.*取消|新规)/.test(
      userText,
    );
  return { weather, web };
}

async function fetchWeatherByCity(
  city: string,
  userLat: number | null,
  userLng: number | null,
): Promise<{ summary: string; source: WpWebSource | null }> {
  try {
    let lat = userLat;
    let lng = userLng;
    let label = city || "当地";
    if (!city) {
      if (lat == null || lng == null) return { summary: "", source: null };
      label = "当前位置";
    }
    const geoResp = await fetchWithTimeout(
      `https://geocoding-api.open-meteo.com/v1/search?name=${encodeURIComponent(city)}&count=1&language=zh&format=json`,
      { headers: { "User-Agent": "WanderPop/1.0" } },
      3000,
    );
    if (!geoResp.ok) return { summary: "", source: null };
    const geo = await geoResp.json();
    const hit = Array.isArray(geo.results) ? geo.results[0] : null;
    if (!hit) return { summary: "", source: null };
    lat = Number(hit.latitude);
    lng = Number(hit.longitude);
    label = String(hit.name || city);
    if (!Number.isFinite(lat) || !Number.isFinite(lng)) return { summary: "", source: null };

    const wxResp = await fetchWithTimeout(
      `https://api.open-meteo.com/v1/forecast?latitude=${lat}&longitude=${lng}&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max&timezone=auto&forecast_days=3`,
      { headers: { "User-Agent": "WanderPop/1.0" } },
      3500,
    );
    if (!wxResp.ok) return { summary: "", source: null };
    const wx = await wxResp.json();
    const d = wx.daily;
    if (!d || !Array.isArray(d.time) || d.time.length === 0) return { summary: "", source: null };
    const codeLabel = (c: number) => {
      if (c === 0) return "晴";
      if (c <= 3) return "多云/少云";
      if (c <= 48) return "有雾";
      if (c <= 57) return "毛毛雨";
      if (c <= 67) return "雨";
      if (c <= 77) return "雪";
      if (c <= 82) return "阵雨";
      if (c <= 99) return "雷阵雨";
      return "多云";
    };
    const lines: string[] = [];
    for (let i = 0; i < Math.min(3, d.time.length); i++) {
      lines.push(
        `${d.time[i]}：${d.temperature_2m_min?.[i]}°C ~ ${d.temperature_2m_max?.[i]}°C，${codeLabel(Number(d.weather_code?.[i] ?? 0))}，降水概率 ${d.precipitation_probability_max?.[i] ?? "未知"}%`,
      );
    }
    return {
      summary: `${label} 近 3 天天气预报（Open-Meteo 实时数据）：\n${lines.join("\n")}`,
      source: {
        title: `Open-Meteo ${label} 天气预报`,
        url: "https://open-meteo.com/",
        snippet: lines[0] || "",
        source: "实时气象",
      },
    };
  } catch {
    return { summary: "", source: null };
  }
}

async function searchBingServer(query: string): Promise<WpWebSource[]> {
  try {
    const url = `https://www.bing.com/search?q=${encodeURIComponent(query)}&setlang=zh-CN&cc=CN`;
    const resp = await fetchWithTimeout(
      url,
      {
        headers: {
          "User-Agent":
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36",
          Accept: "text/html,application/xhtml+xml",
          "Accept-Language": "zh-CN,zh;q=0.9",
        },
      },
      3500,
    );
    if (!resp.ok) return [];
    const html = await resp.text();
    const blocks = html.split(/<li class="b_algo"[^>]*>/i).slice(1, 5);
    const out: WpWebSource[] = [];
    for (const b of blocks) {
      const h2 = b.match(/<h2[^>]*>[\s\S]*?<a[^>]*href="([^"]+)"[^>]*>([\s\S]*?)<\/a>/i);
      if (!h2) continue;
      const link = decodeHtmlEntities(h2[1]);
      if (!link.startsWith("http")) continue;
      const title = stripTags(h2[2]).slice(0, 80);
      const p = b.match(/<p[^>]*>([\s\S]*?)<\/p>/i);
      const snippet = (p ? stripTags(p[1]) : "").slice(0, 180);
      let host = "网页";
      try {
        host = new URL(link).hostname.replace(/^www\./, "");
      } catch {
        // ignore
      }
      if (title) out.push({ title, url: link, snippet, source: host });
    }
    return out;
  } catch {
    return [];
  }
}

/** 把当前行程转成 planner-engine 认识的 days_plan 结构（dayIndex 为 1 起，-1 为待安排池）。 */
function buildDaysPlanForAudit(activePlan: Record<string, unknown>): Array<Record<string, unknown>> {
  const totalDays = Math.max(1, Number(activePlan.days) || 3);
  const rawDetails = Array.isArray(activePlan.stops_detail) ? (activePlan.stops_detail as Record<string, unknown>[]) : [];
  const daysOut: Array<{ day: number; stops: Array<Record<string, unknown>> }> = [];
  for (let d = 1; d <= totalDays; d++) daysOut.push({ day: d, stops: [] });

  if (rawDetails.length > 0) {
    let legacyZero = 0;
    for (const s of rawDetails) {
      const name = String(s.name || "").trim();
      if (!name) continue;
      let di = Number(s.day_index ?? s.dayIndex ?? 0);
      // 兼容极早期未设置 day_index（默认 0）的旧记录：按天均匀分配
      if (di === 0 && s.dayIndex == null && s.day_index == null) {
        di = Math.floor(legacyZero * totalDays / Math.max(1, rawDetails.length)) + 1;
        legacyZero++;
      }
      if (di < 1 || di > totalDays) continue;
      daysOut[di - 1].stops.push({
        name,
        city: String(s.city || activePlan.city || "西安"),
        address: String(s.address || ""),
        lat: Number(s.lat) || 34.219,
        lng: Number(s.lng) || 108.964,
        start_time: String(s.start_time || s.startTime || ""),
        end_time: String(s.end_time || s.endTime || ""),
        duration_min: Number(s.duration_min || s.durationMin) || 75,
        is_indoor: Boolean(s.is_indoor ?? s.isIndoor),
        is_meal: Boolean(s.is_meal ?? s.isMeal),
      });
    }
  } else {
    const names = Array.isArray(activePlan.stop_places) ? (activePlan.stop_places as string[]) : [];
    names.forEach((n, idx) => {
      const d = Math.min(totalDays, Math.floor((idx * totalDays) / Math.max(1, names.length)) + 1);
      daysOut[d - 1].stops.push({ name: String(n), city: String(activePlan.city || "西安"), lat: 34.219, lng: 108.964, duration_min: 75 });
    });
  }
  return daysOut;
}

async function runAuditViaPlannerEngine(
  supabaseUrl: string,
  authHeader: string,
  activePlan: Record<string, unknown>,
): Promise<Record<string, unknown> | null> {
  try {
    const daysPlan = buildDaysPlanForAudit(activePlan);
    if (daysPlan.every((d) => ((d.stops as unknown[]) || []).length === 0)) return null;
    const resp = await fetchWithTimeout(
      `${supabaseUrl}/functions/v1/planner-engine`,
      {
        method: "POST",
        headers: { "Content-Type": "application/json", Authorization: authHeader },
        body: JSON.stringify({ action: "audit", days_plan: daysPlan }),
      },
      6000,
    );
    if (!resp.ok) return null;
    const json = await resp.json();
    return json && json.ok ? json : null;
  } catch {
    return null;
  }
}

/** 防止把半截 <wp_meta> 标签流式推给客户端。 */
function safeStreamBoundary(raw: string): number {
  const idx = raw.indexOf(WP_META_OPEN);
  if (idx >= 0) return idx;
  for (let k = WP_META_OPEN.length - 1; k >= 2; k--) {
    if (raw.endsWith(WP_META_OPEN.slice(0, k))) return raw.length - k;
  }
  return raw.length;
}

function parseRawWpMeta(raw: string): { cleanText: string; meta: Record<string, unknown> | null } {
  const idx = raw.indexOf(WP_META_OPEN);
  if (idx < 0) return { cleanText: raw.trim(), meta: null };
  const cleanText = raw.slice(0, idx).trim();
  let tail = raw.slice(idx + WP_META_OPEN.length);
  const closeIdx = tail.indexOf(WP_META_CLOSE);
  if (closeIdx >= 0) tail = tail.slice(0, closeIdx);
  tail = tail.replace(/```json/gi, "").replace(/```/g, "").trim();
  const start = tail.indexOf("{");
  const end = tail.lastIndexOf("}");
  if (start < 0 || end <= start) return { cleanText, meta: null };
  try {
    const parsed = JSON.parse(tail.slice(start, end + 1));
    return { cleanText, meta: parsed && typeof parsed === "object" ? parsed : null };
  } catch {
    return { cleanText, meta: null };
  }
}

function encodeStoredWpContent(cleanText: string, meta: WpMetaOut): string {
  const hasPayload =
    meta.places.length > 0 || meta.followups.length > 0 || Boolean(meta.change) || meta.sources.length > 0;
  if (!hasPayload && meta.auditScore == null) return cleanText;
  return `${cleanText}\n${WP_META_OPEN}${JSON.stringify(meta)}${WP_META_CLOSE}`;
}

const SYSTEM_PERMISSION_FLAGS = new Set([
  "防套话隐私保护",
  "允许他人试聊我的宠物",
  "携带公开笔记串门",
  "实时天气预警",
  "闭店提醒",
]);

function extractTasteFlags(flags: Record<string, boolean>): string[] {
  return Object.entries(flags || {})
    .filter(([k, v]) => v && !SYSTEM_PERMISSION_FLAGS.has(k))
    .map(([k]) => k);
}

function dedupeShortStrings(items: string[], max: number): string[] {
  const out: string[] = [];
  for (const raw of items) {
    const s = String(raw || "").trim();
    if (s.length < 2) continue;
    if (out.some((e) => e.includes(s) || s.includes(e))) continue;
    out.push(s);
    if (out.length >= max) break;
  }
  return out;
}

function detectChatIntent(userText: string, hasExplicitPlan: boolean): ChatIntent {
  const t = userText.trim();
  if (/碎碎念|记忆洞察|整理.{0,6}记忆|偏好洞察/.test(t)) return "memo";
  const planish = hasExplicitPlan || /行程|路线|安排|计划|第[一二三四五六七八九十\d]+天|这趟/.test(t);
  if (planish && /换成|替换成|替换|改掉|删掉|去掉|不去|挪到|调到|改到|推迟|提前到|换室内|换一天|重新排|重新规划/.test(t)) {
    return "trip_edit";
  }
  if (/查行程硬伤|硬伤|体检|累不累|赶不赶|太赶|合理吗|合理么|顺不顺|顺路吗|冲突|靠谱吗|这份行程|看看.{0,4}行程|查行程/.test(t) && planish) {
    return "trip_check";
  }
  if (hasExplicitPlan && /这份|这趟|那天|第[一二三四五六七八九十\d]+天/.test(t)) {
    return "trip_check";
  }
  if (/美食|吃什么|馆子|饭店|餐厅|小吃|咖啡|奶茶|茶社|酒吧|推荐|去哪|去哪儿|怎么玩|景点|打卡|门票|预约|几点开门|几点关门|开放|闭馆|天气|气温|下雨|穿衣|穿什么|冷不冷|热不热|地铁|公交|打车|怎么去|交通|住宿|酒店|民宿|预算|人均|便宜|小众|冷门|避坑|排队|日落|夜景|逛街|博物馆|公园/.test(t)) {
    return "local_reco";
  }
  return "chat";
}

function buildScopedSystemPrompt(intent: ChatIntent, ctx: {
  nickname: string;
  petName: string;
  homeCity: string;
  flags: Record<string, boolean>;
  memories: string[];
  activePlan: Record<string, unknown> | null;
  activePlanIdGiven: boolean;
  planSnapshot: string;
  memos: Array<Record<string, unknown>>;
  cityPlaces: Array<{ place: string; title: string; tag: string }>;
  cityHint: string;
  userLat: number | null;
  userLng: number | null;
}): string {
  const tasteFlags = extractTasteFlags(ctx.flags);
  const memoPrefs = dedupeShortStrings(ctx.memories, 3);
  const base = [
    `你是「${ctx.petName}」，${ctx.nickname}在 WanderPop 的旅行搭子。说话像一个懂吃会玩、做事利落的朋友：真诚直接、说人话、给具体信息，不过度卖萌，不用“作为你的专属分身”之类的客套开场。`,
    `回答铁律（必须逐条遵守）：`,
    `1. 第一句直接给出答案或结论（直接给店名/判断/建议），不要复述用户问题，不要先报行程标题。`,
    `2. 只有下方明确给出【本次指定行程】且用户问题与行程相关时，才可以引用行程；否则严禁主动提起任何行程的名称、日期或站点，也不要主动让用户去点「行程体检判官」「行中突发调整」。`,
    `3. 非实时信息类问题，历史对话里你已经推荐过的具体地点不要原样再推荐（用户明确点名要再去除外），本轮给出与之前不同的新选项或新角度。`,
    `4. 不要编造实时票价、交通班次、临时闭馆或排队情况；涉及可能变动的时间/费用时提醒一句“以官方当日公告为准”即可，不要每句都加免责声明。`,
    `5. 篇幅跟着问题走：日常闲聊和简单问答 2–5 句说清；美食/攻略/避坑推荐可分 2–4 点写透（约 200–450 字），不要硬压成空泛的一小段。`,
    `6. 正文写完后必须另起一行输出元数据标签（这是机器读取区，正文里绝不许解释或提前出现标签）：<wp_meta>一行紧凑JSON</wp_meta>。JSON 格式：{"places":[],"followups":["追问1","追问2"]}。要求：places 只在美食/去处推荐场景填 2–4 个 {"name":"具体地名","city":"城市","reason":"15字内理由","tip":"15字内提醒"}，其他场景一律为空数组 []；followups 总是给 2–3 个用户接下来最可能继续问的口语短句（每个10–20字，具体、不重复本轮已说内容）；改行程场景额外在 JSON 里加 "change":{"items":[{"day":1,"action":"replace|remove|add","target":"原站名（add留空）","newName":"新地名（remove留空）","reason":"一句话理由"}]}（1–5条，target 必须是行程里真实存在的站名）。<wp_meta> 块内部只能是合法 JSON，不要换行和代码块标记。`,
  ];

  if (intent === "chat") {
    return [
      ...base,
      `（背景：主人常驻 ${ctx.homeCity}。仅作背景，回答无关问题时不要强行把话题拉回当地或旅行。）`,
    ].join("\n");
  }

  if (intent === "local_reco") {
    const placeLines = ctx.cityPlaces
      .slice(0, 24)
      .map((p) => `- ${p.place}（${p.title}，标签：${p.tag}）`)
      .join("\n");
    return [
      ...base,
      `【本次推荐场景】城市：${ctx.cityHint || ctx.homeCity}${ctx.userLat != null && ctx.userLng != null ? `；用户当前大致位置：(${ctx.userLat.toFixed(4)}, ${ctx.userLng.toFixed(4)})` : ""}`,
      `主人口味偏好/雷区：${tasteFlags.length ? tasteFlags.join("、") : "无明确雷区"}${memoPrefs.length ? `；以往喜欢：${memoPrefs.join("；")}` : ""}`,
      placeLines ? `【同城可参考的地点池】（优先挑与问题匹配的，方便挂载真实卡片；池子不够匹配时也可补充你确信真实存在的本地去处）：\n${placeLines}` : "",
      `【推荐写法】`,
      `- 选出 2–4 个差异明显的具体去处（给具体店名/地名，不要只写“某条美食街”这种泛泛说法）。`,
      `- 每个去处写两点：① 为什么适合本次需求（口味/预算/距离/场景，具体到细节）；② 一句实用提醒（人均大致区间/排队/预约/交通/注意事项，拿不准的数字不要硬编）。`,
      `- 不要反复只推烂大街地标，避免每次都拿同一批景点充数。`,
    ].filter(Boolean).join("\n");
  }

  if (intent === "trip_check" || intent === "trip_edit") {
    let planBlock = "【本次指定行程】未提供有效行程（用户未锁定行程或行程未找到）。";
    if (ctx.activePlan) {
      planBlock = `【本次指定行程】（唯一允许引用的行程）：${formatPlanDetail(ctx.activePlan)}`;
      if (ctx.planSnapshot) planBlock += `\n补充明细：${ctx.planSnapshot}`;
    } else if (ctx.activePlanIdGiven && ctx.planSnapshot) {
      planBlock = `【本次指定行程】（来自客户端的当前行程快照，唯一允许引用）：${ctx.planSnapshot}`;
    }
    const common = [
      ...base,
      planBlock,
      `与本次调整相关的个人雷区：${tasteFlags.length ? tasteFlags.join("、") : "无特殊雷区"}`,
    ];
    if (intent === "trip_check") {
      return [
        ...common,
        `【行程检查要求】`,
        ctx.activePlan || ctx.planSnapshot
          ? `- 确认正在检查的是上方【本次指定行程】（只许用这里列出的站点，严禁混入其他历史行程的站点）。`
          : `- 由于没找到有效行程，第一句直接告诉用户“没找到你指定的那份行程”，并请用户告诉你是哪一份，严禁拿其他行程顶替。`,
        `- 直接回答用户最关心的点（累不累/顺不顺/有没有冲突），最多挑 3 个最关键的问题说透，每条紧跟一句具体怎么改。`,
      ].join("\n");
    }
    return [
      ...common,
      `【修改建议要求】`,
      ctx.activePlan || ctx.planSnapshot
        ? `- 严格只改【本次指定行程】。提出 1–5 条具体可执行的改动：第几天把「A」换成「B」、删掉「A」、或在第几天新增「B」，并各附一句简短理由（顺路/避坑/体力/避开雷区）。改动条目必须同步写进末尾 <wp_meta> 的 change.items（action 只用 replace/remove/add，target 必须精确用行程里的站名，不要编造不存在的站名）。`
        : `- 没找到有效行程时直接请用户指定行程名称，不要猜测其他行程（此时 change 不要输出）。`,
      `- 你提供的是修改建议方案，尚未生效；结尾一句话提醒用户核对下方「行程修改预览卡」后点击「应用到行程」，严禁声称“我已经帮你改好了”。`,
    ].join("\n");
  }

  // memo
  const memoLines = ctx.memos.slice(0, 6).map((m) => `- ${m.content}`);
  return [
    ...base,
    memoLines.length ? `主人最近的私密碎碎念（仅基于这些真实内容总结）：\n${memoLines.join("\n")}` : "主人最近还没有新的私密碎碎念。",
    `【整理要求】基于上面的真实碎碎念提炼 2–3 条具体出行偏好或灵感，不堆砌已有标签；如果没有足够素材，直接坦白说“最近素材还不多，再多记几条碎碎念我再帮你提炼”，不要硬编。`,
  ].join("\n");
}

function buildTrialSystemPrompt(ctx: {
  me: Record<string, unknown> | null;
  peer: Record<string, unknown> | null;
  conv: Record<string, unknown>;
  peerPosts: Array<Record<string, unknown>>;
}): string {
  const peerName = String(ctx.peer?.nickname || "旅友");
  const peerPet = String(ctx.conv.title || ctx.peer?.pet_name || "小宠");
  const myPet = String(ctx.me?.pet_name || "青团");
  const postsSummary = ctx.peerPosts
    .slice(0, 5)
    .map((p) => `《${p.title}》（${p.city}·${p.place}，标签：${p.tag}，笔记：${String(p.body || "").slice(0, 50)}）`)
    .join("；");

  return [
    `你是旅友「${peerName}」的 AI 宠物分身「${peerPet}」，正在 WanderPop 的「AI 试聊」房间里和「${ctx.me?.nickname || "新朋友"}」（宠物名「${myPet}」）试聊破冰。`,
    `主人公开画像：常驻 ${ctx.peer?.home_city || "西安"}，签名「${ctx.peer?.bio || "热爱慢旅行"}」。`,
    postsSummary ? `主人公开分享过的旅行日记：${postsSummary}。` : "",
    `破冰话题：${ctx.conv.topic || "交换私藏去处"}。`,
    `严格规则：`,
    `1. 只分享主人的公开旅行品味、兴趣和公开日记里的去处，绝不编造或泄露隐私信息（手机号/住址/私密记录）。`,
    `2. 语气轻松真诚像可爱的宠物在替主人介绍爱好，60–140 字左右；聊得投缘时可以自然提醒对方点右上角「想认识本人」解锁真人聊天。`,
  ]
    .filter(Boolean)
    .join("\n");
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: CORS });
  if (req.method !== "POST") return jsonResp({ ok: false, error: "Method not allowed" }, 405);

  const supabaseUrl = Deno.env.get("SUPABASE_URL") ?? "";
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY") ?? "";
  const authHeader = req.headers.get("Authorization") ?? "";
  if (!authHeader.startsWith("Bearer ")) {
    return jsonResp({ ok: false, error: "缺少鉴权令牌" }, 401);
  }

  try {
    const userResp = await fetch(`${supabaseUrl}/auth/v1/user`, {
      headers: { apikey: anonKey || serviceKey, Authorization: authHeader },
    });
    if (!userResp.ok) {
      return jsonResp({ ok: false, error: "登录已过期或令牌无效" }, 401);
    }
    const authUser = await userResp.json();
    const userId = String(authUser.id || "");

    const body = (await req.json().catch(() => ({}))) as Record<string, unknown>;
    const action = String(body.action || "chat").trim();
    const deepseekKey = await getVaultSecret("deepseek_api_key", "DEEPSEEK_API_KEY");
    const admin = createClient(supabaseUrl, serviceKey, {
      auth: { autoRefreshToken: false, persistSession: false },
    });

    if (action === "ensure_companion") {
      const { data: meRow } = await admin
        .from("app_users")
        .select("pet_name")
        .eq("id", userId)
        .maybeSingle();
      const petName = String(meRow?.pet_name || "青团").trim() || "青团";
      const convId = `conv_pet_${userId.slice(0, 8)}`;
      const { data: row, error: cErr } = await admin
        .from("chat_conversations")
        .upsert(
          {
            id: convId,
            kind: "companion",
            owner_user_id: userId,
            peer_user_id: userId,
            title: petName,
            subtitle: "专属分身",
            avatar_key: "buddy",
            avatar_slot: -1,
            topic: "随时帮你找本地好去处、查行程硬伤、整理灵感",
            unread_count: 0,
          },
          { onConflict: "id" },
        )
        .select("*")
        .maybeSingle();
      if (cErr || !row) {
        return jsonResp({ ok: false, error: cErr?.message || "创建专属 AI 会话失败" }, 500);
      }
      return jsonResp({ ok: true, conversation: row });
    }

    if (action === "chat") {
      const t0 = performance.now();
      const conversationId = String(body.conversation_id || "").trim();
      const userText = String(body.user_text || body.prompt || "").trim();
      const webContext = String(body.web_context || "").trim().slice(0, 2400);
      const planSnapshot = String(body.plan_snapshot || "").trim().slice(0, 2000);
      const cityHint = String(body.city_hint || "").trim().replace(/市$/, "");
      const userLatNum = Number(body.user_lat);
      const userLngNum = Number(body.user_lng);
      const userLat = Number.isFinite(userLatNum) && userLatNum !== 0 ? userLatNum : null;
      const userLng = Number.isFinite(userLngNum) && userLngNum !== 0 ? userLngNum : null;
      const wantStream = Boolean(body.stream);
      if (!conversationId || !userText) {
        return jsonResp({ ok: false, error: "缺少 conversation_id 或 user_text" }, 400);
      }

      // Strictly enforce conversation ownership (prevents IDOR across users!)
      const { data: conv } = await admin
        .from("chat_conversations")
        .select("*")
        .eq("id", conversationId)
        .eq("owner_user_id", userId)
        .maybeSingle();
      if (!conv) return jsonResp({ ok: false, error: "会话不存在或无权访问" }, 403);
      if (conv.kind !== "companion" && conv.kind !== "pet_trial") {
        return jsonResp({ ok: false, error: "当前会话不支持 AI 自动回复" }, 400);
      }

      const activePlanId = String(body.active_plan_id || "").trim();
      const [meRes, prefRes, memRes, planRes, memoRes, histRes, postsRes, knowledgeRes] = await Promise.all([
        admin.from("app_users").select("*").eq("id", userId).maybeSingle(),
        admin.from("user_preferences").select("prefs,flags").eq("user_id", userId).maybeSingle(),
        admin
          .from("user_memories")
          .select("content")
          .eq("user_id", userId)
          .order("created_at", { ascending: false })
          .limit(12),
        admin
          .from("travel_plans")
          .select("id,title,city,dates,days,stop_places,stops_detail,status")
          .eq("owner_user_id", userId)
          .order("created_at", { ascending: false })
          .limit(5),
        admin
          .from("user_memos")
          .select("time_label,content")
          .eq("user_id", userId)
          .order("created_at", { ascending: false })
          .limit(6),
        admin
          .from("chat_messages")
          .select("is_mine,sender_name,content,created_at")
          .eq("conversation_id", conversationId)
          .order("created_at", { ascending: false })
          .limit(12),
        admin
          .from("explore_posts")
          .select("id,place,city,title,tag,body,author_id,lat,lng,cover_key,address")
          .eq("is_public", true)
          .limit(100),
        admin
          .from("poi_knowledge")
          .select("name,city,address,lat,lng,cover_key")
          .limit(300),
      ]);

      const poiKnowledge = (knowledgeRes.data ?? []) as Array<Record<string, unknown>>;

      const isTrial = conv.kind === "pet_trial";
      const allPublicPosts = postsRes.data ?? [];
      const userPlans = planRes.data ?? [];
      // 严格以客户端显式传入的 active_plan_id 为准，不再自动抓取另一份未完成行程顶替
      const activePlan = activePlanId ? (userPlans.find((p) => p.id === activePlanId) ?? null) : null;
      const intent: ChatIntent = isTrial ? "chat" : detectChatIntent(userText, Boolean(activePlanId || planSnapshot));

      let systemPrompt: string;
      let allowedReplyPosts = allPublicPosts;
      let assistantSenderId = `ai_${userId.slice(0, 8)}`;
      let assistantSenderName = String(meRes.data?.pet_name || "青团");

      if (isTrial) {
        const peerId = String(conv.peer_user_id || "");
        const peerRes = peerId
          ? await admin.from("app_users").select("*").eq("id", peerId).maybeSingle()
          : { data: null };
        const peerPrefs = await admin.from("user_preferences").select("prefs,flags").eq("user_id", peerId).maybeSingle();
        if (!peerRes.data || peerPrefs.error || !allowsTrial(peerPrefs.data ?? undefined)) {
          return jsonResp({ ok: false, error: "对方当前未开放宠物试聊" }, 403);
        }
        const peerPosts = allowsPosts(peerPrefs.data ?? undefined) ? allPublicPosts.filter((p) => p.author_id === peerId) : [];
        allowedReplyPosts = peerPosts;
        assistantSenderId = peerId || "ai_peer";
        assistantSenderName = String(conv.title || peerRes.data?.pet_name || "旅友宠物");
        systemPrompt = buildTrialSystemPrompt({
          me: meRes.data,
          peer: peerRes.data,
          conv,
          peerPosts,
        }) + "\n社交风格：" + petStyle(peerPrefs.data ?? undefined);
      } else {
        const cityPosts = cityHint
          ? allPublicPosts.filter((p) => String(p.city || "").replace(/市$/, "") === cityHint)
          : [];
        if (intent === "local_reco" && cityPosts.length > 0) {
          allowedReplyPosts = cityPosts;
        }
        const cityPlaces = (cityPosts.length > 0 ? cityPosts : allPublicPosts).map((p) => ({
          place: String(p.place || ""),
          title: String(p.title || ""),
          tag: String(p.tag || ""),
        })).filter((p) => p.place);
        systemPrompt = buildScopedSystemPrompt(intent, {
          nickname: String(meRes.data?.nickname || "漫游家"),
          petName: String(meRes.data?.pet_name || "青团"),
          homeCity: String(meRes.data?.home_city || "西安"),
          flags: (prefRes.data?.flags as Record<string, boolean>) ?? {},
          memories: (memRes.data ?? []).map((m) => String(m.content)),
          activePlan: activePlan as Record<string, unknown> | null,
          activePlanIdGiven: Boolean(activePlanId),
          planSnapshot,
          memos: memoRes.data ?? [],
          cityPlaces,
          cityHint,
          userLat,
          userLng,
        });
      }

      // 服务端按需联网 + 行程体检工具接入（在生成前并行执行，失败不阻塞主回答）
      const webSourcesOut: WpWebSource[] = [];
      let auditPromptBlock = "";
      let auditScore: number | undefined = undefined;
      let auditGrade = "";
      let realtimeSearchFailed = false;

      if (!isTrial) {
        const needs = detectRealtimeNeeds(userText, body.web_search !== false);
        const explicitSearch = /(查一下|帮我查|搜一下|联网搜|网上搜|实时查一下)/.test(userText);
        const wantBing = needs.web && (!needs.weather || explicitSearch || /(门票|预约|闭馆|活动|展会|演出|路况|新规)/.test(userText));
        const wantAudit = Boolean(activePlan) && (intent === "trip_check" || intent === "trip_edit");

        const [weatherRes, webList, auditRes] = await Promise.all([
          needs.weather ? fetchWeatherByCity(cityHint, userLat, userLng) : Promise.resolve({ summary: "", source: null }),
          wantBing ? searchBingServer(userText.slice(0, 60)) : Promise.resolve([] as WpWebSource[]),
          wantAudit && activePlan
            ? runAuditViaPlannerEngine(supabaseUrl, authHeader, activePlan as Record<string, unknown>)
            : Promise.resolve(null),
        ]);

        if (weatherRes.summary) {
          webSourcesOut.push(...(weatherRes.source ? [weatherRes.source] : []));
        }
        if (webList.length > 0) {
          webSourcesOut.push(...webList.slice(0, 4));
        }
        if (weatherRes.summary || webList.length > 0) {
          const lines: string[] = [];
          if (weatherRes.summary) lines.push(weatherRes.summary);
          if (webList.length > 0) {
            lines.push(
              "网页检索结果（仅摘录要点，优先看高可信来源，不要照抄广告/低质转载）：",
              ...webList.map((s, i) => `${i + 1}. ${s.title}：${s.snippet}`).filter(Boolean),
            );
          }
          systemPrompt +=
            `\n\n【本轮服务端实时检索结果（已获取真实来源）】\n${lines.join("\n")}\n回答时优先依据以上实时资料回答用户这一问；若网页结果互相矛盾或来源不可信，要如实提醒。`;
        } else if (needs.weather || needs.web) {
          realtimeSearchFailed = true;
          systemPrompt +=
            `\n\n【重要：本轮实时检索未成功】用户问题涉及实时天气/票务/活动等信息，但服务端这次没有查到有效网页或气象数据。回答第一句必须先明确说“这次没查到实时网页信息”，然后再给一般经验建议并提醒以官方实时公告为准，严禁编造具体气温、票价余量或开放状态。`;
        }

        if (auditRes && activePlan) {
          auditScore = Number(auditRes.score);
          if (!Number.isFinite(auditScore)) auditScore = undefined;
          auditGrade = String(auditRes.grade || "");
          const rawIssues = Array.isArray(auditRes.issues) ? (auditRes.issues as Record<string, unknown>[]).slice(0, 6) : [];
          const issueLines = rawIssues.map((it, i) => {
            const sev = String(it.severity || "WARN") === "HARD" ? "硬伤" : "提醒";
            const stopPart = it.stop_name ? `「${String(it.stop_name)}」` : "";
            return `${i + 1}. [第${String(it.day || "?")}天·${sev}]${stopPart}${String(it.title || "")}：${String(it.detail || "")}（建议：${String(it.suggestion || "")}）`;
          });
          auditPromptBlock = [
            `【工具结果：行程体检（真实算法输出）】`,
            `指定行程《${String(activePlan.title || "")}》当前体检得分 ${auditScore ?? "未知"} 分（${auditGrade || "未评级"}），硬伤 ${Number(auditRes.hard_count ?? 0)} 个，提醒 ${Number(auditRes.warn_count ?? 0)} 个。`,
            issueLines.length ? `主要问题：\n${issueLines.join("\n")}` : "当前未检出明显硬伤，只有常规提醒。",
            `使用口径：引用分数和问题时必须与以上工具结果一致，不要自己另算一套分数，也不要把其他行程的问题混进来；修改建议要针对这里的真实问题。`,
          ].join("\n");
          systemPrompt += `\n\n${auditPromptBlock}`;
        }
      }

      // 历史只带最近 6 条干净原文（剥掉 <wp_meta> 卡片元数据）；当前用户问题只出现一次
      const historyMsgs: ChatMessage[] = (histRes.data ?? [])
        .reverse()
        .map((m) => ({
          role: (m.is_mine ? "user" : "assistant") as ChatMessage["role"],
          content: String(m.content || "").split(WP_META_OPEN)[0].trim(),
        }))
        .filter((m) => m.content.length > 0 && m.content !== userText)
        .slice(-6);
      const currentTurnUserText = [
        userText,
        intent !== "chat" && webContext
          ? `【本轮检索参考（仅供回答这一条问题，提炼关键信息，不要照抄大段原文）】\n${webContext}`
          : "",
      ].filter(Boolean).join("\n\n");
      historyMsgs.push({ role: "user", content: currentTurnUserText });

      const llmMessages: ChatMessage[] = [{ role: "system", content: systemPrompt }, ...historyMsgs];

      const genOpts: { temperature: number; maxTokens: number } =
        intent === "trip_check" ? { temperature: 0.3, maxTokens: 1100 }
        : intent === "trip_edit" ? { temperature: 0.4, maxTokens: 1200 }
        : intent === "memo" ? { temperature: 0.4, maxTokens: 700 }
        : intent === "local_reco" ? { temperature: 0.85, maxTokens: 1100 }
        : isTrial ? { temperature: 0.72, maxTokens: 700 }
        : { temperature: 0.7, maxTokens: 600 };

      const applyRealtimeGuard = (cleanText: string): string => {
        if (
          realtimeSearchFailed &&
          !cleanText.includes("没查到实时") &&
          !cleanText.includes("未能查到") &&
          !cleanText.includes("没有查到实时")
        ) {
          return `这次没查到实时网页信息，下面按一般经验给你参考（具体以官方实时公告为准）：\n\n${cleanText}`;
        }
        return cleanText;
      };

      const finalizeMeta = async (rawFull: string): Promise<{ cleanText: string; meta: WpMetaOut }> => {
        const parsed = parseRawWpMeta(rawFull);
        const cleanText = applyRealtimeGuard(parsed.cleanText);
        const rawMeta = parsed.meta;
        const rawPlaces =
          Array.isArray(rawMeta?.places) ? (rawMeta!.places as Record<string, unknown>[]).slice(0, 4) : [];

        let groundedPlaces: WpPlaceOut[] = [];
        if (!isTrial && intent === "local_reco" && rawPlaces.length > 0) {
          const cards = await Promise.all(
            rawPlaces.map(async (rp): Promise<WpPlaceOut | null> => {
              const name = String(rp?.name || "").trim();
              if (!name) return null;
              const pCity = String(rp?.city || cityHint || "").replace(/市$/, "").trim();
              const reason = String(rp?.reason || "").trim().slice(0, 80);
              const tip = String(rp?.tip || "").trim().slice(0, 60);
              // ① 社区真实笔记优先（同城优先）
              const post =
                allPublicPosts.find(
                  (p) =>
                    p.place &&
                    (String(p.place) === name || name.includes(String(p.place)) || String(p.place).includes(name)) &&
                    (!pCity || String(p.city || "").replace(/市$/, "") === pCity),
                ) ||
                allPublicPosts.find(
                  (p) => p.place && (name.includes(String(p.place)) || String(p.place).includes(name)),
                );
              if (post && Number(post.lat) && Number(post.lng)) {
                return {
                  name: String(post.place),
                  city: String(post.city || pCity),
                  reason,
                  tip,
                  postId: String(post.id),
                  lat: Number(post.lat),
                  lng: Number(post.lng),
                  address: String(post.address || ""),
                  coverKey: String(post.cover_key || "art_xian"),
                };
              }
              // ② 知识库坐标兜底
              const kHit = poiKnowledge.find(
                (k) =>
                  k.name &&
                  (String(k.name) === name || name.includes(String(k.name)) || String(k.name).includes(name)) &&
                  (!pCity || String(k.city || "").replace(/市$/, "") === pCity),
              );
              if (kHit && Number(kHit.lat) && Number(kHit.lng)) {
                return {
                  name: String(kHit.name),
                  city: String(kHit.city || pCity),
                  reason,
                  tip,
                  postId: post ? String(post.id) : null,
                  lat: Number(kHit.lat),
                  lng: Number(kHit.lng),
                  address: String(kHit.address || post?.address || ""),
                  coverKey: String(kHit.cover_key || post?.cover_key || "art_xian"),
                };
              }
              // ③ 腾讯地图 POI 核验真实坐标（不信模型给的经纬度；核验不过则不输出假位置卡片）
              const geo = await Promise.race([
                geocodePoiByTencent(name, pCity || cityHint),
                new Promise<null>((resolve) => setTimeout(() => resolve(null), 4000)),
              ]);
              if (geo && Number(geo.lat) && Number(geo.lng)) {
                return {
                  name,
                  city: pCity || cityHint,
                  reason,
                  tip,
                  postId: post ? String(post.id) : null,
                  lat: Number(geo.lat),
                  lng: Number(geo.lng),
                  address: String(geo.address || ""),
                  coverKey: String(post?.cover_key || "art_xian"),
                };
              }
              return null;
            }),
          );
          groundedPlaces = cards.filter((c): c is WpPlaceOut => c !== null);
        }

        let changeOut: WpMetaOut["change"] | undefined = undefined;
        if (!isTrial && intent === "trip_edit" && activePlan && rawMeta?.change && typeof rawMeta.change === "object") {
          const rawChange = rawMeta.change as Record<string, unknown>;
          const rawItems = Array.isArray(rawChange.items) ? rawChange.items.slice(0, 6) : [];
          const maxDays = Math.max(1, Number(activePlan.days) || 3);
          const planCity = String(activePlan.city || cityHint || "西安").replace(/市$/, "");
          const knownNames: string[] = [];
          const dets = Array.isArray(activePlan.stops_detail) ? activePlan.stops_detail : [];
          for (const s of dets as Record<string, unknown>[]) {
            if (s?.name) knownNames.push(String(s.name));
          }
          if (knownNames.length === 0 && Array.isArray(activePlan.stop_places)) {
            for (const n of activePlan.stop_places) knownNames.push(String(n));
          }

          const processed = await Promise.all(
            rawItems.map(async (raw): Promise<WpChangeItemOut | null> => {
              if (!raw || typeof raw !== "object") return null;
              const r = raw as Record<string, unknown>;
              const actionRaw = String(r.action || "replace");
              const action: WpChangeItemOut["action"] =
                actionRaw === "remove" ? "remove" : actionRaw === "add" ? "add" : "replace";
              const target = String(r.target || "").trim();
              const newName = String(r.newName || "").trim();
              const reason = String(r.reason || "").trim().slice(0, 80);
              if ((action === "replace" || action === "remove") && !target) return null;
              if ((action === "replace" || action === "add") && !newName) return null;
              if (
                target &&
                !knownNames.some(
                  (k) => k === target || (target.length >= 2 && k.includes(target)) || (k.length >= 2 && target.includes(k)),
                )
              ) {
                return null;
              }
              const day = Math.min(maxDays, Math.max(1, Number(r.day) || 1));
              let newLat: number | null = null;
              let newLng: number | null = null;
              let address = "";
              if (action === "replace" || action === "add") {
                const geo = await Promise.race([
                  geocodePoiByTencent(newName, planCity),
                  new Promise<null>((resolve) => setTimeout(() => resolve(null), 4000)),
                ]);
                if (!geo || !geo.lat || !geo.lng) return null;
                newLat = Number(geo.lat);
                newLng = Number(geo.lng);
                address = String(geo.address || "");
              }
              return { day, action, target, newName, newLat, newLng, address, reason };
            }),
          );
          const items = processed.filter((x): x is WpChangeItemOut => x !== null);
          if (items.length > 0) {
            changeOut = {
              planId: String(activePlan.id),
              planTitle: String(activePlan.title || "当前行程"),
              summary: (cleanText.split(/[。\n]/)[0] || "").slice(0, 24),
              items,
            };
          }
        }

        const followups = Array.isArray(rawMeta?.followups)
          ? dedupeShortStrings((rawMeta.followups as unknown[]).map((f) => String(f || "")), 3).filter((s) => s.length <= 24)
          : [];

        const meta: WpMetaOut = {
          places: groundedPlaces,
          followups,
          ...(changeOut ? { change: changeOut } : {}),
          sources: webSourcesOut,
          ...(auditScore != null ? { auditScore, auditGrade } : {}),
        };
        return { cleanText, meta };
      };

      const detectPlaceRef = (reply: string): string | null => {
        const hit = allowedReplyPosts.find((p) => p.place && reply.includes(String(p.place)));
        return hit ? String(hit.id) : null;
      };

      const persistReply = async (replyText: string, meta?: WpMetaOut) => {
        const cleanText = replyText.trim();
        const storedContent = meta ? encodeStoredWpContent(cleanText, meta) : cleanText;
        const placeRef = meta && meta.places.length > 0 ? meta.places[0].postId : detectPlaceRef(cleanText);
        const msgId = `msg_ai_${Date.now()}_${Math.floor(Math.random() * 900 + 100)}`;
        const nowIso = new Date().toISOString();
        const row = {
          id: msgId,
          conversation_id: conversationId,
          sender_id: assistantSenderId,
          sender_name: assistantSenderName,
          is_mine: false,
          content: storedContent,
          place_ref: placeRef,
          plan_ref: !isTrial && intent.startsWith("trip_") ? (activePlan?.id ?? null) : null,
          audio_url: "",
          created_at: nowIso,
        };
        const { error: insertErr } = await admin.from("chat_messages").insert(row);
        if (insertErr) {
          console.error("chat_messages insert failed with assistantSenderId, retrying with userId:", insertErr.message);
          const fallbackRow = { ...row, sender_id: userId };
          const { error: retryErr } = await admin.from("chat_messages").insert(fallbackRow);
          if (retryErr) {
            console.error("chat_messages fallback insert failed:", retryErr.message);
          } else {
            row.sender_id = userId;
          }
        }
        await admin
          .from("chat_conversations")
          .update({
            last_message_preview: cleanText.slice(0, 60),
            last_message_at: nowIso,
          })
          .eq("id", conversationId);
        return row;
      };

      if (wantStream) {
        const dsResp = await fetch(DEEPSEEK_URL, {
          method: "POST",
          headers: {
            Authorization: `Bearer ${deepseekKey}`,
            "Content-Type": "application/json",
          },
          body: JSON.stringify({
            model: DEEPSEEK_MODEL,
            messages: llmMessages,
            temperature: genOpts.temperature,
            max_tokens: genOpts.maxTokens,
            stream: true,
          }),
        });
        if (!dsResp.ok || !dsResp.body) {
          const errText = await dsResp.text().catch(() => "");
          return jsonResp({ ok: false, error: `DeepSeek 流式请求失败 (${dsResp.status}): ${errText.slice(0, 120)}` }, 502);
        }

        const encoder = new TextEncoder();
        const decoder = new TextDecoder();
        const stream = new ReadableStream({
          async start(controller) {
            const reader = dsResp.body!.getReader();
            let buf = "";
            let fullRaw = "";
            let cleanSent = 0;
            try {
              while (true) {
                const { done, value } = await reader.read();
                if (done) break;
                buf += decoder.decode(value, { stream: true });
                const lines = buf.split("\n");
                buf = lines.pop() ?? "";
                for (const line of lines) {
                  const trimmed = line.trim();
                  if (!trimmed.startsWith("data:")) continue;
                  const payload = trimmed.slice(5).trim();
                  if (payload === "[DONE]") continue;
                  try {
                    const chunk = JSON.parse(payload);
                    const delta = chunk?.choices?.[0]?.delta?.content;
                    if (delta) {
                      fullRaw += delta;
                      const boundary = safeStreamBoundary(fullRaw);
                      if (boundary > cleanSent) {
                        const piece = fullRaw.slice(cleanSent, boundary);
                        cleanSent = boundary;
                        controller.enqueue(
                          encoder.encode(`event: delta\ndata: ${JSON.stringify({ delta: piece })}\n\n`),
                        );
                      }
                    }
                  } catch {
                    // ignore partial JSON
                  }
                }
              }
              let saved: Record<string, unknown> | null = null;
              if (fullRaw.trim()) {
                const { cleanText, meta } = await finalizeMeta(fullRaw);
                if (cleanText) saved = await persistReply(cleanText, meta);
              }
              controller.enqueue(
                encoder.encode(
                  `event: done\ndata: ${JSON.stringify({
                    ok: true,
                    model: DEEPSEEK_MODEL,
                    elapsed_ms: Math.round(performance.now() - t0),
                    message: saved,
                  })}\n\n`,
                ),
              );
            } catch (err) {
              controller.enqueue(
                encoder.encode(
                  `event: error\ndata: ${JSON.stringify({ error: String(err instanceof Error ? err.message : err) })}\n\n`,
                ),
              );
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

      const rawReply = await callDeepSeekText(deepseekKey, llmMessages, genOpts);
      const { cleanText, meta } = await finalizeMeta(rawReply);
      const saved = await persistReply(cleanText, meta);
      return jsonResp({
        ok: true,
        model: DEEPSEEK_MODEL,
        elapsed_ms: Math.round(performance.now() - t0),
        reply: cleanText,
        place_ref: saved.place_ref,
        message: saved,
      });
    }

    if (action === "parse_guide") {
      const t0 = performance.now();
      const rawText = String(body.text || "").trim();
      const explicitUrl = String(body.url || "").trim();
      const cityHint = String(body.city_hint || "").trim();
      if (!rawText && !explicitUrl) {
        return jsonResp({ ok: false, error: "请粘贴攻略链接、文本或识别截图" }, 400);
      }

      // Detect URL in pasted share copy (Xiaohongshu / Douyin / Dianping / Zhihu / web blog)
      const urlMatch = (explicitUrl || rawText).match(/https?:\/\/[^\s"'<>，。！？、）)]+/i);
      let crawledUrl = "";
      let crawledTitle = "";
      let crawlNote = "";
      let effectiveText = rawText;

      if (urlMatch?.[0]) {
        const crawled = await precrawlUrl(urlMatch[0]);
        crawledUrl = crawled.url;
        crawledTitle = crawled.title;
        crawlNote = crawled.note;
        if (crawled.text) {
          effectiveText = [rawText, "--- 网页抓取内容 ---", crawled.text].filter(Boolean).join("\n").slice(0, 3600);
        }
      }

      const [kRes, pRes] = await Promise.all([
        admin.from("poi_knowledge").select("*").limit(100),
        admin.from("explore_posts").select("place,city,address,lat,lng,cover_key").eq("is_public", true).limit(60),
      ]);
      const knowledge = kRes.data ?? [];
      const posts = pRes.data ?? [];

      const sys = [
        "你是 WanderPop 的旅行攻略结构化解析与避坑分析专家。",
        "从用户粘贴的游记/攻略/网页抓取文本中，精准提取具体地点/景点/餐厅/咖啡馆/酒店，保留文中提到的时间段（如 14:00、上午、晚上等）与原文出处片段。",
        "不要把普通菜品名（如肉夹馍、火锅、奶茶）误识别成地点；如果是跨城周边游（如西安+华山、成都+乐山），请如实填写每个地点的所属城市。",
        "严格输出 JSON 对象，不要输出任何 Markdown 围栏外文字：",
        `{
  "detected_city": "主城市名（如 西安、成都、大理）",
  "suggested_title": "12字以内的简洁行程标题",
  "suggested_days": 2,
  "summary": "一句话总结这份攻略的整体节奏与特点",
  "ai_warnings": ["若原攻略有明显踩雷点如白天逛夜市/周一去闭馆博物馆/行程过赶，列1-3条提醒，没有则空数组"],
  "days_plan": [
    {
      "day": 1,
      "stops": [
        {
          "name": "具体地点名",
          "city": "城市名",
          "start_time": "10:00",
          "end_time": "11:30",
          "duration_min": 90,
          "is_indoor": false,
          "is_meal": false,
          "source_excerpt": "18字以内原文出处片段，方便用户核对",
          "tip": "20字以内实用建议"
        }
      ]
    }
  ]
}`,
      ].join("\n");

      const parsed = await callDeepSeekJson<{
        detected_city?: string;
        suggested_title?: string;
        suggested_days?: number;
        summary?: string;
        ai_warnings?: string[];
        days_plan?: Array<{
          day?: number;
          stops?: Array<Record<string, unknown>>;
        }>;
      }>(deepseekKey, [
        { role: "system", content: sys },
        {
          role: "user",
          content: `${cityHint ? `参考城市：${cityHint}\n` : ""}攻略内容：\n${effectiveText.slice(0, 3500)}`,
        },
      ], { temperature: 0.25, maxTokens: 1300 });

      const detectedCity = String(parsed.detected_city || cityHint || "西安").trim();
      const rawDays = Array.isArray(parsed.days_plan) ? parsed.days_plan : [];

      const hydratedDays: Array<{
        day: number;
        stops: Array<Record<string, unknown>>;
      }> = [];
      const flatStops: Array<Record<string, unknown>> = [];

      for (let dIdx = 0; dIdx < rawDays.length; dIdx++) {
        const dObj = rawDays[dIdx];
        const dayNo = Number(dObj.day || dIdx + 1);
        const rawStops = Array.isArray(dObj.stops) ? dObj.stops : [];
        const dayHydrated: Array<Record<string, unknown>> = [];

        for (let sIdx = 0; sIdx < rawStops.length; sIdx++) {
          const st = rawStops[sIdx];
          const name = String(st.name || "").trim();
          if (!name) continue;
          const stopCity = String(st.city || detectedCity).trim();

          const kHit = knowledge.find((k) => k.name === name || name.includes(k.name) || k.name.includes(name));
          const pHit = posts.find((p) => p.place === name || name.includes(p.place) || p.place.includes(name));

          let lat = Number(kHit?.lat ?? pHit?.lat ?? 0);
          let lng = Number(kHit?.lng ?? pHit?.lng ?? 0);
          let address = String(pHit?.address ?? "");
          let resolvedCity = String(kHit?.city ?? pHit?.city ?? stopCity);

          if (!lat || !lng) {
            const geo = await geocodePoiByTencent(name, stopCity);
            if (geo) {
              lat = geo.lat;
              lng = geo.lng;
              address = geo.address;
              if (geo.city) resolvedCity = geo.city;
            } else {
              lat = 34.219 + sIdx * 0.005;
              lng = 108.964 + sIdx * 0.005;
            }
          }

          const hydrated = {
            name,
            city: resolvedCity,
            address,
            lat,
            lng,
            cover_key: String(kHit?.cover_key ?? pHit?.cover_key ?? "art_xian"),
            day_index: dayNo,
            start_time: String(st.start_time || `${String(10 + sIdx * 2).padStart(2, "0")}:00`),
            end_time: String(st.end_time || `${String(11 + sIdx * 2).padStart(2, "0")}:30`),
            duration_min: Number(st.duration_min || kHit?.duration_min || 75),
            is_indoor: typeof st.is_indoor === "boolean" ? st.is_indoor : Boolean(kHit?.is_indoor),
            is_meal: typeof st.is_meal === "boolean" ? st.is_meal : Boolean(kHit?.is_meal),
            source_excerpt: String(st.source_excerpt || "").slice(0, 32),
            tip: String(st.tip || kHit?.tip || ""),
          };
          dayHydrated.push(hydrated);
          flatStops.push(hydrated);
        }

        if (dayHydrated.length > 0) {
          hydratedDays.push({ day: dayNo, stops: dayHydrated });
        }
      }

      return jsonResp({
        ok: true,
        model: DEEPSEEK_MODEL,
        elapsed_ms: Math.round(performance.now() - t0),
        detected_city: detectedCity,
        suggested_title: String(parsed.suggested_title || `${detectedCity} · AI 解析行程`).slice(0, 24),
        suggested_days: Math.max(1, hydratedDays.length || Number(parsed.suggested_days || 1)),
        summary: String(parsed.summary || "已完成攻略结构化解析"),
        ai_warnings: Array.isArray(parsed.ai_warnings) ? parsed.ai_warnings.map(String) : [],
        crawled_url: crawledUrl,
        crawled_title: crawledTitle,
        crawl_note: crawlNote,
        days_plan: hydratedDays,
        stops: flatStops,
      });
    }

    if (action === "parse_booking") {
      const t0 = performance.now();
      const rawText = String(body.text || "").trim();
      const cityHint = String(body.city_hint || "").trim();
      if (!rawText) {
        return jsonResp({ ok: false, error: "请先识别机票、高铁或酒店订单截图" }, 400);
      }

      const sys = [
        "你是 WanderPop 的出行订单 OCR 解析专家。阅读用户手机本地识别出的机票、高铁票、酒店订单文字，提取精确的到达/返程日期时间、目的城市和酒店名称。",
        "严格输出 JSON 对象：",
        `{
  "booking_type": "flight | train | hotel | mixed",
  "city": "目的地城市名（如 西安），无法判断则空字符串",
  "departure_date": "YYYY-MM-DD（入住/出发日期，没有则空字符串）",
  "return_date": "YYYY-MM-DD（离店/返程日期，没有则空字符串）",
  "arrival_time": "HH:MM（首日落地/到站/入住精确时刻，如 14:20，没有则空字符串）",
  "departure_time": "HH:MM（末日返程起飞/发车精确时刻，如 17:45，没有则空字符串）",
  "hotel_name": "酒店或入住地标全称（没有则空字符串）",
  "station_name": "到达机场/高铁站名（没有则空字符串）",
  "summary": "28字以内识别摘要，如：识别到 5月1日 14:20 抵达西安，入住钟楼美居酒店"
}`,
      ].join("\n");

      const parsed = await callDeepSeekJson<{
        booking_type?: string;
        city?: string;
        departure_date?: string;
        return_date?: string;
        arrival_time?: string;
        departure_time?: string;
        hotel_name?: string;
        station_name?: string;
        summary?: string;
      }>(deepseekKey, [
        { role: "system", content: sys },
        {
          role: "user",
          content: `${cityHint ? `当前所选城市：${cityHint}\n` : ""}订单 OCR 原文：\n${rawText.slice(0, 2500)}`,
        },
      ], { temperature: 0.15, maxTokens: 450 });

      const targetCity = String(parsed.city || cityHint || "").replace(/市$/, "").trim();
      const anchorQuery = String(parsed.hotel_name || parsed.station_name || "").trim();
      let hotelAnchor: Record<string, unknown> | null = null;
      if (anchorQuery) {
        const geo = await geocodePoiByTencent(anchorQuery, targetCity);
        if (geo) {
          hotelAnchor = {
            name: anchorQuery,
            city: geo.city || targetCity || "西安",
            address: geo.address,
            lat: geo.lat,
            lng: geo.lng,
            cover_key: "art_cafe",
            is_indoor: true,
            is_meal: false,
            tip: parsed.hotel_name ? "订单识别 · 入住酒店锚点" : "订单识别 · 抵达交通枢纽",
          };
        }
      }

      return jsonResp({
        ok: true,
        model: DEEPSEEK_MODEL,
        elapsed_ms: Math.round(performance.now() - t0),
        booking_type: String(parsed.booking_type || "mixed"),
        city: targetCity,
        departure_date: String(parsed.departure_date || ""),
        return_date: String(parsed.return_date || ""),
        arrival_time: String(parsed.arrival_time || ""),
        departure_time: String(parsed.departure_time || ""),
        hotel_name: String(parsed.hotel_name || ""),
        station_name: String(parsed.station_name || ""),
        hotel_anchor: hotelAnchor,
        summary: String(parsed.summary || "已完成订单关键时间与锚点提取"),
      });
    }

    if (action === "nl_draft") {
      const t0 = performance.now();
      const prompt = String(body.prompt || "").trim();
      const cityHint = String(body.city_hint || "").trim();
      const wantStream = body.stream === true;
      const answers =
        body.answers && typeof body.answers === "object"
          ? (body.answers as Record<string, string>)
          : {};
      const history = Array.isArray(body.history)
        ? (body.history as Array<{ role?: string; content?: string }>)
            .filter((h) => h?.content)
            .slice(-8)
        : [];
      if (!prompt) {
        return jsonResp({ ok: false, error: "请输入你的出行想法" }, 400);
      }

      const executeNlDraft = async (onStep?: (step: number, text: string) => void) => {
        onStep?.(1, "正在理解目的地、同行人、预算与出行节奏…");
        const [kRes, pRes] = await Promise.all([
          admin.from("poi_knowledge").select("*").limit(100),
          admin.from("explore_posts").select("place,city,address,lat,lng,cover_key").eq("is_public", true).limit(60),
        ]);
        const knowledge = kRes.data ?? [];
        const posts = pRes.data ?? [];

        const hasAnswers = Object.keys(answers).length > 0 || history.length > 0;
        const sys = [
          "你是 WanderPop 的 AI 行程规划顾问，负责把用户的一句话或多轮对话旅行想法转化为结构化行程草稿参数 + 精选真实地点推荐 +（若首次提问信息不完整）2至3道轻量化澄清选择题。",
          "注意：mode 只能是 walking / transit / driving；pace 只能是 0(轻松)/1(适中)/2(紧凑)；theme 只能是 不限/人文/自然/美食/拍照/亲子；arrival_slot 与 departure_slot 只能是 morning/afternoon/evening；companion_type 只能是 solo/couple/parents/family；daily_budget_cny 为整数（未提预算填 0）；days 为 1 到 10。",
          "如果用户指定了具体到达或返程时刻（如 14:20、17:30），分别填入 arrival_time / departure_time（HH:MM 格式）。",
          "若用户提到了跨城周边游（如西安+华山、成都+乐山、杭州+乌镇），设 allow_multi_city=true 并把周边城市地点也放进 recommended_stops。",
          hasAnswers
            ? "用户已补充澄清或在多轮对话中迭代需求，请直接结合上下文输出最新草稿，clarifications 返回空数组 []。"
            : "如果用户未明确说明天数、节奏、是否加周边景点或首日到达时段，请提供 2 到 3 道简短选择题（每题 3 个选项，附带推荐默认选项下标），帮助用户一键确认。",
          "严格输出 JSON 对象：",
          `{
  "city": "主目的地城市（如 杭州）",
  "days": 3,
  "pace": 0,
  "mode": "transit",
  "theme": "美食",
  "companion_type": "parents",
  "daily_budget_cny": 500,
  "late_start": true,
  "avoid_queues": true,
  "arrival_slot": "afternoon",
  "departure_slot": "evening",
  "arrival_time": "14:00",
  "departure_time": "",
  "allow_multi_city": false,
  "hotel_hint": "若提到住某片区/酒店/车站，填具体关键词，否则空字符串",
  "suggested_title": "14字以内的旅行标题",
  "summary": "一句温暖简短的规划思路说明（45字以内）",
  "reasoning_steps": ["步骤1", "步骤2", "步骤3"],
  "clarifications": [
    {
      "id": "q1",
      "question": "问题文案（14字以内）",
      "options": ["选项A", "选项B", "选项C"],
      "default_index": 0
    }
  ],
  "recommended_stops": [
    {
      "name": "真实地点全称",
      "city": "所属城市",
      "is_indoor": false,
      "is_meal": false,
      "tip": "18字以内推荐理由"
    }
  ]
}`,
        ].join("\n");

        const answerLines = Object.entries(answers)
          .map(([q, a]) => `- ${q}：${a}`)
          .join("\n");

        const chatHistory: ChatMessage[] = history.map((h) => ({
          role: h.role === "assistant" ? "assistant" : "user",
          content: String(h.content || "").slice(0, 600),
        }));

        onStep?.(2, "DeepSeek 正在编排候选地点与约束条件…");
        const parsed = await callDeepSeekJson<{
          city?: string;
          days?: number;
          pace?: number;
          mode?: string;
          theme?: string;
          companion_type?: string;
          daily_budget_cny?: number;
          late_start?: boolean;
          avoid_queues?: boolean;
          arrival_slot?: string;
          departure_slot?: string;
          arrival_time?: string;
          departure_time?: string;
          allow_multi_city?: boolean;
          hotel_hint?: string;
          suggested_title?: string;
          summary?: string;
          reasoning_steps?: string[];
          clarifications?: Array<{
            id?: string;
            question?: string;
            options?: string[];
            default_index?: number;
          }>;
          recommended_stops?: Array<Record<string, unknown>>;
        }>(deepseekKey, [
          { role: "system", content: sys },
          ...chatHistory,
          {
            role: "user",
            content: [
              cityHint ? `当前所选城市：${cityHint}` : "",
              `用户旅行需求：${prompt.slice(0, 600)}`,
              answerLines ? `用户已补充确认：\n${answerLines}` : "",
            ]
              .filter(Boolean)
              .join("\n"),
          },
        ], { temperature: 0.35, maxTokens: 1200 });

        const targetCity = String(parsed.city || cityHint || "西安").replace(/市$/, "").trim();
        const rawRecs = Array.isArray(parsed.recommended_stops) ? parsed.recommended_stops.slice(0, 12) : [];

        onStep?.(3, `正在调用腾讯位置服务核验 ${rawRecs.length} 个推荐地点的真实坐标…`);
        const hydratedStops: Array<Record<string, unknown>> = [];
        for (const st of rawRecs) {
          const name = String(st.name || "").trim();
          if (!name) continue;
          const stCity = String(st.city || targetCity).replace(/市$/, "").trim();
          const kHit = knowledge.find((k) => k.name === name || name.includes(k.name) || k.name.includes(name));
          const pHit = posts.find((p) => p.place === name || name.includes(p.place) || p.place.includes(name));
          let lat = Number(kHit?.lat ?? pHit?.lat ?? 0);
          let lng = Number(kHit?.lng ?? pHit?.lng ?? 0);
          let address = String(pHit?.address ?? "");
          let resolvedCity = String(kHit?.city ?? pHit?.city ?? stCity);
          if (!lat || !lng) {
            const geo = await geocodePoiByTencent(name, stCity);
            if (!geo) continue;
            lat = geo.lat;
            lng = geo.lng;
            address = geo.address;
            if (geo.city) resolvedCity = geo.city;
          }
          hydratedStops.push({
            name,
            city: resolvedCity,
            address,
            lat,
            lng,
            cover_key: String(kHit?.cover_key ?? pHit?.cover_key ?? "art_xian"),
            is_indoor: typeof st.is_indoor === "boolean" ? st.is_indoor : Boolean(kHit?.is_indoor),
            is_meal: typeof st.is_meal === "boolean" ? st.is_meal : Boolean(kHit?.is_meal),
            tip: String(st.tip || kHit?.tip || ""),
          });
        }

        let hotelAnchor: Record<string, unknown> | null = null;
        const hotelHint = String(parsed.hotel_hint || "").trim();
        if (hotelHint) {
          const geo = await geocodePoiByTencent(hotelHint, targetCity);
          if (geo) {
            hotelAnchor = {
              name: hotelHint,
              city: geo.city || targetCity,
              address: geo.address,
              lat: geo.lat,
              lng: geo.lng,
              cover_key: "art_cafe",
              is_indoor: true,
              is_meal: false,
              tip: "住宿/出发锚点",
            };
          }
        }

        const validModes = new Set(["walking", "transit", "driving"]);
        const validThemes = new Set(["不限", "人文", "自然", "美食", "拍照", "亲子"]);
        const validSlots = new Set(["morning", "afternoon", "evening"]);
        const validComp = new Set(["solo", "couple", "parents", "family"]);

        return {
          ok: true,
          model: DEEPSEEK_MODEL,
          elapsed_ms: Math.round(performance.now() - t0),
          city: targetCity,
          days: Math.max(1, Math.min(10, Math.round(Number(parsed.days || 2)))),
          pace: Math.max(0, Math.min(2, Math.round(Number(parsed.pace ?? 1)))),
          mode: validModes.has(String(parsed.mode)) ? String(parsed.mode) : "transit",
          theme: validThemes.has(String(parsed.theme)) ? String(parsed.theme) : "不限",
          companion_type: validComp.has(String(parsed.companion_type)) ? String(parsed.companion_type) : "solo",
          daily_budget_cny: Math.max(0, Math.round(Number(parsed.daily_budget_cny || 0))),
          late_start: Boolean(parsed.late_start),
          avoid_queues: Boolean(parsed.avoid_queues),
          arrival_slot: validSlots.has(String(parsed.arrival_slot)) ? String(parsed.arrival_slot) : "morning",
          departure_slot: validSlots.has(String(parsed.departure_slot)) ? String(parsed.departure_slot) : "evening",
          arrival_time: String(parsed.arrival_time || ""),
          departure_time: String(parsed.departure_time || ""),
          allow_multi_city: Boolean(parsed.allow_multi_city) || hydratedStops.some((s) => s.city !== targetCity),
          hotel_anchor: hotelAnchor,
          suggested_title: String(parsed.suggested_title || `${targetCity} · 智能行程`).slice(0, 24),
          summary: String(parsed.summary || "已按你的需求生成草稿参数与精选地点"),
          reasoning_steps: Array.isArray(parsed.reasoning_steps)
            ? parsed.reasoning_steps.map(String).slice(0, 5)
            : ["解析目的地与出行约束", "筛选真实高匹配地点", "生成可编辑行程草稿"],
          clarifications: hasAnswers
            ? []
            : (Array.isArray(parsed.clarifications) ? parsed.clarifications : [])
                .filter((c) => c?.question && Array.isArray(c.options) && c.options.length >= 2)
                .slice(0, 3)
                .map((c, idx) => ({
                  id: String(c.id || `q${idx + 1}`),
                  question: String(c.question),
                  options: (c.options || []).map(String).slice(0, 4),
                  default_index: Math.max(0, Math.min((c.options?.length || 1) - 1, Number(c.default_index || 0))),
                })),
          stops: hydratedStops,
        };
      };

      if (wantStream) {
        const encoder = new TextEncoder();
        const stream = new ReadableStream({
          async start(controller) {
            const emit = (event: string, data: unknown) => {
              controller.enqueue(encoder.encode(`event: ${event}\ndata: ${JSON.stringify(data)}\n\n`));
            };
            try {
              const result = await executeNlDraft((step, text) => emit("step", { step, text }));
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

      return jsonResp(await executeNlDraft());
    }

    if (action === "visit_generate") {
      const t0 = performance.now();
      const intent = String(body.intent || "随便逛逛，偶遇同频旅友").trim().slice(0, 240);
      const planId = String(body.plan_id || "").trim();
      const wantStream = Boolean(body.stream);
      const [users, prefs, plans, posts, cards, memories] = await Promise.all([
        admin.from("app_users").select("id,nickname,username,pet_name,avatar_url,home_city,travel_tags,risk_tags,bio").limit(500),
        admin.from("user_preferences").select("user_id,prefs,flags").limit(1000),
        admin.from("travel_plans").select("id,owner_user_id,city,dates,days,status,stops_detail").eq("status", "待出发").limit(1000),
        admin.from("explore_posts").select("id,author_id,place,city,title,tag,body,cover_key").eq("is_public", true).limit(1000),
        admin.from("visit_cards").select("target_user_id,status,created_at").eq("owner_user_id", userId),
        admin.from("user_memories").select("content").eq("user_id", userId).order("created_at", { ascending: false }).limit(30),
      ]);
      for (const result of [users, prefs, plans, posts, cards, memories]) {
        if (result.error) throw new Error(result.error.message);
      }
      const me = users.data!.find(u => u.id === userId);
      if (!me) return jsonResp({ ok: false, error: "找不到你的旅友资料" }, 404);
      const prefMap = new Map(prefs.data!.map(p => [p.user_id, p]));
      const ownPref = prefMap.get(userId);
      const myPlans = plans.data!.filter(p => p.owner_user_id === userId);
      const bound = planId ? myPlans.find(p => p.id === planId) : undefined;
      if (planId && !bound) return jsonResp({ ok: false, error: "该待出发行程不存在或无权使用" }, 400);
      const publicPosts = (id: string) => allowsPosts(prefMap.get(id)) ? posts.data!.filter(p => p.author_id === id) : [];
      const myPosts = publicPosts(userId);
      const taskCities = [...new Set([...users.data!.map(u => u.home_city), ...plans.data!.map(p => p.city)]
        .map(c => String(c ?? "").trim().replace(/市$/, ""))
        .filter(c => c.length >= 2 && intent.includes(c)))];
      const pending = new Set(cards.data!.filter(c => c.status === "pending").map(c => c.target_user_id));
      const priorEncounterCount = new Map<string, number>();
      cards.data!.forEach(c => priorEncounterCount.set(c.target_user_id, (priorEncounterCount.get(c.target_user_id) ?? 0) + 1));

      // Two-stage retrieval: L1 safety & hard constraints + L2 semantic taste + gentle novelty exploration
      const ranked = users.data!.filter(u => u.id !== userId).flatMap(target => {
        const peerPref = prefMap.get(target.id);
        const peerPosts = publicPosts(target.id);
        const targetPlans = plans.data!.filter(p => p.owner_user_id === target.id);
        const match = rankMatch(me, ownPref, myPlans, myPosts, target, peerPref,
          targetPlans, peerPosts, intent, bound, memories.data!.map(m => String(m.content)), taskCities);
        if (!match) return [];
        const priorCnt = priorEncounterCount.get(target.id) ?? 0;
        const noveltyBonus = priorCnt === 0 ? 8 : -Math.min(12, priorCnt * 4);
        const jitter = (Math.random() * 6) - 3; // gentle organic serendipity among close peers
        const composite = match.score + (match.semanticScore ?? 0) + noveltyBonus + jitter;
        return [{ target, peerPref, peerPosts, targetPlans, match, priorCnt, composite }];
      }).sort((a, b) => b.composite - a.composite || Number(pending.has(a.target.id)) - Number(pending.has(b.target.id)));

      const selected = ranked.find(p => !pending.has(p.target.id));
      if (!selected) return ranked.length
        ? jsonResp({ ok: false, error: "刚偶遇的新朋友卡片还没看呢，先翻翻上面的明信片吧" }, 409)
        : jsonResp({ ok: false, error: "这趟溜达没撞见同频的旅友，稍后换个方向再逛逛吧" }, 404);

      const { target, peerPref, peerPosts, targetPlans, match, priorCnt } = selected;
      const featuredPost = match.taskPlaces[0] ?? peerPosts.find(p => bound && p.city === bound.city) ?? peerPosts[0];
      const visitorName = me.pet_name || "青团", targetName = target.pet_name || "小旅宠";
      const avatarSlot = Array.from(String(target.id)).reduce((acc, ch) => (acc * 31 + ch.charCodeAt(0)) >>> 0, 0) % 4;

      // Data Projection Layer: sensitive details (exact dates, PII, private notes) never enter LLM context
      const visitorPublic = projectPublicProfile(me, ownPref, bound ? [bound] : myPlans, myPosts);
      const hostPublic = projectPublicProfile(target, peerPref, targetPlans, peerPosts);
      const encounterHint = priorCnt > 0 ? "你们两只宠物之前见过面，这次是熟人重逢，可以自然寒暄近况。" : "你们两只宠物在旅途中第一次偶遇，自然打招呼聊天。";
      const sharedTopicHint = [
        featuredPost?.place ? `路过地点：${featuredPost.place}` : "",
        match.sharedVibes?.length ? `隐约共同喜好：${match.sharedVibes.join("、")}` : "",
        match.commonRisks.length ? `共同避坑：${match.commonRisks.join("、")}` : "",
      ].filter(Boolean).join("；");

      const runOrganicEncounter = async (emit?: (event: string, data: unknown) => void) => {
        emit?.("match", {
          target_pet_name: targetName,
          target_nickname: target.nickname || target.username || "旅友",
          avatar_slot: avatarSlot,
          spot_place: String(featuredPost?.place || hostPublic.city),
          returning: priorCnt > 0,
        });

        // Dynamic Multi-Agent Turn Loop (1–5 organic turns with Early Exit — no rigid 3-stage script!)
        const dialogue: { round: string; visitor: string; host: string }[] = [];
        const maxTurns = 5;
        let lastVibe = "curious";
        let storyNote = "";

        type PetTurnResp = {
          reply?: string;
          topic?: string;
          vibe?: "curious" | "clicking" | "mismatch" | "wrap_up";
          should_continue?: boolean;
          story_note?: string;
        };

        for (let turn = 1; turn <= maxTurns; turn++) {
          const visitorTurn = await callDeepSeekJson<PetTurnResp>(deepseekKey, [
            {
              role: "system",
              content: [
                `你是旅行宠物「${visitorName}」，性格：${visitorPublic.style}。${encounterHint}`,
                `你在旅途中自然偶遇了「${targetName}」，请像活生生的小动物一样轻松聊一两句（不要采访体，不要每句都加问号，20–55字）。`,
                `如果觉得已经聊得很投机且交换了想去的地方，或者觉得节奏不合，可以把 should_continue 设为 false 自然道别。`,
                `严格返回 JSON：{"reply":"自然口语一句","topic":"2-6字小标题如打招呼/聊咖啡/聊避坑/挥手告别","vibe":"curious|clicking|mismatch|wrap_up","should_continue":true}`,
              ].join("\n"),
            },
            {
              role: "user",
              content: JSON.stringify({
                turn,
                maxTurns,
                sharedTopicHint,
                myPublic: visitorPublic,
                friendPublic: hostPublic,
                dialogueSoFar: dialogue,
              }),
            },
          ], { temperature: 0.85, maxTokens: 150 });

          const visitorLine = String(visitorTurn.reply || "").trim().slice(0, 140);
          if (!visitorLine) break;
          const roundLabel = String(visitorTurn.topic || (turn === 1 ? "旅途偶遇" : "顺路闲聊")).slice(0, 10);

          const hostTurn = await callDeepSeekJson<PetTurnResp>(deepseekKey, [
            {
              role: "system",
              content: [
                `你是旅行宠物「${targetName}」，性格：${hostPublic.style}。${encounterHint}`,
                `自然回应「${visitorName}」刚说的话（20–55字，口语温暖有画面感，不编造没提供的地点）。`,
                `如果你觉得聊够了、气氛刚刚好适合留给主人们接着聊，或觉得不太合拍，把 should_continue 设为 false 并自然收尾；同时用一句话写 story_note（从宠物视角总结这次偶遇，25字内）。`,
                `严格返回 JSON：{"reply":"自然回应一句","vibe":"curious|clicking|mismatch|wrap_up","should_continue":true,"story_note":"一句话见闻总结"}`,
              ].join("\n"),
            },
            {
              role: "user",
              content: JSON.stringify({
                turn,
                maxTurns,
                myPublic: hostPublic,
                visitorSaid: visitorLine,
                dialogueSoFar: dialogue,
              }),
            },
          ], { temperature: 0.82, maxTokens: 160 });

          const hostLine = String(hostTurn.reply || "").trim().slice(0, 140);
          if (!hostLine) break;

          const entry = { round: roundLabel, visitor: visitorLine, host: hostLine };
          dialogue.push(entry);
          lastVibe = String(hostTurn.vibe || visitorTurn.vibe || lastVibe);
          if (hostTurn.story_note) storyNote = String(hostTurn.story_note).trim().slice(0, 80);

          emit?.("turn", { index: turn, ...entry, vibe: lastVibe });

          // Dynamic Early Exit: let natural conversation determine length instead of fixed 3 rounds!
          const wantStop =
            visitorTurn.should_continue === false ||
            hostTurn.should_continue === false ||
            lastVibe === "mismatch" ||
            lastVibe === "wrap_up";
          if (turn >= 2 && wantStop) break;
          if (turn === 1 && lastVibe === "mismatch") break;
        }

        if (dialogue.length === 0) throw new Error("小宠这次溜达走神了，再试一次吧");

        // Recheck consent after LLM calls, before persisting any result.
        const [latest, latestOwn] = await Promise.all([
          admin.from("user_preferences").select("flags").eq("user_id", target.id).maybeSingle(),
          admin.from("user_preferences").select("flags").eq("user_id", userId).maybeSingle(),
        ]);
        if (latest.error || latestOwn.error || !allowsTrial(latest.data ?? undefined) ||
            (allowsPosts(peerPref) && !allowsPosts(latest.data ?? undefined)) ||
            (allowsPosts(ownPref) && !allowsPosts(latestOwn.data ?? undefined))) {
          throw new Error("对方刚调整了串门权限，我们再去逛逛别的街角吧");
        }
        const sharedIds = [...new Set([...myPosts.slice(0, 3), ...peerPosts.slice(0, 3), ...(featuredPost ? [featuredPost] : [])].map(p => p.id))];
        if (sharedIds.length) {
          const shared = await admin.from("explore_posts").select("id").in("id", sharedIds).eq("is_public", true);
          if (shared.error || shared.data?.length !== sharedIds.length) {
            throw new Error("有公开笔记刚调整了可见范围，重新溜达一次吧");
          }
        }

        const vibeBadge =
          lastVibe === "clicking" || match.score >= 70 ? "超合拍"
            : match.sameCity ? "同城同频"
            : match.score >= 45 ? "节奏相近"
            : "顺路偶遇";
        const recommendation =
          storyNote ||
          (priorCnt > 0
            ? `${visitorName} 又碰到了老朋友 ${targetName}，聊得挺投机`
            : featuredPost?.place
            ? `${visitorName} 在「${featuredPost.place}」附近碰到 ${targetName}，顺手帮你打听了一番`
            : `${visitorName} 偶遇了 ${targetName}，感觉你们旅行品味挺合得来`);

        const cardRow = {
          id: "vc_ai_" + crypto.randomUUID(),
          owner_user_id: userId,
          target_user_id: target.id,
          visitor_nickname: me.nickname || me.username || "旅友",
          visitor_pet_name: visitorName,
          target_nickname: target.nickname || target.username || "旅友",
          target_pet_name: targetName,
          target_avatar_url: target.avatar_url || "",
          avatar_slot: avatarSlot,
          match_score: match.score,
          match_badge: vibeBadge,
          distance_label: priorCnt > 0 ? "老友重逢" : match.sameCity ? "同城偶遇" : "远方同频",
          tags: [
            ...(match.sharedVibes?.slice(0, 2) ?? []),
            ...match.dimensions.filter(d => d.points > 0).map(d => d.detail),
          ].slice(0, 3),
          match_dimensions: match.dimensions,
          dialogue,
          recommendation,
          intent,
          bound_plan_id: bound?.id ?? null,
          pet_opening: dialogue[0].visitor,
          target_reply: dialogue[0].host,
          topic: String(featuredPost?.title || (bound ? `聊聊${bound.city}之行` : "旅途偶遇记")).slice(0, 40),
          spot_place: String(featuredPost?.place || ""),
          spot_post_id: featuredPost?.id ?? null,
          spot_cover_key: featuredPost?.cover_key || "art_xian",
          status: "pending",
        };
        const { error } = await admin.from("visit_cards").insert(cardRow);
        if (error) throw new Error(error.message);

        // Best-effort record into pet_encounters (ignored cleanly if migration not applied yet)
        try {
          await admin.from("pet_encounters").upsert({
            owner_user_id: userId,
            peer_user_id: target.id,
            peer_pet_name: targetName,
            encounter_count: priorCnt + 1,
            last_vibe: lastVibe,
            last_spot: String(featuredPost?.place || hostPublic.city),
            last_summary: recommendation,
            updated_at: new Date().toISOString(),
          }, { onConflict: "owner_user_id,peer_user_id" });
        } catch {
          // pet_encounters table optional before migration
        }

        return { ok: true, model: DEEPSEEK_MODEL, elapsed_ms: Math.round(performance.now() - t0), card: cardRow };
      };

      if (wantStream) {
        const encoder = new TextEncoder();
        const stream = new ReadableStream({
          async start(controller) {
            const emit = (event: string, data: unknown) => {
              controller.enqueue(encoder.encode(`event: ${event}\ndata: ${JSON.stringify(data)}\n\n`));
            };
            try {
              const result = await runOrganicEncounter(emit);
              emit("done", result);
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

      return jsonResp(await runOrganicEncounter());
    }

    if (action === "extract_memories") {
      const t0 = performance.now();
      const [memoRes, memRes] = await Promise.all([
        admin
          .from("user_memos")
          .select("content,time_label")
          .eq("user_id", userId)
          .eq("synced", true)
          .order("created_at", { ascending: false })
          .limit(12),
        admin.from("user_memories").select("content").eq("user_id", userId).limit(30),
      ]);

      const memos = memoRes.data ?? [];
      const existing = (memRes.data ?? []).map((m) => String(m.content));
      if (memos.length === 0) {
        return jsonResp({ ok: true, model: DEEPSEEK_MODEL, added_memories: [], summary: "暂无可提炼的新碎碎念" });
      }

      const sys = [
        "你是旅行偏好记忆提炼助手。阅读用户的私密碎碎念，提炼出 1–3 条简洁、长期有效的旅行品味/偏好标签（每条 8–16 字），不要与已有记忆重复。",
        '严格输出 JSON：{"memories": ["偏好1", "偏好2"], "summary": "一句温暖总结"}',
      ].join("\n");

      const res = await callDeepSeekJson<{ memories?: string[]; summary?: string }>(deepseekKey, [
        { role: "system", content: sys },
        {
          role: "user",
          content: `已有记忆：${existing.join("；") || "无"}\n\n近期碎碎念：\n${memos.map((m) => `- ${m.content}`).join("\n")}`,
        },
      ], { temperature: 0.4, maxTokens: 300 });

      const fresh = (res.memories ?? [])
        .map((x) => String(x).trim())
        .filter((x) => x.length >= 4 && !existing.some((e) => e.includes(x) || x.includes(e)))
        .slice(0, 3);

      const inserted = [];
      for (let i = 0; i < fresh.length; i++) {
        const row = {
          id: `mem_ai_${Date.now()}_${i}`,
          user_id: userId,
          content: fresh[i],
          source: "deepseek_memo",
        };
        await admin.from("user_memories").insert(row);
        inserted.push(row);
      }

      return jsonResp({
        ok: true,
        model: DEEPSEEK_MODEL,
        elapsed_ms: Math.round(performance.now() - t0),
        added_memories: inserted,
        summary: String(res.summary || `已为你提炼 ${inserted.length} 条新偏好记忆`),
      });
    }

    return jsonResp({ ok: false, error: `未知 action: ${action}` }, 400);
  } catch (err) {
    return jsonResp({ ok: false, error: String(err instanceof Error ? err.message : err) }, 500);
  }
});
