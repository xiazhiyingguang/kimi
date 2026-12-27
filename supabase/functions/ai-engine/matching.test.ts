import { test } from "node:test";
import assert from "node:assert/strict";
import { allowsTrial, planRange, rankMatch } from "./matching.ts";

const prefs = {
  prefs: {
    "慢逛                         打卡": .25,
    "热闹                         清静": .7,
    "低预算                     高预算": .4,
  },
  flags: { "允许他人试聊我的宠物": true, "绝不早起": true, "人挤人": true },
};
const me = { id: "me", home_city: "西安", travel_tags: ["咖啡馆"] };
const peer = { id: "peer", home_city: "成都", travel_tags: ["咖啡馆"] };
const myPlan = { city: "厦门", dates: "2026.12.29 — 12.31", days: 3 };
const peerPlan = { city: "厦门市", dates: "2026.12.30 — 2027.01.02", days: 4 };
const match = (targetPrefs = prefs, plans = [peerPlan]) =>
  rankMatch(me, prefs, [myPlan], [], peer, targetPrefs, plans, [], "去厦门拍照", myPlan);

test("explicit opt-in is required", () => {
  assert.equal(allowsTrial(undefined), false);
  assert.equal(match({ ...prefs, flags: {} }), null);
  assert.equal(match({ ...prefs, flags: { ...prefs.flags, "允许他人试聊我的宠物": false } }), null);
});

test("cross-year and legacy date ranges are parsed", () => {
  assert.deepEqual(planRange({ dates: "2026.12.30 — 01.02" }), [Date.UTC(2026, 11, 30), Date.UTC(2027, 0, 2)]);
  assert.deepEqual(planRange({ dates: "12.29", days: 3 }, new Date("2026-12-26")), [Date.UTC(2026, 11, 29), Date.UTC(2026, 11, 31)]);
  assert.equal(planRange({ dates: "2026.02.30" }), null);
});

test("bound plan destination and overlap use genuine data and deterministic scores", () => {
  const result = match()!;
  assert.equal(result.overlap, true);
  assert.equal(result.score, result.dimensions.reduce((sum, d) => sum + d.points, 0));
  assert.deepEqual(result, match());
  assert.equal(match(prefs, [{ ...peerPlan, city: "广州" }]), null);
  const later = match(prefs, [{ ...peerPlan, dates: "2027.01.05 — 01.08" }])!;
  assert.equal(later.overlap, false);
  assert.equal(result.score - later.score, 20);
});

test("confirmed early-start conflicts are excluded", () => {
  assert.equal(match(prefs, [{ ...peerPlan, stops_detail: [{ day_index: 1, start_time: "07:00" }] }]), null);
  assert.ok(match(prefs, [{ ...peerPlan, stops_detail: [{ day_index: -1, start_time: "07:00" }] }]));
});

test("explicit task destination and shared public interests influence ranking", () => {
  const targetPosts = [{ place: "沙坡尾", tag: "拍照" }];
  const candidate = rankMatch(me, prefs, [], [], peer, prefs, [peerPlan], targetPosts, "12.30去厦门沙坡尾拍照");
  assert.equal(candidate?.requestedCity, "厦门");
  assert.equal(candidate?.taskPlaces[0].place, "沙坡尾");
  assert.equal(candidate?.overlap, true);
  assert.ok(candidate!.dimensions.find(d => d.label === "旅行兴趣")!.points > 0);
});


test("a same-day plan in an unrelated city cannot satisfy an explicit destination", () => {
  const result = rankMatch(me, prefs, [], [], peer, prefs, [{ ...peerPlan, city: "成都" }], [],
    "12.30去厦门", undefined, [], ["厦门"]);
  assert.equal(result, null);
  assert.equal(rankMatch(me, prefs, [], [], peer, prefs, [], [], "找同城搭子"), null);
});

test("interest matching against task intent and memories is case-insensitive", () => {
  const englishPeer = { ...peer, travel_tags: ["Citywalk", "Coffee"] };
  const candidate = rankMatch(me, prefs, [], [], englishPeer, prefs, [peerPlan], [], "周末想找人一起 CITYWALK 喝 coffee", undefined, ["偏爱慢节奏 Coffee 店"]);
  assert.ok(candidate);
  assert.ok(candidate.taskHits.includes("citywalk"));
  assert.ok(candidate.dimensions.find(d => d.label === "旅行兴趣")!.points > 0);
});
