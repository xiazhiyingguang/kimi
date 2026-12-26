import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "npm:@supabase/supabase-js@2.49.1";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Content-Type": "application/json; charset=utf-8",
};

function jsonResp(body: Record<string, unknown>, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: corsHeaders });
}

function normalizeEmail(account: string): { email: string; username: string } {
  const cleaned = account.trim().toLowerCase();
  if (cleaned.includes("@")) {
    return { email: cleaned, username: cleaned.split("@")[0].replace(/[^a-z0-9_]/g, "").slice(0, 24) || "traveler" };
  }
  const uname = cleaned.replace(/[^a-z0-9_]/g, "");
  return { email: `${uname}@wanderpop.app`, username: uname };
}

async function seedStarterForNewUser(
  admin: ReturnType<typeof createClient>,
  userId: string,
  username: string,
  nickname: string,
  petName: string,
) {
  await admin.from("app_users").upsert({
    id: userId,
    username,
    nickname,
    pet_name: petName,
    avatar_key: "art_me",
    avatar_url: "",
    bio: "爱慢慢走，也爱收集小城的黄昏。",
    home_city: "西安",
    travel_tags: ["慢逛", "咖啡馆", "蓝调时刻"],
    risk_tags: ["绝不早起", "人挤人"],
    is_bot: false,
  }, { onConflict: "id" });

  await admin.from("user_preferences").upsert({
    user_id: userId,
    prefs: {
      "慢逛                         打卡": 0.35,
      "热闹                         清静": 0.4,
      "低预算                     高预算": 0.45,
      "同城范围": 0.3,
      "交通": 0,
    },
    flags: {
      "绝不早起": true,
      "人挤人": true,
      "防套话隐私保护": true,
      "允许他人试聊我的宠物": true,
      "携带公开笔记串门": true,
      "实时天气预警": true,
      "闭店提醒": true,
    },
  }, { onConflict: "user_id" });

  const suffix = userId.slice(0, 8);
  await admin.from("user_memories").upsert([
    { id: `mem_${suffix}_1`, user_id: userId, content: "喜欢街角的小咖啡馆", source: "onboarding" },
    { id: `mem_${suffix}_2`, user_id: userId, content: "周末更爱慢慢逛", source: "onboarding" },
  ], { onConflict: "id" });

  const convPetId = `conv_pet_${suffix}`;
  const convGrpId = `conv_grp_xian_${suffix}`;
  const convDmId = `conv_dm_ali_${suffix}`;

  await admin.from("chat_conversations").upsert([
    {
      id: convPetId,
      kind: "companion",
      owner_user_id: userId,
      peer_user_id: userId,
      title: petName,
      subtitle: "专属分身",
      avatar_key: "buddy",
      avatar_slot: -1,
      topic: "随时帮你排行程、查硬伤、整理碎碎念",
      unread_count: 0,
      last_message_preview: `嗨 ${nickname}！我是${petName}，以后每次出行都由我陪你一起规划～`,
    },
    {
      id: convDmId,
      kind: "direct",
      owner_user_id: userId,
      peer_user_id: "usr_ali",
      title: "长安阿梨",
      subtitle: "真人好友 · 西安",
      avatar_key: "cover_altay",
      avatar_slot: 4,
      topic: "天台拍照的最佳时刻",
      unread_count: 1,
      last_message_preview: "欢迎来到 WanderPop！周末来西安逛曲江可以找我拿小众蓝调机位～",
    },
    {
      id: convGrpId,
      kind: "group",
      owner_user_id: userId,
      peer_user_id: "usr_ali",
      title: "大唐不夜城周末夜逛小分队",
      subtitle: "4人旅友群 · 西安",
      avatar_key: "art_xian",
      avatar_slot: 4,
      topic: "周六晚霞+蓝调+夜游路线共创",
      unread_count: 1,
      last_message_preview: "长安阿梨：欢迎新朋友进群！这周六咱们不早起，傍晚一起逛曲江～",
    },
  ], { onConflict: "id" });

  // Seed starter group members so GroupManageMenu & bot replies work for brand-new accounts
  await admin.from("chat_room_members").upsert([
    { conversation_id: convGrpId, user_id: userId, role: "owner" },
    { conversation_id: convGrpId, user_id: "usr_ali", role: "member" },
    { conversation_id: convGrpId, user_id: "usr_songguo", role: "member" },
    { conversation_id: convGrpId, user_id: "usr_nuomi", role: "member" },
  ], { onConflict: "conversation_id,user_id" });

  await admin.from("chat_messages").upsert([
    {
      id: `msg_${suffix}_pet_1`,
      conversation_id: convPetId,
      sender_id: userId,
      sender_name: petName,
      is_mine: false,
      content: `嗨 ${nickname}！我是${petName}，你的专属旅行分身。我已经记住你的云端账号啦，随时告诉我你想去哪儿！`,
    },
    {
      id: `msg_${suffix}_dm_1`,
      conversation_id: convDmId,
      sender_id: "usr_ali",
      sender_name: "长安阿梨",
      is_mine: false,
      content: "欢迎来到 WanderPop！周末来西安逛曲江可以找我拿小众蓝调机位～",
      place_ref: "大悦城天台",
    },
    {
      id: `msg_${suffix}_grp_1`,
      conversation_id: convGrpId,
      sender_id: "usr_ali",
      sender_name: "长安阿梨",
      is_mine: false,
      content: "欢迎新朋友进群！这周六咱们主打「不早起 + 避开人潮」，16:30 先在曲江隐世咖啡集合～",
      place_ref: "曲江隐世咖啡",
    },
  ], { onConflict: "id" });

  await admin.from("visit_cards").upsert([
    {
      id: `vc_${suffix}_aju`,
      owner_user_id: userId,
      target_user_id: "usr_aju",
      target_nickname: "阿橘",
      target_pet_name: "橘宝",
      avatar_slot: 0,
      match_score: 94,
      match_badge: "零冲突 · 契合度 94%",
      distance_label: "同城约 1.8 km",
      tags: ["都不早起", "爱逛旧书店", "讨厌排队"],
      pet_opening: "周末想睡个懒觉，再去淘旧书。",
      target_reply: "那就午后见，曲江书城旁边有家咖啡馆不排队。",
      topic: "旧书店里藏着一家咖啡馆",
      spot_place: "曲江隐世咖啡",
      spot_cover_key: "art_cafe",
      status: "pending",
    },
    {
      id: `vc_${suffix}_yuyuan`,
      owner_user_id: userId,
      target_user_id: "usr_yuyuan",
      target_nickname: "芋圆",
      target_pet_name: "小芋",
      avatar_slot: 2,
      match_score: 91,
      match_badge: "零冲突 · 契合度 91%",
      distance_label: "同城约 2.4 km",
      tags: ["看展", "手账", "室内避雨"],
      pet_opening: "下雨天适合去哪儿看展发呆？",
      target_reply: "去碑林或者长安十二时辰吧，带上手账本。",
      topic: "博物馆的雨天路线",
      spot_place: "长安十二时辰",
      spot_cover_key: "spot_changan12",
      status: "pending",
    },
  ], { onConflict: "id" });

  await admin.from("travel_plans").upsert({
    id: `plan_${suffix}_xian`,
    owner_user_id: userId,
    title: "西安 · 追着晚霞逛长安",
    city: "西安",
    dates: "12.28 — 12.29",
    status: "待出发",
    days: 2,
    stop_places: ["大悦城天台", "大雁塔北广场", "大唐不夜城", "曲江隐世咖啡"],
    cover_key: "xian_sunset",
  }, { onConflict: "id" });
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") {
    return new Response("ok", { headers: corsHeaders });
  }
  if (req.method !== "POST") {
    return jsonResp({ error: "Method not allowed" }, 405);
  }

  const supabaseUrl = Deno.env.get("SUPABASE_URL") ?? "";
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY") ?? "";
  if (!supabaseUrl || !serviceKey) {
    return jsonResp({ error: "Server auth configuration missing" }, 500);
  }

  const admin = createClient(supabaseUrl, serviceKey, {
    auth: { autoRefreshToken: false, persistSession: false },
  });
  const authClient = createClient(supabaseUrl, anonKey || serviceKey, {
    auth: { autoRefreshToken: false, persistSession: false },
  });

  let body: Record<string, unknown>;
  try {
    body = await req.json();
  } catch {
    return jsonResp({ error: "请求体不是合法 JSON" }, 400);
  }

  const action = String(body.action ?? "").trim();

  if (action === "refresh") {
    const refreshToken = String(body.refresh_token ?? "").trim();
    if (!refreshToken) return jsonResp({ error: "缺少 refresh_token" }, 400);
    const { data, error } = await authClient.auth.refreshSession({ refresh_token: refreshToken });
    if (error || !data.session) {
      return jsonResp({ error: error?.message ?? "刷新令牌失败" }, 401);
    }
    return jsonResp({
      access_token: data.session.access_token,
      refresh_token: data.session.refresh_token,
      expires_in: data.session.expires_in,
      user_id: data.session.user.id,
      email: data.session.user.email ?? "",
    });
  }

  if (action === "register") {
    const rawAccount = String(body.username ?? body.account ?? "").trim();
    const password = String(body.password ?? "");
    const nickname = String(body.nickname ?? "").trim() || rawAccount.split("@")[0] || "旅行家";
    const petName = String(body.pet_name ?? "").trim() || "青团";

    if (rawAccount.length < 2) {
      return jsonResp({ error: "用户名至少需要 2 个字符" }, 400);
    }
    if (password.length < 6) {
      return jsonResp({ error: "密码至少需要 6 位" }, 400);
    }

    const { email, username } = normalizeEmail(rawAccount);
    if (username.length < 2) {
      return jsonResp({ error: "用户名请使用字母、数字或下划线" }, 400);
    }

    const { data: created, error: createErr } = await admin.auth.admin.createUser({
      email,
      password,
      email_confirm: true,
      user_metadata: { username, nickname, pet_name: petName },
    });
    if (createErr || !created.user) {
      const msg = createErr?.message?.includes("already") ? "该账号已注册，请直接登录" : (createErr?.message ?? "注册失败");
      return jsonResp({ error: msg }, 400);
    }

    await seedStarterForNewUser(admin, created.user.id, username, nickname, petName);

    const { data: signInData, error: signInErr } = await authClient.auth.signInWithPassword({ email, password });
    if (signInErr || !signInData.session) {
      return jsonResp({ error: signInErr?.message ?? "注册成功但自动登录失败" }, 500);
    }

    return jsonResp({
      access_token: signInData.session.access_token,
      refresh_token: signInData.session.refresh_token,
      expires_in: signInData.session.expires_in,
      user_id: signInData.session.user.id,
      email,
      username,
      nickname,
      pet_name: petName,
    });
  }

  if (action === "login") {
    const rawAccount = String(body.account ?? body.username ?? "").trim();
    const password = String(body.password ?? "");
    if (!rawAccount || !password) {
      return jsonResp({ error: "请输入账号和密码" }, 400);
    }
    const { email, username } = normalizeEmail(rawAccount);

    const { data: signInData, error: signInErr } = await authClient.auth.signInWithPassword({ email, password });
    if (signInErr || !signInData.session) {
      return jsonResp({ error: "账号或密码错误" }, 401);
    }

    const uid = signInData.session.user.id;
    const { data: profile } = await admin.from("app_users").select("username,nickname,pet_name").eq("id", uid).maybeSingle();
    if (!profile) {
      await seedStarterForNewUser(admin, uid, username, username, "青团");
    }

    return jsonResp({
      access_token: signInData.session.access_token,
      refresh_token: signInData.session.refresh_token,
      expires_in: signInData.session.expires_in,
      user_id: uid,
      email,
      username: profile?.username ?? username,
      nickname: profile?.nickname ?? username,
      pet_name: profile?.pet_name ?? "青团",
    });
  }

  return jsonResp({ error: "未知 action，仅支持 register / login / refresh" }, 400);
});
