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
