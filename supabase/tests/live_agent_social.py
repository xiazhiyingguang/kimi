from __future__ import annotations

import json
import secrets
import time
import uuid
from datetime import date, timedelta
from pathlib import Path

import requests


ROOT = Path(__file__).resolve().parents[2]
env = dict(
    line.split("=", 1)
    for line in (ROOT / "backend/.env").read_text(encoding="utf-8-sig").splitlines()
    if "=" in line and not line.lstrip().startswith("#")
)
BASE = env["SUPABASE_URL"].strip().strip("\"'").rstrip("/")
KEY = env["SUPABASE_PUBLISHABLE_KEY"].strip().strip("\"'")
if BASE != "https://yexhjqpmdkttjibqhdgh.supabase.co":
    raise SystemExit("Unexpected project; verify deployment target first.")

run = uuid.uuid4().hex[:10]
receipt_path = ROOT / "supabase/tests" / f"live-agent-social-{run}.json"
receipt = {"project": "yexhjqpmdkttjibqhdgh", "run": run, "accounts": [], "checks": [], "completed": False}
accounts = []
test_city = "联调专用" + run
test_place = "沙坡尾"
today = date.today() + timedelta(days=7)
end = today + timedelta(days=2)
dates = f"{today:%Y.%m.%d} — {end:%Y.%m.%d}"
privacy_flags = {"绝不早起": True, "人挤人": True, "允许他人试聊我的宠物": True,
                 "携带公开笔记串门": True, "防套话隐私保护": True}
preferences = {"慢逛                         打卡": 0.25,
               "热闹                         清静": 0.8,
               "低预算                     高预算": 0.35,
               "社交性格": 2, "把关严格度": 1}


def save():
    receipt_path.write_text(json.dumps(receipt, ensure_ascii=False, indent=2), encoding="utf-8")


def check(name, condition, evidence=None):
    receipt["checks"].append({"name": name, "pass": bool(condition), "evidence": evidence})
    save()
    print(("PASS " if condition else "FAIL ") + name, flush=True)
    if not condition:
        raise RuntimeError(name)


def http(method, path, token=None, payload=None, expected=(200,), query=None, prefer=None, timeout=150):
    headers = {"apikey": KEY, "Content-Type": "application/json"}
    if token:
        headers["Authorization"] = "Bearer " + token
    if prefer:
        headers["Prefer"] = prefer
    start = time.monotonic()
    response = requests.request(method, BASE + path, headers=headers, json=payload, params=query, timeout=timeout)
    elapsed = round(time.monotonic() - start, 3)
    try:
        data = response.json() if response.content else None
    except ValueError:
        data = None
    if response.status_code not in expected:
        message = data.get("error", data.get("message", "")) if isinstance(data, dict) else ""
        raise RuntimeError(f"{method} {path}: HTTP {response.status_code} {str(message)[:250]}")
    return response.status_code, data, elapsed


def edge(name, account, action, expected=(200,), **fields):
    return http("POST", "/functions/v1/" + name, account["token"] if account else None,
                {"action": action, **fields}, expected)


def table(account, name, query, method="GET", payload=None, prefer=None, expected=(200, 201, 204)):
    return http(method, "/rest/v1/" + name, account["token"], payload, expected, query, prefer)


def register(label, pet):
    username = "wpcheck" + run + label.lower()
    code, data, elapsed = edge("buddy-auth", None, "register", username=username,
                               password=secrets.token_urlsafe(24), nickname="【联调】" + label, pet_name=pet)
    account = {"id": data["user_id"], "token": data["access_token"], "username": username, "pet": pet,
               "plan": "plan_test_" + run + "_" + label.lower()}
    accounts.append(account)
    receipt["accounts"].append({"id": account["id"], "username": username, "plan": account["plan"]})
    save()
    check("注册专用账号 " + label, code == 200 and bool(account["token"]), {"uid": account["id"], "seconds": elapsed})
    return account


def set_prefs(account, allowed):
    flags = {**privacy_flags, "允许他人试聊我的宠物": allowed}
    table(account, "user_preferences", {"on_conflict": "user_id"}, "POST",
          {"user_id": account["id"], "prefs": preferences, "flags": flags},
          "resolution=merge-duplicates,return=minimal")
    _, rows, _ = table(account, "user_preferences", {"select": "flags", "user_id": "eq." + account["id"]})
    if not rows or rows[0]["flags"].get("允许他人试聊我的宠物") is not allowed:
        raise RuntimeError("试聊权限没有持久化")


def fixture(account):
    table(account, "travel_plans", {"on_conflict": "id"}, "POST",
          {"id": account["plan"], "owner_user_id": account["id"], "title": "【联调】绑定旅行",
           "city": test_city, "dates": dates, "status": "待出发", "days": 3,
           "stop_places": [], "stops_detail": [], "cover_key": "art_coast"},
          "resolution=merge-duplicates,return=minimal")


def main():
    save()
    a = register("A", "青团测试")
    b = register("B", "毛球测试")
    set_prefs(a, True)
    set_prefs(b, False)
    fixture(a)
    fixture(b)
    code, data, _ = edge("ai-engine", a, "visit_generate", (404,),
                         plan_id=a["plan"], intent=f"到{test_city}拍照")
    check("关闭试聊时唯一同目的地候选被排除", code == 404, str(data.get("error", "")))
    code, data, _ = edge("ai-engine", a, "visit_generate", (400,), plan_id=b["plan"], intent="越权行程测试")
    check("拒绝绑定他人行程", code == 400, str(data.get("error", "")))
    set_prefs(b, True)

    post_id = "post_test_" + run
    receipt["post_id"] = post_id
    save()
    table(b, "explore_posts", {"on_conflict": "id"}, "POST",
          {"id": post_id, "author_id": b["id"], "author_name": "【联调】B",
           "title": "【联调】沙坡尾公开地点", "place": test_place, "city": test_city, "tag": "拍照",
           "body": "仅用于双账号联调测试的公开地点", "address": "", "district": "",
           "cover_key": "art_coast", "photos": [], "lat": 24.45, "lng": 118.08,
           "is_public": True, "like_count": 0}, "resolution=merge-duplicates,return=minimal")
    code, result, elapsed = edge("ai-engine", a, "visit_generate", plan_id=a["plan"],
                                 intent=f"和同目的地搭子去{test_place}拍照")
    card = result["card"]
    receipt["card_id"] = card["id"]
    save()
    check("确定性匹配命中绑定行程的 B 账号", card["target_user_id"] == b["id"] and
          card["bound_plan_id"] == a["plan"] and len(card["match_dimensions"]) == 5,
          {"score": card["match_score"], "dimensions": card["match_dimensions"]})
    check("真实 DeepSeek 串门三轮对话", result.get("model") == "deepseek-chat" and
          len(card["dialogue"]) == 3 and all(r.get("visitor") and r.get("host") for r in card["dialogue"]),
          {"model": result.get("model"), "server_ms": result.get("elapsed_ms"),
           "client_seconds": elapsed, "dialogue": card["dialogue"]})
    _, incoming, _ = edge("social-engine", b, "incoming_visits")
    found = next((row for row in incoming["cards"] if row["id"] == card["id"]), None)
    check("B 收到脱敏来访记录", found is not None and "intent" not in found and "bound_plan_id" not in found,
          {"card_id": card["id"], "dialogue_rounds": len(found["dialogue"]) if found else 0})
    _, raw, _ = table(b, "visit_cards", {"select": "id", "id": "eq." + card["id"]})
    check("B 无法通过数据接口直接读取 A 的卡片", raw == [])
    code, _, _ = edge("social-engine", b, "start_trial", (404,), card_id=card["id"])
    check("拒绝越权启动别人的试聊", code == 404)
    _, result, _ = edge("social-engine", a, "start_trial", card_id=card["id"])
    trial = result["conversation"]
    _, again, _ = edge("social-engine", a, "start_trial", card_id=card["id"])
    check("试聊创建幂等", trial["id"] == again["conversation"]["id"])
    receipt["trial_id"] = trial["id"]
    save()
    text = f"我也想去{test_place}拍照，你觉得那里怎样？"
    _, _, _ = edge("social-engine", a, "send_message", conversation_id=trial["id"],
                    id="msg_test_" + run + "_trial", content=text)
    _, chat, elapsed = edge("ai-engine", a, "chat", conversation_id=trial["id"], user_text=text, stream=False)
    check("真实 DeepSeek 试聊回复", chat.get("ok") is True and bool(chat.get("reply") or chat.get("message")),
          {"seconds": elapsed, "model": chat.get("model"), "reply": chat.get("reply"),
           "message_id": (chat.get("message") or {}).get("id")})
    _, b_rooms, _ = table(b, "chat_conversations", {"select": "id", "id": "eq." + trial["id"]})
    check("B 无权读取 A 私有试聊房间", b_rooms == [])

    _, unlocked, _ = edge("social-engine", a, "unlock_trial", conversation_id=trial["id"])
    a_dm = unlocked["conversation"]
    _, b_dms, _ = table(b, "chat_conversations", {"select": "*", "kind": "eq.direct",
                                                 "peer_user_id": "eq." + a["id"], "owner_user_id": "eq." + b["id"]})
    check("双方私聊破冰简报一致", len(b_dms) == 1 and a_dm.get("icebreaker") == b_dms[0].get("icebreaker") and
          len(a_dm.get("icebreaker", {}).get("openers", [])) == 3, a_dm.get("icebreaker"))
    b_dm = b_dms[0]
    brief = a_dm["icebreaker"]
    check("破冰卡片携带真实公开地点引用", brief.get("place_ref") == post_id and brief.get("suggested_place") == test_place, brief.get("place_ref"))
    chosen_stop = {"name": test_place, "city": test_city, "address": "",
                   "lat": 24.45, "lng": 118.08, "cover_key": "art_coast", "day_index": 2}
    table(a, "travel_plans", {"id": "eq." + a["plan"]}, "PATCH",
          {"stops_detail": [chosen_stop], "stop_places": [test_place]}, "return=minimal")
    _, updated, _ = table(a, "travel_plans", {"select": "stops_detail", "id": "eq." + a["plan"]})
    check("地点可写入选定行程第 2 天并持久化", bool(updated) and updated[0]["stops_detail"][0]["day_index"] == 2 and
          updated[0]["stops_detail"][0]["name"] == test_place, updated[0]["stops_detail"] if updated else [])
    receipt["direct_ids"] = [a_dm["id"], b_dm["id"]]
    save()
    _, reopened, _ = edge("social-engine", a, "unlock_trial", conversation_id=trial["id"])
    check("真人会话解锁幂等", reopened["conversation"]["id"] == a_dm["id"])
    for sender, recipient, src, dst, suffix in [(a, b, a_dm, b_dm, "a"), (b, a, b_dm, a_dm, "b")]:
        content = f"【联调】{suffix} 发出的消息 {run}"
        _, _, _ = edge("social-engine", sender, "send_message", conversation_id=src["id"],
                        id="msg_test_" + run + "_" + suffix, content=content)
        _, rows, _ = table(recipient, "chat_messages", {"select": "sender_id,is_mine,content",
                                                        "conversation_id": "eq." + dst["id"], "content": "eq." + content})
        check("真人消息跨账号送达 " + suffix.upper(), any(row["sender_id"] == sender["id"] and not row["is_mine"] for row in rows))
    set_prefs(b, False)
    code, _, _ = edge("social-engine", a, "start_trial", (403,), card_id=card["id"])
    check("撤销权限后拒绝再次试聊", code == 403)
    code, _, _ = edge("social-engine", a, "send_message", (403,), conversation_id=trial["id"],
                       id="msg_test_" + run + "_blocked", content="不应发送")
    check("撤销权限后拒绝试聊消息", code == 403)
    code, _, _ = edge("ai-engine", a, "chat", (403,), conversation_id=trial["id"], user_text="不应调用模型")
    check("撤销权限后拒绝 AI 回复", code == 403)
    receipt["completed"] = True
    save()


if __name__ == "__main__":
    try:
        main()
    except Exception as e:
        receipt["failure"] = str(e)
        save()
        print("FAIL:", str(e), flush=True)
        raise
    finally:
        for account in accounts:
            try:
                set_prefs(account, False)
            except Exception:
                pass
        if len(accounts) == 2 and receipt.get("post_id"):
            try:
                table(accounts[1], "explore_posts", {"id": "eq." + receipt["post_id"]},
                      "PATCH", {"is_public": False}, "return=minimal")
            except Exception:
                pass
        print("Receipt:", receipt_path, flush=True)
