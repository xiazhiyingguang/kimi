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

function buildCompanionSystemPrompt(ctx: {
  me: Record<string, unknown> | null;
  flags: Record<string, boolean>;
  prefs: Record<string, number>;
  memories: string[];
  plans: Array<Record<string, unknown>>;
  memos: Array<Record<string, unknown>>;
  knownPlaces: string[];
}): string {
  const nickname = String(ctx.me?.nickname || "小熊漫游家");
  const petName = String(ctx.me?.pet_name || "青团");
  const homeCity = String(ctx.me?.home_city || "西安");
  const activeFlags = Object.entries(ctx.flags)
    .filter(([, v]) => v)
    .map(([k]) => k);
  const planLines = ctx.plans.slice(0, 3).map((p) => {
    const stops = Array.isArray(p.stop_places) ? p.stop_places.join(" → ") : "";
    return `《${p.title}》（${p.dates}，${p.days}天，站点：${stops}）`;
  });
  const memoLines = ctx.memos.slice(0, 6).map((m) => `- [${m.time_label}] ${m.content}`);

  return [
    `你是「${nickname}」的专属 AI 旅行宠物分身「${petName}」，生活在 WanderPop（远迹旅行）App 中。`,
    `性格：温暖、机灵、像真正懂主人的出行搭子，回复简洁自然、有画面感，避免官僚套话和长篇大论（通常 70–180 字即可，涉及行程体检或攻略时可分点说清）。`,
    `主人资料：常驻 ${homeCity}；个性签名：${ctx.me?.bio || "爱慢慢走"}。`,
    `主人明确雷区/硬偏好：${activeFlags.length > 0 ? activeFlags.join("、") : "暂无特别雷区"}。`,
    `你记住的主人旅行记忆：${ctx.memories.length > 0 ? ctx.memories.join("；") : "喜欢小众慢游"}。`,
    planLines.length > 0 ? `主人当前行程计划：${planLines.join(" | ")}` : "主人暂无待出发行程。",
    memoLines.length > 0 ? `主人最近的私密碎碎念：\n${memoLines.join("\n")}` : "",
    `社区热门真实打卡点参考：${ctx.knownPlaces.slice(0, 14).join("、")}。`,
    `行为要求：`,
    `1. 如果主人说「查行程硬伤」或询问现有行程问题，请结合主人真实计划和雷区，指出具体时间窗/闭馆/亮灯/排队隐患并建议去行程页点「行程体检判官」或「行中突发调整」。`,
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
          .select("id,title,city,dates,days,stop_places")
          .eq("owner_user_id", userId)
          .order("created_at", { ascending: false })
          .limit(3),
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

      let systemPrompt: string;
      let assistantSenderId = `ai_${userId.slice(0, 8)}`;
      let assistantSenderName = String(meRes.data?.pet_name || "青团");

      if (isTrial) {
        const peerId = String(conv.peer_user_id || "");
        const peerRes = peerId
          ? await admin.from("app_users").select("*").eq("id", peerId).maybeSingle()
          : { data: null };
        const peerPosts = allPublicPosts.filter((p) => p.author_id === peerId);
        assistantSenderId = peerId || "ai_peer";
        assistantSenderName = String(conv.title || peerRes.data?.pet_name || "旅友宠物");
        systemPrompt = buildTrialSystemPrompt({
          me: meRes.data,
          peer: peerRes.data,
          conv,
          peerPosts,
        });
      } else {
        systemPrompt = buildCompanionSystemPrompt({
          me: meRes.data,
          flags: (prefRes.data?.flags as Record<string, boolean>) ?? {},
          prefs: (prefRes.data?.prefs as Record<string, number>) ?? {},
          memories: (memRes.data ?? []).map((m) => String(m.content)),
          plans: planRes.data ?? [],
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
        const hit = allPublicPosts.find((p) => p.place && reply.includes(String(p.place)));
        return hit ? String(hit.place) : null;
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
      const cityHint = String(body.city_hint || "").trim();
      if (!rawText) {
        return jsonResp({ ok: false, error: "请粘贴攻略文本或关键内容" }, 400);
      }

      const [kRes, pRes] = await Promise.all([
        admin.from("poi_knowledge").select("*").limit(100),
        admin.from("explore_posts").select("place,city,address,lat,lng,cover_key").eq("is_public", true).limit(60),
      ]);
      const knowledge = kRes.data ?? [];
      const posts = pRes.data ?? [];

      const sys = [
        "你是 WanderPop 的旅行攻略结构化解析与避坑分析专家。",
        "从用户粘贴的游记/攻略文本中，精准提取按天排列的具体地点/景点/餐厅/咖啡馆，保留文中提到的时间段（如 14:00、上午、晚上等）。",
        "严格输出 JSON 对象，不要输出任何 Markdown 围栏外文字：",
        `{
  "detected_city": "城市名（如 西安、成都、大理）",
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
          content: `${cityHint ? `参考城市：${cityHint}\n` : ""}攻略原文：\n${rawText.slice(0, 3500)}`,
        },
      ], { temperature: 0.25, maxTokens: 1200 });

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
        days_plan: hydratedDays,
        stops: flatStops,
      });
    }

    if (action === "visit_generate") {
      const t0 = performance.now();
      const intent = String(body.intent || "交换私藏去处").trim();

      const [meRes, prefRes, memRes, usersRes, existingCardsRes, postsRes] = await Promise.all([
        admin.from("app_users").select("*").eq("id", userId).maybeSingle(),
        admin.from("user_preferences").select("flags").eq("user_id", userId).maybeSingle(),
        admin.from("user_memories").select("content").eq("user_id", userId).limit(10),
        admin.from("app_users").select("*").neq("id", userId).limit(30),
        admin.from("visit_cards").select("id,target_user_id,status").eq("owner_user_id", userId),
        admin.from("explore_posts").select("id,author_id,place,city,title,tag,cover_key").eq("is_public", true).limit(40),
      ]);

      const me = meRes.data;
      const peers = usersRes.data ?? [];
      if (peers.length === 0) {
        return jsonResp({ ok: false, error: "暂无可串门的旅友" }, 404);
      }

      const pendingTargets = new Set(
        (existingCardsRes.data ?? []).filter((c) => c.status === "pending").map((c) => c.target_user_id),
      );
      const freshPeers = peers.filter((u) => !pendingTargets.has(u.id));
      const pool = freshPeers.length > 0 ? freshPeers : peers;
      const target = pool[Math.floor(Math.random() * pool.length)];

      const targetPosts = (postsRes.data ?? []).filter((p) => p.author_id === target.id);
      const featuredPost = targetPosts[0] ?? (postsRes.data ?? []).find((p) => p.city === target.home_city) ?? (postsRes.data ?? [])[0];
      const activeFlags = Object.entries((prefRes.data?.flags as Record<string, boolean>) ?? {})
        .filter(([, v]) => v)
        .map(([k]) => k);
      const myMemories = (memRes.data ?? []).map((m) => String(m.content));

      const sys = [
        "你是 WanderPop 的 AI 宠物社交串门导演，负责为两只性格迥异又同频的旅行宠物编写一段真实自然的破冰对话卡片。",
        "严格返回 JSON：",
        `{
  "match_score": 92,
  "tags": ["3个简短契合标签，每条6字以内"],
  "pet_opening": "我方宠物主动打招呼的一句话（20-40字，自然带入本次串门意图和主人偏好）",
  "target_reply": "对方宠物回应的一句话（25-50字，结合对方主人的城市与私藏去处）",
  "topic": "共同话题标题（8-14字）",
  "distance_label": "同城约 2.1 km 或 同频跨城旅友"
}`,
      ].join("\n");

      const userPrompt = [
        `本次串门意图：${intent}`,
        `我方主人：${me?.nickname || "小熊漫游家"}（常驻 ${me?.home_city || "西安"}，宠物名「${me?.pet_name || "青团"}」，记忆：${myMemories.join("；") || "爱逛小众咖啡馆"}，雷区：${activeFlags.join("、") || "无"}）`,
        `对方主人：${target.nickname}（常驻 ${target.home_city || "西安"}，宠物名「${target.pet_name || "毛球"}」，简介：${target.bio || "慢旅行爱好者"}）`,
        featuredPost
          ? `对方分享过的真实去处：${featuredPost.city} · ${featuredPost.place}（《${featuredPost.title}》，标签：${featuredPost.tag}）`
          : "",
      ].join("\n");

      const gen = await callDeepSeekJson<{
        match_score?: number;
        tags?: string[];
        pet_opening?: string;
        target_reply?: string;
        topic?: string;
        distance_label?: string;
      }>(deepseekKey, [
        { role: "system", content: sys },
        { role: "user", content: userPrompt },
      ], { temperature: 0.85, maxTokens: 450 });

      const score = Math.max(78, Math.min(99, Math.round(Number(gen.match_score ?? 91))));
      const slot = Math.abs(
        String(target.id)
          .split("")
          .reduce((a, ch) => a + ch.charCodeAt(0), 0),
      ) % 4;
      const cardRow = {
        id: `vc_ai_${Date.now()}_${Math.floor(Math.random() * 900 + 100)}`,
        owner_user_id: userId,
        target_user_id: target.id,
        target_nickname: target.nickname || target.username,
        target_pet_name: target.pet_name || "小旅宠",
        avatar_slot: slot,
        match_score: score,
        match_badge: `契合度 ${score}%`,
        distance_label: String(
          gen.distance_label || (target.home_city === me?.home_city ? "同城约 2.4 km" : `${target.home_city}同频旅友`),
        ),
        tags: Array.isArray(gen.tags) && gen.tags.length > 0 ? gen.tags.slice(0, 3).map(String) : [intent, target.home_city || "同频"],
        pet_opening: String(gen.pet_opening || `嗨！我家主人今天想「${intent}」，听说你也很会找小众好地方～`),
        target_reply: String(gen.target_reply || `太巧啦！我家主人最近超爱去${featuredPost?.place || "街角小店"}，要不要一起聊聊？`),
        topic: String(gen.topic || featuredPost?.title || intent).slice(0, 20),
        spot_place: String(featuredPost?.place || ""),
        spot_cover_key: String(featuredPost?.cover_key || "art_xian"),
        status: "pending",
      };

      const { error: insErr } = await admin.from("visit_cards").insert(cardRow);
      if (insErr) {
        return jsonResp({ ok: false, error: `串门卡片入库失败: ${insErr.message}` }, 500);
      }

      return jsonResp({
        ok: true,
        model: DEEPSEEK_MODEL,
        elapsed_ms: Math.round(performance.now() - t0),
        card: cardRow,
      });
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
