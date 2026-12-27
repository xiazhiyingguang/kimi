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

function uidShort(id: string): string {
  return id.replace(/[^a-zA-Z0-9]/g, "").slice(0, 8);
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return jsonResp({ error: "Method not allowed" }, 405);

  const supabaseUrl = Deno.env.get("SUPABASE_URL") ?? "";
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
  const authHeader = req.headers.get("Authorization") ?? "";
  const token = authHeader.replace(/^Bearer\s+/i, "").trim();
  if (!token) return jsonResp({ error: "Missing Bearer token" }, 401);

  const admin = createClient(supabaseUrl, serviceKey, {
    auth: { autoRefreshToken: false, persistSession: false },
  });

  const { data: userData, error: userErr } = await admin.auth.getUser(token);
  if (userErr || !userData.user) {
    return jsonResp({ error: "Invalid or expired token" }, 401);
  }
  const callerId = userData.user.id;

  let body: Record<string, unknown>;
  try {
    body = await req.json();
  } catch {
    return jsonResp({ error: "Invalid JSON body" }, 400);
  }

  const action = String(body.action ?? "").trim();

  const { data: callerProfile } = await admin
    .from("app_users")
    .select("id,username,nickname,pet_name,avatar_key,avatar_url,home_city")
    .eq("id", callerId)
    .maybeSingle();

  const callerName = callerProfile?.nickname || "旅友";

  if (action === "incoming_visits") {
    const { data, error } = await admin.from("visit_cards").select("*")
      .eq("target_user_id", callerId).order("created_at", { ascending: false }).limit(100);
    if (error) return jsonResp({ error: error.message }, 500);
    return jsonResp({ ok: true, cards: (data ?? []).filter(c => c.visitor_pet_name && Array.isArray(c.dialogue) && c.dialogue.length)
      .map(({ intent, bound_plan_id, ...card }) => card) });
  }

  if (action === "start_trial") {
    const id = String(body.card_id ?? "");
    const { data: card, error: cardErr } = await admin.from("visit_cards").select("*")
      .eq("id", id).eq("owner_user_id", callerId).maybeSingle();
    if (cardErr || !card) return jsonResp({ error: "串门卡片不存在" }, 404);
    const { data: pref, error: prefErr } = await admin.from("user_preferences").select("flags")
      .eq("user_id", card.target_user_id).maybeSingle();
    if (prefErr || pref?.flags?.["允许他人试聊我的宠物"] !== true) return jsonResp({ error: "对方当前未开放宠物试聊" }, 403);
    if (pref.flags["携带公开笔记串门"] !== true && card.spot_place) return jsonResp({ error: "对方已调整笔记分享权限，请重新串门" }, 403);
    if (card.spot_post_id) {
      const post = await admin.from("explore_posts").select("id").eq("id", card.spot_post_id)
        .eq("author_id", card.target_user_id).eq("is_public", true).maybeSingle();
      if (post.error || !post.data) return jsonResp({ error: "推荐笔记已调整可见范围，请重新串门" }, 403);
    }
    const { data: existing, error: existingErr } = await admin.from("chat_conversations").select("*")
      .eq("owner_user_id", callerId).eq("kind", "pet_trial").eq("peer_user_id", card.target_user_id)
      .limit(1).maybeSingle();
    if (existingErr) return jsonResp({ error: existingErr.message }, 500);
    let conversation = existing;
    if (!conversation) {
      const conv = {
        id: `conv_trial_${callerId}_${card.target_user_id}`,
        kind: "pet_trial", owner_user_id: callerId, peer_user_id: card.target_user_id,
        title: card.target_pet_name, subtitle: `AI 试聊 · ${card.target_nickname}的宠物`,
        avatar_key: `visitor_${card.avatar_slot}`, avatar_slot: card.avatar_slot, topic: card.topic,
        unread_count: 0, last_message_preview: card.target_reply,
      };
      const { data, error } = await admin.from("chat_conversations").upsert(conv, { onConflict: "id", ignoreDuplicates: true }).select("*").maybeSingle();
      if (error) return jsonResp({ error: error.message }, 500);
      conversation = data ?? (await admin.from("chat_conversations").select("*").eq("id", conv.id).single()).data;
    }
    if (!conversation) return jsonResp({ error: "试聊会话创建失败" }, 500);
    const { error: seedErr } = await admin.from("chat_messages").upsert({
      id: `msg_trial_${id}`, conversation_id: conversation.id,
      sender_id: card.target_user_id, sender_name: card.target_pet_name, is_mine: false,
      content: `我是${card.target_pet_name}，刚才串门聊到：${card.target_reply}`,
      place_ref: card.spot_post_id || card.spot_place || null,
    }, { onConflict: "id", ignoreDuplicates: true });
    if (seedErr) return jsonResp({ error: seedErr.message }, 500);
    const { error: statusErr } = await admin.from("visit_cards").update({ status: "tried" }).eq("id", id).eq("owner_user_id", callerId);
    if (statusErr) return jsonResp({ error: statusErr.message }, 500);
    return jsonResp({ ok: true, conversation });
  }

  if (action === "unlock_trial") {
    const trialId = String(body.conversation_id ?? "");
    const { data: trial, error: trialErr } = await admin.from("chat_conversations").select("*")
      .eq("id", trialId).eq("owner_user_id", callerId).eq("kind", "pet_trial").maybeSingle();
    if (trialErr || !trial?.peer_user_id) return jsonResp({ error: "试聊会话不存在" }, 404);
    const peerId = trial.peer_user_id;
    const [peerRes, prefs, visitRes, historyRes, postsRes] = await Promise.all([
      admin.from("app_users").select("id,nickname,pet_name,home_city,avatar_key,is_bot").eq("id", peerId).maybeSingle(),
      admin.from("user_preferences").select("flags").eq("user_id", peerId).maybeSingle(),
      admin.from("visit_cards").select("*").eq("owner_user_id", callerId).eq("target_user_id", peerId)
        .eq("status", "tried").order("created_at", { ascending: false }).limit(1).maybeSingle(),
      admin.from("chat_messages").select("content,is_mine,place_ref").eq("conversation_id", trialId)
        .order("created_at", { ascending: false }).limit(30),
      admin.from("explore_posts").select("id,place,city,tag").eq("author_id", peerId).eq("is_public", true),
    ]);
    for (const result of [peerRes, prefs, visitRes, historyRes, postsRes]) {
      if (result.error) return jsonResp({ error: result.error.message }, 500);
    }
    const peer = peerRes.data;
    if (!peer || prefs.data?.flags?.["允许他人试聊我的宠物"] !== true) return jsonResp({ error: "对方当前未开放宠物试聊" }, 403);
    const card = visitRes.data;
    const history = historyRes.data ?? [];
    const posts = prefs.data.flags["携带公开笔记串门"] === true ? postsRes.data ?? [] : [];
    const mine = history.filter(m => m.is_mine);
    const replies = history.filter(m => !m.is_mine);
    // Only extract shared public topics; never copy the private trial transcript into another person's room.
    const discussed = posts.filter(p => replies.some(m => m.place_ref === p.id || m.place_ref === p.place || m.content.includes(p.place)));
    const mutual = discussed.filter(p => mine.some(m => m.content.includes(p.place)));
    const common: string[] = [];
    if (Array.isArray(card?.match_dimensions)) {
      for (const d of card.match_dimensions) {
        const verified = d.points > 0 && (
          ["目的地", "出行日期", "雷区"].includes(d.label) ||
          (d.label === "旅行节奏" && d.detail === "旅行节奏相近") ||
          (d.label === "旅行兴趣" && String(d.detail).startsWith("共同兴趣："))
        );
        if (verified) common.push(String(d.detail));
      }
    }
    for (const post of mutual) common.unshift(`双方聊到 ${post.place}`);
    const chosen = mutual[0] ?? discussed[0] ?? posts.find(p => p.id === card?.spot_post_id);
    const topic = chosen?.place || "旅行兴趣和路线";
    let icebreaker = {
      common_points: [...new Set(common)].slice(0, 3),
      suggested_place: chosen?.place || "",
      place_ref: chosen?.id ?? null,
      openers: [
        `嗨，我们的宠物聊到了${topic}，你有什么推荐吗？`,
        "你旅行时喜欢慢慢逛还是多打卡？我们可以互相参考路线。",
        chosen ? `有机会的话，想和你交流一下去${topic}的路线，有哪些需要提前准备的？` : "最近有没有特别想去的地方？有机会一起交流行程吧。",
      ],
    };
    // Use each existing room when present, preserving all human messages and the first shared brief.
    const ensureRoom = async (owner: string, other: string, profile: any) => {
      const existing = await admin.from("chat_conversations").select("*").eq("owner_user_id", owner)
        .eq("kind", "direct").eq("peer_user_id", other).limit(1).maybeSingle();
      if (existing.error) throw new Error(existing.error.message);
      if (existing.data) {
        if (existing.data.icebreaker) return existing.data;
        const result = await admin.from("chat_conversations").update({ icebreaker }).eq("id", existing.data.id)
          .is("icebreaker", null).select("*").maybeSingle();
        if (result.error) throw new Error(result.error.message);
        return result.data ?? (await admin.from("chat_conversations").select("*").eq("id", existing.data.id).single()).data;
      }
      const conv = {
        id: `conv_dm_${uidShort(owner)}_${uidShort(other)}`, kind: "direct",
        owner_user_id: owner, peer_user_id: other, title: profile?.nickname || "旅友",
        subtitle: `真人好友 · ${profile?.home_city || "漫游中"}`, avatar_key: profile?.avatar_key || "art_me",
        avatar_slot: 4, topic: trial.topic || "旅行交流", unread_count: owner === callerId ? 0 : 1,
        last_message_preview: "双宠破冰简报已送达", icebreaker,
      };
      const result = await admin.from("chat_conversations").upsert(conv, { onConflict: "id", ignoreDuplicates: true }).select("*").maybeSingle();
      if (result.error) throw new Error(result.error.message);
      return result.data ?? (await admin.from("chat_conversations").select("*").eq("id", conv.id).single()).data;
    };
    try {
      const conversation = await ensureRoom(callerId, peerId, peer);
      if (!conversation) throw new Error("真人会话创建失败");
      if (conversation.icebreaker) icebreaker = conversation.icebreaker;
      if (!peer.is_bot && !(await ensureRoom(peerId, callerId, callerProfile))) throw new Error("对方破冰会话创建失败");
      return jsonResp({ ok: true, conversation });
    } catch (err) {
      return jsonResp({ error: err instanceof Error ? err.message : String(err) }, 500);
    }
  }

  if (action === "start_direct") {
    const peerId = String(body.peer_user_id ?? "").trim();
    if (!peerId || peerId === callerId) {
      return jsonResp({ error: "无效的好友 ID" }, 400);
    }
    const { data: existing } = await admin
      .from("chat_conversations")
      .select("*")
      .eq("owner_user_id", callerId)
      .eq("kind", "direct")
      .eq("peer_user_id", peerId)
      .maybeSingle();

    if (existing) return jsonResp({ ok: true, conversation: existing });

    const { data: peer } = await admin
      .from("app_users")
      .select("id,nickname,home_city,avatar_key,travel_tags")
      .eq("id", peerId)
      .maybeSingle();
    if (!peer) return jsonResp({ error: "目标用户不存在" }, 404);

    const convId = `conv_dm_${uidShort(callerId)}_${uidShort(peerId)}`;
    const topic = Array.isArray(peer.travel_tags) && peer.travel_tags.length > 0
      ? peer.travel_tags.slice(0, 2).join(" · ")
      : "旅行灵感交流";
    const conv = {
      id: convId,
      kind: "direct",
      owner_user_id: callerId,
      peer_user_id: peerId,
      title: peer.nickname,
      subtitle: `真人好友 · ${peer.home_city || "漫游中"}`,
      avatar_key: peer.avatar_key || "art_xian",
      avatar_slot: 4,
      topic,
      unread_count: 0,
      last_message_preview: "已建立好友会话，打个招呼吧～",
    };
    const { data: inserted, error } = await admin
      .from("chat_conversations")
      .upsert(conv, { onConflict: "id" })
      .select("*")
      .single();
    if (error) return jsonResp({ error: error.message }, 500);
    return jsonResp({ ok: true, conversation: inserted });
  }

  if (action === "create_group") {
    const name = String(body.name ?? "").trim();
    const rawMembers = Array.isArray(body.member_user_ids) ? body.member_user_ids.map(String) : [];
    const topic = String(body.topic ?? "").trim() || "多人行程共创与避坑交流";
    if (name.length < 2) return jsonResp({ error: "群名至少 2 个字" }, 400);

    const uniqueMembers = Array.from(new Set([callerId, ...rawMembers.filter((x) => x.trim().length > 0)]));
    if (uniqueMembers.length < 2) return jsonResp({ error: "请至少选择 1 位旅友一起建群" }, 400);

    const convId = `conv_grp_${uidShort(callerId)}_${Date.now().toString(36)}`;
    const conv = {
      id: convId,
      kind: "group",
      owner_user_id: callerId,
      peer_user_id: uniqueMembers.find((id) => id !== callerId) ?? null,
      title: name,
      subtitle: `${uniqueMembers.length}人旅友群`,
      avatar_key: "art_xian",
      avatar_slot: 4,
      topic,
      unread_count: 0,
      last_message_preview: `${callerName} 创建了群聊「${name}」`,
    };
    const { data: insertedConv, error: convErr } = await admin
      .from("chat_conversations")
      .insert(conv)
      .select("*")
      .single();
    if (convErr) return jsonResp({ error: convErr.message }, 500);

    const memberRows = uniqueMembers.map((uid) => ({
      conversation_id: convId,
      user_id: uid,
      role: uid === callerId ? "owner" : "member",
    }));
    await admin.from("chat_room_members").upsert(memberRows, { onConflict: "conversation_id,user_id" });

    const { data: memberUsers } = await admin
      .from("app_users")
      .select("id,nickname")
      .in("id", uniqueMembers);
    const invitedNames = (memberUsers ?? [])
      .filter((u) => u.id !== callerId)
      .map((u) => u.nickname)
      .slice(0, 5)
      .join("、");

    await admin.from("chat_messages").insert({
      id: `msg_sys_${Date.now()}`,
      conversation_id: convId,
      sender_id: callerId,
      sender_name: callerName,
      is_mine: true,
      content: `欢迎 ${invitedNames || "大家"} 加入「${name}」！我们可以在这里一起定路线、分享小众机位～`,
    });

    return jsonResp({ ok: true, conversation: insertedConv, member_count: uniqueMembers.length });
  }

  if (action === "add_group_members") {
    const convId = String(body.conversation_id ?? "").trim();
    const rawMembers = Array.isArray(body.member_user_ids) ? body.member_user_ids.map(String) : [];
    if (!convId || rawMembers.length === 0) return jsonResp({ error: "参数不完整" }, 400);

    const { data: conv } = await admin
      .from("chat_conversations")
      .select("*")
      .eq("id", convId)
      .eq("owner_user_id", callerId)
      .maybeSingle();
    if (!conv) return jsonResp({ error: "群聊不存在或无权管理" }, 403);

    const rows = rawMembers.map((uid) => ({ conversation_id: convId, user_id: uid, role: "member" }));
    await admin.from("chat_room_members").upsert(rows, { onConflict: "conversation_id,user_id" });

    const { count } = await admin
      .from("chat_room_members")
      .select("*", { count: "exact", head: true })
      .eq("conversation_id", convId);

    await admin
      .from("chat_conversations")
      .update({ subtitle: `${count ?? rows.length}人旅友群` })
      .eq("id", convId);

    const { data: addedUsers } = await admin.from("app_users").select("nickname").in("id", rawMembers);
    const namesText = (addedUsers ?? []).map((u) => u.nickname).join("、");
    if (namesText) {
      await admin.from("chat_messages").insert({
        id: `msg_add_${Date.now()}`,
        conversation_id: convId,
        sender_id: callerId,
        sender_name: callerName,
        is_mine: true,
        content: `已邀请 ${namesText} 加入群聊！`,
      });
    }
    return jsonResp({ ok: true, member_count: count ?? rows.length });
  }

  if (action === "rename_group") {
    const convId = String(body.conversation_id ?? "").trim();
    const name = String(body.name ?? "").trim();
    if (!convId || name.length < 2) return jsonResp({ error: "群名至少 2 个字" }, 400);
    const { error } = await admin
      .from("chat_conversations")
      .update({ title: name })
      .eq("id", convId)
      .eq("owner_user_id", callerId);
    if (error) return jsonResp({ error: error.message }, 500);
    return jsonResp({ ok: true, title: name });
  }

  if (action === "send_message") {
    const convId = String(body.conversation_id ?? "").trim();
    const content = String(body.content ?? "").trim();
    const placeRef = body.place_ref ? String(body.place_ref) : null;
    const planRef = body.plan_ref ? String(body.plan_ref) : null;
    const audioUrl = String(body.audio_url ?? "");
    const msgId = String(body.id ?? `msg_${Date.now()}_${Math.floor(Math.random() * 900 + 100)}`);
    if (!convId || !content) return jsonResp({ error: "消息内容不能为空" }, 400);

    const { data: conv } = await admin
      .from("chat_conversations")
      .select("*")
      .eq("id", convId)
      .eq("owner_user_id", callerId)
      .maybeSingle();
    if (!conv) return jsonResp({ error: "会话不存在或无权发送" }, 403);

    if (conv.kind === "pet_trial") {
      const { data: pref, error } = await admin.from("user_preferences").select("flags").eq("user_id", conv.peer_user_id).maybeSingle();
      if (error || pref?.flags?.["允许他人试聊我的宠物"] !== true) return jsonResp({ error: "对方当前未开放宠物试聊" }, 403);
    }

    const nowIso = new Date().toISOString();
    const { data: savedMsg, error: insErr } = await admin
      .from("chat_messages")
      .insert({
        id: msgId,
        conversation_id: convId,
        sender_id: callerId,
        sender_name: callerName,
        is_mine: true,
        content,
        place_ref: placeRef,
        plan_ref: planRef,
        audio_url: audioUrl,
        created_at: nowIso,
      })
      .select("*")
      .single();
    if (insErr) return jsonResp({ error: insErr.message }, 500);

    await admin
      .from("chat_conversations")
      .update({ last_message_preview: content.slice(0, 120), last_message_at: nowIso })
      .eq("id", convId);

    // Real cross-user delivery for human-to-human DMs (non-bot accounts!)
    let mirrored = false;
    if (conv.kind === "direct" && conv.peer_user_id && conv.peer_user_id !== callerId) {
      const { data: peer } = await admin
        .from("app_users")
        .select("id,nickname,is_bot,home_city")
        .eq("id", conv.peer_user_id)
        .maybeSingle();

      if (peer && !peer.is_bot) {
        const peerConvId = `conv_dm_${uidShort(peer.id)}_${uidShort(callerId)}`;
        const { data: peerConv } = await admin
          .from("chat_conversations")
          .select("id,unread_count")
          .eq("owner_user_id", peer.id)
          .eq("kind", "direct")
          .eq("peer_user_id", callerId)
          .maybeSingle();

        const targetPeerConvId = peerConv?.id ?? peerConvId;
        if (!peerConv) {
          await admin.from("chat_conversations").upsert({
            id: targetPeerConvId,
            kind: "direct",
            owner_user_id: peer.id,
            peer_user_id: callerId,
            title: callerName,
            subtitle: `真人好友 · ${callerProfile?.home_city || "漫游中"}`,
            avatar_key: callerProfile?.avatar_key || "art_me",
            avatar_slot: 4,
            topic: conv.topic || "旅行交流",
            unread_count: 1,
            last_message_preview: content.slice(0, 120),
            last_message_at: nowIso,
          }, { onConflict: "id" });
        } else {
          await admin
            .from("chat_conversations")
            .update({
              unread_count: (peerConv.unread_count ?? 0) + 1,
              last_message_preview: content.slice(0, 120),
              last_message_at: nowIso,
            })
            .eq("id", targetPeerConvId);
        }

        await admin.from("chat_messages").insert({
          id: `msg_peer_${Date.now()}_${Math.floor(Math.random() * 900 + 100)}`,
          conversation_id: targetPeerConvId,
          sender_id: callerId,
          sender_name: callerName,
          is_mine: false,
          content,
          place_ref: placeRef,
          plan_ref: planRef,
          audio_url: audioUrl,
          created_at: nowIso,
        });
        mirrored = true;
      }
    }

    // Companion & pet_trial are now exclusively handled by M6 DeepSeek ai-engine (no canned double-reply!).
    // Only marked community bot accounts in direct/group chats reply here.
    let botReply: Record<string, unknown> | null = null;
    if (conv.kind === "direct" && !mirrored && conv.peer_user_id) {
      const { data: peer } = await admin
        .from("app_users")
        .select("id,nickname,is_bot")
        .eq("id", conv.peer_user_id)
        .maybeSingle();
      if (peer?.is_bot) {
        const replyContent = content.includes("下雨") || content.includes("雨")
          ? "如果下雨咱们直接转曲江隐世咖啡或者长安十二时辰，步行几分钟就到，完全不淋雨！"
          : content.includes("几点") || content.includes("时间")
            ? "我觉得下午 16:30 集合最舒服，不早起还能顺手拍蓝调时刻～"
            : `收到！我也正想聊「${conv.topic || "周末路线"}」，刚刚看腾讯地图算路过去很顺路～`;
        botReply = {
          id: `msg_srv_${Date.now()}_${Math.floor(Math.random() * 900 + 100)}`,
          conversation_id: convId,
          sender_id: peer.id,
          sender_name: peer.nickname,
          is_mine: false,
          content: replyContent,
        };
      }
    } else if (conv.kind === "group") {
      const { data: members } = await admin
        .from("chat_room_members")
        .select("user_id")
        .eq("conversation_id", convId);
      const memberIds = (members ?? []).map((m) => m.user_id).filter((id) => id !== callerId);
      if (memberIds.length > 0) {
        const { data: botUsers } = await admin
          .from("app_users")
          .select("id,nickname")
          .in("id", memberIds)
          .eq("is_bot", true);
        if (botUsers && botUsers.length > 0) {
          const picked = botUsers[Math.floor(Math.random() * botUsers.length)];
          const replyContent = content.includes("下雨") || content.includes("雨")
            ? "同意！雨天方案我举手赞成去室内馆或树影咖啡馆，零绕路。"
            : content.includes("几点") || content.includes("集合")
              ? "16:30 曲江集合没问题，我提前占好位置等大家！"
              : "+1！这个安排太舒服了，不赶路还能拍到好看的蓝调～";
          botReply = {
            id: `msg_srv_${Date.now()}_${Math.floor(Math.random() * 900 + 100)}`,
            conversation_id: convId,
            sender_id: picked.id,
            sender_name: picked.nickname,
            is_mine: false,
            content: replyContent,
          };
        }
      }
    }

    if (botReply) {
      await admin.from("chat_messages").insert(botReply);
      await admin
        .from("chat_conversations")
        .update({
          last_message_preview: `${botReply.sender_name}：${String(botReply.content).slice(0, 100)}`,
          last_message_at: new Date().toISOString(),
        })
        .eq("id", convId);
    }

    return jsonResp({ ok: true, message: savedMsg, mirrored, replied: Boolean(botReply) });
  }

  return jsonResp({ error: "未知 action" }, 400);
});
