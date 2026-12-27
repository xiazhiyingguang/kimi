type Row = Record<string, any>;

const riskKeys = ["绝不早起", "排队超过 20 分钟", "人挤人", "预算超标", "一天走两万步"];
const rhythmKeys = ["慢逛                         打卡", "热闹                         清静", "低预算                     高预算"];
export const allowsTrial = (pref?: Row) => pref?.flags?.["允许他人试聊我的宠物"] === true;
export const allowsPosts = (pref?: Row) => pref?.flags?.["携带公开笔记串门"] === true;
export function petStyle(pref?: Row): string {
  const style = ["热情破冰官", "挑剔美食家", "佛系慢游党"][Number(pref?.prefs?.["社交性格"] ?? 0)] ?? "热情破冰官";
  const strict = ["随和", "均衡", "严格"][Number(pref?.prefs?.["把关严格度"] ?? 1)] ?? "均衡";
  return style + "，把关" + strict;
}

export function planRange(plan: Row, now = new Date()): [number, number] | null {
  const matches = [...String(plan.dates ?? "").matchAll(/(?:(\d{4})[.\/-])?(\d{1,2})[.\/-](\d{1,2})/g)];
  if (!matches.length) return null;
  const parse = (match: RegExpMatchArray, year: number) => {
    const y = Number(match[1] || year), m = Number(match[2]), d = Number(match[3]);
    const time = Date.UTC(y, m - 1, d);
    const date = new Date(time);
    return date.getUTCMonth() === m - 1 && date.getUTCDate() === d ? time : NaN;
  };
  const year = Number(matches[0][1] || now.getUTCFullYear());
  const start = parse(matches[0], year);
  let end = matches.length > 1 ? parse(matches[1], year) : start + (Math.max(1, Number(plan.days) || 1) - 1) * 86400000;
  if (end < start && matches.length > 1 && !matches[1][1]) end = parse(matches[1], year + 1);
  return Number.isFinite(start) && Number.isFinite(end) && end >= start ? [start, end] : null;
}

const city = (value: unknown) => String(value ?? "").trim().replace(/市$/, "");
const values = (v: unknown): string[] => Array.isArray(v) ? v.map(String).filter(Boolean) : [];
const clean = (s: string) => s.trim().toLowerCase();
function interests(user: Row, posts: Row[]): string[] {
  return [...new Set([...values(user.travel_tags), ...posts.map(p => String(p.tag ?? ""))].map(clean).filter(Boolean))];
}
function risks(user: Row, pref?: Row): string[] {
  return riskKeys.filter(key => pref?.flags?.[key] ?? values(user.risk_tags).includes(key));
}
function early(plans: Row[]): boolean {
  return plans.some(p => Array.isArray(p.stops_detail) && p.stops_detail.some((s: Row) =>
    s.dayIndex !== -1 && (s.day_index !== -1) && /^0[0-8]:/.test(String(s.startTime ?? s.start_time ?? ""))));
}
export function rankMatch(
  me: Row, myPref: Row | undefined, myPlans: Row[], myPosts: Row[],
  peer: Row, peerPref: Row | undefined, peerPlans: Row[], peerPosts: Row[],
  intent: string, boundPlan?: Row, memories: string[] = [], taskCities: string[] = [],
) {
  if (!allowsTrial(peerPref)) return null;
  const aPlans = boundPlan ? [boundPlan] : myPlans;
  const targetCities = new Set(aPlans.map(p => city(p.city)).filter(Boolean));
  const requestedCity = [city(peer.home_city), ...peerPlans.map(p => city(p.city))]
    .find(c => c.length >= 2 && intent.includes(c));
  if (!boundPlan && taskCities.length && !requestedCity) return null;
  const samePlans = peerPlans.filter(p => targetCities.has(city(p.city)));
  const sameCity = !!city(me.home_city) && city(me.home_city) === city(peer.home_city);
  if (!boundPlan && intent === "找同城搭子" && !sameCity) return null;
  const requestedRange = !boundPlan ? planRange({ dates: intent }) : null;
  const taskDateOverlap = !!requestedRange && !!requestedCity && peerPlans.some(p => {
    if (requestedCity && city(p.city) !== requestedCity) return false;
    const range = planRange(p);
    return !!range && requestedRange[0] <= range[1] && range[0] <= requestedRange[1];
  });
  const overlap = taskDateOverlap || aPlans.some(a => samePlans.some(b => {
    if (city(a.city) !== city(b.city)) return false;
    const ar = planRange(a), br = planRange(b);
    return !!ar && !!br && ar[0] <= br[1] && br[0] <= ar[1];
  }));
  const dimensions: { label: string; points: number; max: number; detail: string }[] = [];
  const add = (label: string, points: number, max: number, detail: string) => dimensions.push({ label, points, max, detail });
  const destination = samePlans.length > 0 || !!requestedCity;
  const locality = !boundPlan && sameCity;
  add("目的地", destination ? 35 : locality ? 22 : 0, 35,
    samePlans.length ? "有相同目的地计划" : requestedCity ? "符合任务提及的城市" : locality ? "同城旅友" : "暂无共同目的地");
  add("出行日期", overlap ? 20 : 0, 20, overlap ? "同目的地行程日期重叠" : "暂无已确认的日期重叠");

  const known = rhythmKeys.filter(k => typeof myPref?.prefs?.[k] === "number" && typeof peerPref?.prefs?.[k] === "number");
  const similarity = known.reduce((sum, k) => sum + Math.max(0, 1 - Math.abs(myPref!.prefs[k] - peerPref!.prefs[k])), 0) / rhythmKeys.length;
  add("旅行节奏", Math.round(20 * similarity), 20, known.length ? (similarity >= .67 ? "旅行节奏相近" : "节奏仍需商量") : "节奏资料不足");

  const ar = risks(me, myPref), br = risks(peer, peerPref);
  const conflicts = [
    (ar.includes("绝不早起") && (early(peerPlans) || values(peer.travel_tags).some(t => /早起|日出|晨跑/.test(t)))) ||
      (br.includes("绝不早起") && (early(aPlans) || values(me.travel_tags).some(t => /早起|日出|晨跑/.test(t)))),
    (ar.includes("一天走两万步") && peerPref?.prefs?.[rhythmKeys[0]] >= .8) || (br.includes("一天走两万步") && myPref?.prefs?.[rhythmKeys[0]] >= .8),
    (ar.includes("人挤人") && peerPref?.prefs?.[rhythmKeys[1]] <= .15) || (br.includes("人挤人") && myPref?.prefs?.[rhythmKeys[1]] <= .15),
    (ar.includes("预算超标") && peerPref?.prefs?.[rhythmKeys[2]] >= .85) || (br.includes("预算超标") && myPref?.prefs?.[rhythmKeys[2]] >= .85),
    (ar.includes("排队超过 20 分钟") && values(peer.travel_tags).some(t => /排队|网红打卡/.test(t))) ||
      (br.includes("排队超过 20 分钟") && values(me.travel_tags).some(t => /排队|网红打卡/.test(t))),
  ].filter(Boolean).length;
  if (conflicts) return null;
  const commonRisks = ar.filter(r => br.includes(r));
  add("雷区", commonRisks.length ? Math.min(15, 7 + commonRisks.length * 3) : 0, 15,
    commonRisks.length ? "共同避坑：" + commonRisks.join("、") : "未发现明确冲突，需进一步核对");

  const ai = interests(me, myPosts), bi = interests(peer, peerPosts);
  const cleanIntent = clean(intent);
  const cleanMemories = memories.map(clean);
  const common = ai.filter(t => bi.includes(t));
  const taskHits = bi.filter(t => t.length >= 2 && cleanIntent.includes(t));
  const taskPlaces = peerPosts.filter(p => typeof p.place === "string" && p.place.length >= 2 && cleanIntent.includes(clean(p.place)));
  const memoryHits = bi.filter(t => t.length >= 2 && cleanMemories.some(m => m.includes(t)));
  add("旅行兴趣", Math.min(10, common.length * 3 + taskHits.length * 3 + taskPlaces.length * 4 + memoryHits.length * 2), 10,
    common.length ? "共同兴趣：" + common.join("、") : taskHits.length || taskPlaces.length ? "符合任务话题" : memoryHits.length ? "旅行兴趣与既有偏好相近" : "暂无已确认的共同兴趣");
  const score = dimensions.reduce((sum, d) => sum + d.points, 0);
  const strict = Math.max(Number(myPref?.prefs?.["把关严格度"] ?? 1), Number(peerPref?.prefs?.["把关严格度"] ?? 1));
  if (strict === 2 && score < 45) return null;
  if (boundPlan && !samePlans.length) return null;
  return { score, dimensions, common, commonRisks, overlap, sameCity, samePlans: samePlans.length, taskPlaces, taskHits, requestedCity, strict };
}
