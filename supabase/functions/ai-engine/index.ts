import { allowsTrial, allowsPosts, petStyle, rankMatch } from "./matching.ts";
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

function buildCompanionSystemPrompt(ctx: {
  me: Record<string, unknown> | null;
  flags: Record<string, boolean>;
  prefs: Record<string, number>;
  memories: string[];
  activePlan: Record<string, unknown> | null;
  otherPlans: Array<Record<string, unknown>>;
  memos: Array<Record<string, unknown>>;
  knownPlaces: string[];
}): string {
  const nickname = String(ctx.me?.nickname || "小熊漫游家");
  const petName = String(ctx.me?.pet_name || "青团");
  const homeCity = String(ctx.me?.home_city || "西安");
  const activeFlags = Object.entries(ctx.flags)
    .filter(([, v]) => v)
    .map(([k]) => k);
  const activePlanLine = ctx.activePlan
    ? `【当前活跃行程（查硬伤必须仅以此为准）】：${formatPlanDetail(ctx.activePlan)}`
    : "主人暂无待出发行程。";
  const otherPlanTitles = ctx.otherPlans
    .slice(0, 3)
    .map((p) => `《${p.title}》（${p.dates}）`)
    .join("、");
  const memoLines = ctx.memos.slice(0, 6).map((m) => `- [${m.time_label}] ${m.content}`);

  return [
    `你是「${nickname}」的专属 AI 旅行宠物分身「${petName}」，生活在 WanderPop（远迹旅行）App 中。`,
    `性格：温暖、机灵、像真正懂主人的出行搭子，回复简洁自然、有画面感，避免官僚套话和长篇大论（通常 70–180 字即可，涉及行程体检或攻略时可分点说清）。`,
    `主人资料：常驻 ${homeCity}；个性签名：${ctx.me?.bio || "爱慢慢走"}。`,
    `主人明确雷区/硬偏好：${activeFlags.length > 0 ? activeFlags.join("、") : "暂无特别雷区"}。`,
    `你记住的主人旅行记忆：${ctx.memories.length > 0 ? ctx.memories.join("；") : "喜欢小众慢游"}。`,
    activePlanLine,
    otherPlanTitles ? `其他历史计划（仅作背景，未追问时不要混淆）：${otherPlanTitles}` : "",
    memoLines.length > 0 ? `主人最近的私密碎碎念：\n${memoLines.join("\n")}` : "",
    `社区热门真实打卡点参考：${ctx.knownPlaces.slice(0, 14).join("、")}。`,
    `严格事实守则：`,
    `1. 如果主人说「查行程硬伤」或询问行程问题，必须在开头明确写出正在检查的【当前活跃行程】标题与日期，且**只能引用上方当前活跃行程中真实列出的站点名和时间段，严禁编造不存在的站点或把多份历史计划混在一起**；结合雷区给出可执行建议，并提醒可点行程页「行程体检判官」或「行中突发调整」。`,
    `2. 如果主人说「整理最近碎碎念」，请直接基于上面的真实碎碎念帮主人提炼出 2–3 条出行灵感或偏好洞察。`,
    `3. 推荐具体地点时优先提及社区已有真实地点名（如大唐不夜城、曲江隐世咖啡、长安十二时辰、洱海生态廊道、环岛路、人民公园鹤鸣茶社等），方便 App 自动挂载地点卡片。`,
  ]
    .filter(Boolean)
    .join("\n");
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

    if (action === "chat") {
      const t0 = performance.now();
      const conversationId = String(body.conversation_id || "").trim();
      const userText = String(body.user_text || body.prompt || "").trim();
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
      const [meRes, prefRes, memRes, planRes, memoRes, histRes, postsRes] = await Promise.all([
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
          .select("id,place,city,title,tag,body,author_id")
          .eq("is_public", true)
          .limit(30),
      ]);

      const isTrial = conv.kind === "pet_trial";
      const allPublicPosts = postsRes.data ?? [];
      const userPlans = planRes.data ?? [];
      const activePlan =
        (activePlanId ? userPlans.find((p) => p.id === activePlanId) : null) ??
        userPlans.find((p) => p.status !== "已完成") ??
        userPlans[0] ??
        null;
      const otherPlans = userPlans.filter((p) => p.id !== activePlan?.id);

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
        systemPrompt = buildCompanionSystemPrompt({
          me: meRes.data,
          flags: (prefRes.data?.flags as Record<string, boolean>) ?? {},
          prefs: (prefRes.data?.prefs as Record<string, number>) ?? {},
          memories: (memRes.data ?? []).map((m) => String(m.content)),
          activePlan,
          otherPlans,
          memos: memoRes.data ?? [],
          knownPlaces: allPublicPosts.map((p) => String(p.place)),
        });
      }

      const historyMsgs: ChatMessage[] = (histRes.data ?? [])
        .reverse()
        .filter((m) => String(m.content || "").trim().length > 0)
        .map((m) => ({
          role: m.is_mine ? "user" : "assistant",
          content: String(m.content),
        }));
      if (historyMsgs.length === 0 || historyMsgs[historyMsgs.length - 1].content !== userText) {
        historyMsgs.push({ role: "user", content: userText });
      }

      const llmMessages: ChatMessage[] = [{ role: "system", content: systemPrompt }, ...historyMsgs];

      const detectPlaceRef = (reply: string): string | null => {
        const hit = allowedReplyPosts.find((p) => p.place && reply.includes(String(p.place)));
        return hit ? String(hit.id) : null;
      };

      const persistReply = async (replyText: string) => {
        const placeRef = detectPlaceRef(replyText);
        const msgId = `msg_ai_${Date.now()}_${Math.floor(Math.random() * 900 + 100)}`;
        const nowIso = new Date().toISOString();
        const row = {
          id: msgId,
          conversation_id: conversationId,
          sender_id: assistantSenderId,
          sender_name: assistantSenderName,
          is_mine: false,
          content: replyText,
          place_ref: placeRef,
          plan_ref: null,
          audio_url: "",
          created_at: nowIso,
        };
        await admin.from("chat_messages").insert(row);
        await admin
          .from("chat_conversations")
          .update({
            last_message_preview: replyText.slice(0, 60),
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
            temperature: 0.72,
            max_tokens: 700,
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
            let fullReply = "";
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
                      fullReply += delta;
                      controller.enqueue(
                        encoder.encode(`event: delta\ndata: ${JSON.stringify({ delta })}\n\n`),
                      );
                    }
                  } catch {
                    // ignore partial JSON
                  }
                }
              }
              const saved = fullReply.trim() ? await persistReply(fullReply.trim()) : null;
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

      const replyText = await callDeepSeekText(deepseekKey, llmMessages, {
        temperature: 0.72,
        maxTokens: 700,
      });
      const saved = await persistReply(replyText);
      return jsonResp({
        ok: true,
        model: DEEPSEEK_MODEL,
        elapsed_ms: Math.round(performance.now() - t0),
        reply: replyText,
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
      const intent = String(body.intent || "交换私藏去处").trim().slice(0, 240);
      const planId = String(body.plan_id || "").trim();
      const [users, prefs, plans, posts, cards, memories] = await Promise.all([
        admin.from("app_users").select("id,nickname,username,pet_name,avatar_url,home_city,travel_tags,risk_tags,bio").limit(500),
        admin.from("user_preferences").select("user_id,prefs,flags").limit(1000),
        admin.from("travel_plans").select("id,owner_user_id,city,dates,days,status,stops_detail").eq("status", "待出发").limit(1000),
        admin.from("explore_posts").select("id,author_id,place,city,title,tag,cover_key").eq("is_public", true).limit(1000),
        admin.from("visit_cards").select("target_user_id,status").eq("owner_user_id", userId),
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
      const ranked = users.data!.filter(u => u.id !== userId).flatMap(target => {
        const peerPref = prefMap.get(target.id);
        const peerPosts = publicPosts(target.id);
        const match = rankMatch(me, ownPref, myPlans, myPosts, target, peerPref,
          plans.data!.filter(p => p.owner_user_id === target.id), peerPosts, intent, bound, memories.data!.map(m => String(m.content)), taskCities);
        return match ? [{ target, peerPref, peerPosts, match }] : [];
      }).sort((a, b) => b.match.score - a.match.score || Number(pending.has(a.target.id)) - Number(pending.has(b.target.id)) || a.target.id.localeCompare(b.target.id));
      const selected = ranked.find(p => !pending.has(p.target.id));
      if (!selected) return ranked.length
        ? jsonResp({ ok: false, error: "匹配旅友已有待查看卡片，先看看之前的串门记录吧" }, 409)
        : jsonResp({ ok: false, error: "暂未找到符合任务、雷区与试聊权限的旅友" }, 404);
      const { target, peerPref, peerPosts, match } = selected;
      const featuredPost = match.taskPlaces[0] ?? peerPosts.find(p => bound && p.city === bound.city) ?? peerPosts[0];
      const facts = match.dimensions.map(d => d.detail).join("；");
      const visitorName = me.pet_name || "青团", targetName = target.pet_name || "小旅宠";
      const dialogue: { round: string; visitor: string; host: string }[] = [];
      const stages = [
        {
          title: "核对旅行节奏与任务",
          visitor: "根据任务和节奏数据，提出一个具体的作息、游玩节奏或同行方式问题，句末用问号。",
          host: "直接回答这个问题，给出已知偏好；若节奏资料不足，就请对方进一步核对。",
        },
        {
          title: "交流公开地点和兴趣",
          visitor: "从对方公开地点中选一个具体地点，询问适合做什么或怎样游览；没有地点时询问一个公开兴趣，句末用问号。",
          host: "回应这一地点或兴趣，只引用自己的公开分享，未知细节说不确定。不要再次总结上一轮的节奏。",
        },
        {
          title: "确认避坑边界与下一步",
          visitor: "提出尚未核对的具体底线或共识中的避坑要求，询问能否兼顾，并提出一个可选的下一步，句末用问号。",
          host: "给出接待判断，说明可以继续试聊还是建议谨慎，并说明尚待本人确认的一项安排。不要再次重复前两轮内容。",
        },
      ];
      // The host only receives a public, coarse description. Exact dates, routes, private notes and raw user intent are never passed to the host.
      const visitorFacts = { name: visitorName, style: petStyle(ownPref), city: me.home_city, tags: me.travel_tags, publicPlaces: myPosts.slice(0, 3).map(p => p.place) };
      const hostFacts = { name: targetName, style: petStyle(peerPref), city: target.home_city, tags: target.travel_tags, publicPlaces: peerPosts.slice(0, 3).map(p => p.place) };
      const taskActivities = ["拼车", "拼饭", "拍照", "摄影", "咖啡", "美食", "慢游", "骑行", "徒步", "博物馆", "周末", "避雨"]
        .filter(t => intent.includes(t));
      const taskHint = [bound ? "寻找同目的地旅行搭子" : "寻找旅行搭子",
        match.requestedCity, ...taskActivities, ...match.taskHits, ...match.taskPlaces.map(p => p.place)].filter(Boolean).join(" · ");
      const safeRules = "只用提供的公开事实和匹配结论，未知信息明确说需要本人确认。不得披露联系方式、住址、具体出行日期、私人记忆、私密地点，不可编造地点、真实约见承诺或契合度。每次只回答当前轮任务，不概括所有匹配结论，不照抄对方原话或上一轮表达。输出一句自然中文，最多50字。";
      for (const stage of stages) {
        const visitor = (await callDeepSeekText(deepseekKey, [
          { role: "system", content: `你是来访旅行宠物 ${visitorName}，风格：${visitorFacts.style}。当前仅负责：${stage.visitor}${safeRules}` },
          { role: "user", content: JSON.stringify({ round: stage.title, task: taskHint, facts, profile: visitorFacts, hostPublic: hostFacts, previous: dialogue }) },
        ], { temperature: .75, maxTokens: 100 })).trim().slice(0, 180);
        const host = (await callDeepSeekText(deepseekKey, [
          { role: "system", content: `你是接待旅行宠物 ${targetName}，风格：${hostFacts.style}。独立把关并守住隐私。当前仅负责：${stage.host}${safeRules}` },
          { role: "user", content: JSON.stringify({ round: stage.title, facts, profile: hostFacts, previous: dialogue, question: visitor }) },
        ], { temperature: .7, maxTokens: 100 })).trim().slice(0, 180);
        if (!visitor || !host) throw new Error("分身试探未完成，请重试");
        dialogue.push({ round: stage.title, visitor, host });
      }
      // Recheck consent after the LLM calls, before persisting any result.
      const [latest, latestOwn] = await Promise.all([
        admin.from("user_preferences").select("flags").eq("user_id", target.id).maybeSingle(),
        admin.from("user_preferences").select("flags").eq("user_id", userId).maybeSingle(),
      ]);
      if (latest.error || latestOwn.error || !allowsTrial(latest.data ?? undefined) ||
          (allowsPosts(peerPref) && !allowsPosts(latest.data ?? undefined)) ||
          (allowsPosts(ownPref) && !allowsPosts(latestOwn.data ?? undefined))) {
        return jsonResp({ ok: false, error: "对方已调整串门权限，请重新匹配" }, 403);
      }
      const sharedIds = [...new Set([...myPosts.slice(0, 3), ...peerPosts.slice(0, 3), ...(featuredPost ? [featuredPost] : [])].map(p => p.id))];
      if (sharedIds.length) {
        const shared = await admin.from("explore_posts").select("id").in("id", sharedIds).eq("is_public", true);
        if (shared.error || shared.data?.length !== sharedIds.length) {
          return jsonResp({ ok: false, error: "有公开笔记已调整可见范围，请重新匹配" }, 403);
        }
      }
      const recommendation = match.score >= 65 ? "推荐进一步试聊，具体同游安排请本人确认" : match.score >= 40 ? "可以先交流兴趣，仍需核对节奏与安排" : "暂未确认足够共识，建议谨慎认识";
      const avatarSlot = Array.from(String(target.id)).reduce((acc, ch) => (acc * 31 + ch.charCodeAt(0)) >>> 0, 0) % 4;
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
        match_badge: `契合度 ${match.score}%`,
        distance_label: match.sameCity ? "同城旅友" : "跨城旅友",
        tags: match.dimensions.filter(d => d.points > 0).map(d => d.detail),
        match_dimensions: match.dimensions,
        dialogue,
        recommendation,
        intent,
        bound_plan_id: bound?.id ?? null,
        pet_opening: dialogue[0].visitor,
        target_reply: dialogue[0].host,
        topic: String(featuredPost?.title || (bound ? "同目的地旅行搭子" : "旅行兴趣交流")).slice(0, 40),
        spot_place: String(featuredPost?.place || ""),
        spot_post_id: featuredPost?.id ?? null,
        spot_cover_key: featuredPost?.cover_key || "art_xian",
        status: "pending",
      };
      const { error } = await admin.from("visit_cards").insert(cardRow);
      if (error) throw new Error(error.message);
      return jsonResp({ ok: true, model: DEEPSEEK_MODEL, elapsed_ms: Math.round(performance.now() - t0), card: cardRow });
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
