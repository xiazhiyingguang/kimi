import { test } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { stripTypeScriptTypes } from "node:module";
import * as matching from "../functions/ai-engine/matching.ts";

class MemoryQuery {
  constructor(rows) { this.rows = rows; this.filters = []; this.mode = "read"; this.cap = Infinity; }
  select() { return this; }
  eq(k, v) { this.filters.push(r => r[k] === v); return this; }
  in(k, values) { this.filters.push(r => values.includes(r[k])); return this; }
  is(k, v) { this.filters.push(r => (r[k] ?? null) === v); return this; }
  order() { return this; }
  limit(n) { this.cap = n; return this; }
  maybeSingle() { this.one = true; return this; }
  single() { this.one = true; return this; }
  insert(value) { this.mode = "insert"; this.value = value; return this; }
  upsert(value, options) { this.mode = "upsert"; this.value = value; this.options = options; return this; }
  update(value) { this.mode = "update"; this.value = value; return this; }
  then(resolve, reject) {
    try {
      let result = this.rows.filter(row => this.filters.every(filter => filter(row)));
      if (this.mode === "update") result.forEach(row => Object.assign(row, this.value));
      if (this.mode === "insert" || this.mode === "upsert") {
        const row = this.rows.find(r => r.id === this.value.id);
        if (this.mode === "upsert" && row) {
          if (this.options?.ignoreDuplicates) result = [];
          else { Object.assign(row, this.value); result = [row]; }
        } else {
          const newRow = { ...this.value };
          this.rows.push(newRow);
          result = [newRow];
        }
      }
      result = result.slice(0, this.cap);
      resolve({ data: this.one ? result[0] ?? null : result, error: null });
    } catch (error) { reject(error); }
  }
}

function loadHandler(relative, tables, responses) {
  let handler;
  const Deno = { env: { get: () => "test-local" }, serve(cb) { handler = cb; } };
  const createClient = () => ({
    auth: { getUser: async token => ({ data: { user: { id: token } }, error: null }) },
    from(name) {
      tables[name] ??= [];
      return new MemoryQuery(tables[name]);
    },
  });
  const fetch = async (url, options) => {
    if (url.endsWith("/auth/v1/user")) {
      return Response.json({ id: options.headers.Authorization.slice(7) });
    }
    if (url.includes("deepseek.com")) {
      const body = JSON.parse(options.body);
      responses.push(body.messages);
      return Response.json({ choices: [{ message: { content: "可以聊聊沙坡尾，也需要主人确认实际安排。" } }] });
    }
    throw new Error("Unexpected mock endpoint");
  };
  const source = readFileSync(new URL(relative, import.meta.url), "utf8").replace(/^import .*;\r?$/gm, "");
  const stripped = stripTypeScriptTypes(source);
  new Function("Deno", "createClient", "postgres", "fetch", ...Object.keys(matching), stripped)(
    Deno, createClient, () => { throw new Error("Unexpected vault call"); }, fetch, ...Object.values(matching),
  );
  return async (user, body) => {
    const response = await handler(new Request("http://local.test", {
      method: "POST",
      headers: { Authorization: "Bearer " + user, "Content-Type": "application/json" },
      body: JSON.stringify(body),
    }));
    return { code: response.status, ...(await response.json()) };
  };
}

test("visit, incoming record, trial permission, and shared brief follow the real Edge handlers", async () => {
  const flags = { "允许他人试聊我的宠物": true, "携带公开笔记串门": true };
  const me = "alice-user", peer = "bob-user", denied = "other-user";
  const tables = {
    app_users: [
      { id: me, nickname: "小熊", pet_name: "青团", home_city: "西安", travel_tags: ["拍照"] },
      { id: peer, nickname: "新朋友", pet_name: "毛球", home_city: "厦门", travel_tags: ["拍照"] },
      { id: denied, nickname: "拒绝试聊", pet_name: "小兔", home_city: "厦门", travel_tags: ["拍照"] },
    ],
    user_preferences: [
      { user_id: me, flags, prefs: {} },
      { user_id: peer, flags, prefs: {} },
      { user_id: denied, flags: { ...flags, "允许他人试聊我的宠物": false }, prefs: {} },
    ],
    travel_plans: [
      { id: "my-plan", owner_user_id: me, city: "厦门", dates: "2026.12.29 — 12.31", status: "待出发" },
      { id: "peer-plan", owner_user_id: peer, city: "厦门", dates: "2026.12.30 — 12.31", status: "待出发" },
      { id: "other-plan", owner_user_id: denied, city: "厦门", dates: "2026.12.29 — 12.31", status: "待出发" },
    ],
    explore_posts: [{ id: "post-public", author_id: peer, place: "沙坡尾", city: "厦门", title: "拍照机位", tag: "拍照", is_public: true }],
    user_memories: [{ user_id: me, content: "私密记忆绝不应该暴露" }],
    visit_cards: [], chat_conversations: [], chat_messages: [],
  };
  const calls = [];
  const ai = loadHandler("../functions/ai-engine/index.ts", tables, calls);
  const social = loadHandler("../functions/social-engine/index.ts", tables, calls);
  const bad = await ai(me, { action: "visit_generate", plan_id: "peer-plan" });
  assert.equal(bad.code, 400);
  const result = await ai(me, { action: "visit_generate", intent: "沙坡尾拍照（私人备注）", plan_id: "my-plan" });
  assert.equal(result.code, 200);
  assert.equal(result.card.target_user_id, peer);
  assert.equal(result.card.dialogue.length, 3);
  assert.equal(calls.length, 6);
  assert.ok(calls[0][0].content.includes("来访"));
  assert.ok(calls[1][0].content.includes("接待"));
  assert.ok(!JSON.stringify(calls).includes("私人备注"));
  assert.ok(!JSON.stringify(calls).includes("私密记忆"));
  const incoming = await social(peer, { action: "incoming_visits" });
  assert.equal(incoming.cards.length, 1);
  assert.equal(incoming.cards[0].bound_plan_id, undefined);
  assert.equal(incoming.cards[0].intent, undefined);
  assert.equal((await social(denied, { action: "incoming_visits" })).cards.length, 0);
  const req = { action: "start_trial", card_id: result.card.id };
  assert.equal((await social(denied, req)).code, 404);
  const trial = await social(me, req);
  assert.equal(trial.code, 200);
  assert.equal((await social(me, req)).conversation.id, trial.conversation.id);
  assert.equal(tables.chat_messages.length, 1);
  tables.chat_messages.push({ id: "user-message", conversation_id: trial.conversation.id, content: "我也想去沙坡尾", is_mine: true });
  const dm = await social(me, { action: "unlock_trial", conversation_id: trial.conversation.id });
  assert.equal(dm.code, 200);
  const rooms = tables.chat_conversations.filter(r => r.kind === "direct");
  assert.equal(rooms.length, 2);
  assert.deepEqual(rooms[0].icebreaker, rooms[1].icebreaker);
  assert.equal(rooms[0].icebreaker.suggested_place, "沙坡尾");
  assert.equal(rooms[0].icebreaker.openers.length, 3);
  assert.equal((await social(me, { action: "unlock_trial", conversation_id: trial.conversation.id })).conversation.id, dm.conversation.id);
  assert.equal(tables.chat_conversations.filter(r => r.kind === "direct").length, 2);
  tables.user_preferences[1].flags = { ...flags, "允许他人试聊我的宠物": false };
  assert.equal((await social(me, req)).code, 403);
  assert.equal((await ai(me, { action: "chat", conversation_id: trial.conversation.id, user_text: "你好" })).code, 403);
});
