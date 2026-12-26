from __future__ import annotations

import os
import tempfile
from pathlib import Path

# 在导入 app 之前指向独立临时 SQLite 测试库与上传目录
_TMP_DIR = tempfile.mkdtemp(prefix="wanderpop_test_")
os.environ["DATABASE_URL"] = f"sqlite:///{Path(_TMP_DIR, 'test.db').as_posix()}"
os.environ["UPLOAD_DIR"] = str(Path(_TMP_DIR, "uploads"))
os.environ["LLM_API_KEY"] = ""  # 使用内置确定性多卡片演示流测试 SSE 协议

from fastapi.testclient import TestClient

from app.main import app


def auth_header(token: str) -> dict[str, str]:
    return {"Authorization": f"Bearer {token}"}


def test_full_backend_e2e():
    with TestClient(app) as client:
        # 1. Health check
        r = client.get("/health")
        assert r.status_code == 200
        assert r.json()["status"] == "ok"

        # 2. Auth: Demo login + Register + Profile + Follow + Shared Footprints
        bear_login = client.post("/api/v1/auth/login", json={"username": "bear", "password": "password123"})
        assert bear_login.status_code == 200
        bear_token = bear_login.json()["access_token"]

        reg = client.post(
            "/api/v1/auth/register",
            json={"username": "newbie", "password": "password123", "nickname": "旅行新人", "avatar_emoji": "🐰"},
        )
        assert reg.status_code == 200
        newbie_token = reg.json()["access_token"]
        newbie_id = reg.json()["user"]["id"]

        me = client.patch(
            "/api/v1/auth/me",
            headers=auth_header(newbie_token),
            json={"home_city": "深圳", "travel_taste_tags": ["海岛放空", "胶片手账"]},
        )
        assert me.status_code == 200
        assert me.json()["home_city"] == "深圳"

        fp_add = client.post(
            "/api/v1/auth/footprints",
            headers=auth_header(bear_token),
            json={"city_name": "京都", "country": "日本", "emoji": "⛩️", "lat": 35.0, "lng": 135.7},
        )
        assert fp_add.status_code == 200
        shared_fp = client.get("/api/v1/auth/footprints/shared", headers=auth_header(bear_token))
        assert shared_fp.status_code == 200
        assert shared_fp.json()["total_cities"] >= 3

        # 3. Map Plaza BBox Spatial Query + Like + Bookmark + One-Click Fork
        plaza = client.get("/api/v1/plaza/map?min_lat=20&max_lat=30&min_lng=95&max_lng=122&tag=海岛放空")
        assert plaza.status_code == 200
        assert any(item["city_name"] == "厦门" for item in plaza.json()["items"])

        like_r = client.post("/api/v1/plaza/trips/trp_xiamen_pub/like", headers=auth_header(newbie_token))
        assert like_r.status_code == 200 and like_r.json()["liked"] is True

        bm_r = client.post("/api/v1/plaza/trips/trp_xiamen_pub/bookmark", headers=auth_header(newbie_token))
        assert bm_r.status_code == 200 and bm_r.json()["bookmarked"] is True

        fork_r = client.post("/api/v1/plaza/trips/trp_xiamen_pub/fork", headers=auth_header(newbie_token))
        assert fork_r.status_code == 200
        forked_id = fork_r.json()["new_trip_id"]
        assert fork_r.json()["copied_events_count"] >= 2

        # 4. Trip CRUD, Invite Join, Optimistic Lock, Events, Reorder, Snapshot & Rollback, Soft Delete
        join_r = client.post("/api/v1/trips/join", headers=auth_header(newbie_token), json={"invite_code": "DALI88"})
        assert join_r.status_code == 200
        assert join_r.json()["id"] == "trp_dali_demo"

        trip_detail = client.get(f"/api/v1/trips/{forked_id}", headers=auth_header(newbie_token)).json()
        cur_ver = trip_detail["version"]

        # 乐观锁冲突验证
        conflict = client.patch(
            f"/api/v1/trips/{forked_id}",
            headers=auth_header(newbie_token),
            json={"title": "冲突测试", "expected_version": cur_ver + 99},
        )
        assert conflict.status_code == 409

        # 添加事件 + 保存快照 + 再删除 + 回滚快照
        ev_r = client.post(
            f"/api/v1/trips/{forked_id}/events",
            headers=auth_header(newbie_token),
            json={
                "day_index": 2,
                "event_type": "RESTAURANT",
                "title": "八市沙茶面",
                "lat": 24.4561,
                "lng": 118.0744,
                "start_time": "12:30",
            },
        )
        assert ev_r.status_code == 201
        ev_id = ev_r.json()["id"]

        snap_r = client.post(
            f"/api/v1/trips/{forked_id}/snapshots",
            headers=auth_header(newbie_token),
            json={"summary": "加入八市后快照"},
        )
        assert snap_r.status_code == 200
        snap_id = snap_r.json()["snapshot_id"]
        snap_count = snap_r.json()["event_count"]

        del_ev = client.delete(f"/api/v1/trips/{forked_id}/events/{ev_id}", headers=auth_header(newbie_token))
        assert del_ev.status_code == 200

        rb_r = client.post(
            f"/api/v1/trips/{forked_id}/snapshots/{snap_id}/rollback",
            headers=auth_header(newbie_token),
        )
        assert rb_r.status_code == 200
        assert rb_r.json()["restored_events"] == snap_count

        # 软删除 & 恢复
        assert client.delete(f"/api/v1/trips/{forked_id}", headers=auth_header(newbie_token)).status_code == 200
        assert client.post(f"/api/v1/trips/{forked_id}/restore", headers=auth_header(newbie_token)).status_code == 200

        # 5. Route Cache (1st miss -> 2nd hit)
        route_req = {
            "origin_poi_id": "poi_a",
            "origin_lat": 25.7145,
            "origin_lng": 100.1932,
            "dest_poi_id": "poi_b",
            "dest_lat": 25.7640,
            "dest_lng": 100.1725,
            "travel_type": "DRIVING",
        }
        r1 = client.post("/api/v1/trips/routes/calculate", json=route_req)
        assert r1.status_code == 200 and r1.json()["from_cache"] is False
        r2 = client.post("/api/v1/trips/routes/calculate", json=route_req)
        assert r2.status_code == 200 and r2.json()["from_cache"] is True

        # 6. Collaboration: Candidate Proposal -> Voting -> Promote -> Checklist Template -> WebSocket Live Broadcast
        prop = client.post(
            "/api/v1/trips/trp_dali_demo/candidates",
            headers=auth_header(newbie_token),
            json={"name": "龙龛码头看日出", "event_type": "PLAY", "lat": 25.702, "lng": 100.195, "reason": "红杉树超美"},
        )
        assert prop.status_code == 201
        cand_id = prop.json()["id"]

        vote_r = client.post(
            f"/api/v1/trips/trp_dali_demo/candidates/{cand_id}/vote",
            headers=auth_header(bear_token),
            json={"vote_type": "UP"},
        )
        assert vote_r.status_code == 200 and vote_r.json()["votes"]["UP"] == 2

        promo_r = client.post(
            f"/api/v1/trips/trp_dali_demo/candidates/{cand_id}/promote",
            headers=auth_header(bear_token),
            json={"day_index": 3, "start_time": "07:00"},
        )
        assert promo_r.status_code == 200 and promo_r.json()["scheduled_day"] == 3

        tpl_r = client.post(
            "/api/v1/trips/trp_dali_demo/checklist/import-template",
            headers=auth_header(bear_token),
            json={"template_key": "plateau"},
        )
        assert tpl_r.status_code == 200 and tpl_r.json()["imported_count"] == 2

        # WebSocket 实时房间协同验证
        with client.websocket_connect(f"/ws/trips/trp_dali_demo?token={bear_token}") as ws:
            first_msg = ws.receive_json()
            assert first_msg["type"] == "MEMBER_PRESENCE"
            assert any(m["user_id"] == "usr_bear" for m in first_msg["online_members"])

            ws.send_json({"type": "PING"})
            assert ws.receive_json()["type"] == "PONG"

            # 另一位队友发评论，WS 实时收到广播
            cmt_r = client.post(
                "/api/v1/trips/trp_dali_demo/comments",
                headers=auth_header(newbie_token),
                json={"target_type": "TRIP", "content": "明天早上 7 点大厅集合！"},
            )
            assert cmt_r.status_code == 201
            bcast = ws.receive_json()
            assert bcast["type"] == "COMMENT_ADDED"
            assert bcast["comment"]["content"] == "明天早上 7 点大厅集合！"

        # 7. Multi-Currency Ledger & Minimum-Transfers AA Settlement
        exp_r = client.post(
            "/api/v1/trips/trp_dali_demo/ledger/expenses",
            headers=auth_header(bear_token),
            json={
                "title": "菌子火锅晚餐",
                "category": "餐饮",
                "amount": 10000,
                "currency": "JPY",
                "split_mode": "EQUAL",
                "participant_user_ids": ["usr_bear", "usr_peach", "usr_fox", newbie_id],
            },
        )
        assert exp_r.status_code == 201
        assert exp_r.json()["amount_cny"] == 480.0

        ledger = client.get("/api/v1/trips/trp_dali_demo/ledger", headers=auth_header(bear_token))
        assert ledger.status_code == 200
        assert ledger.json()["summary"]["total_cny"] == 1680.0
        assert len(ledger.json()["summary"]["settlement_transfers"]) >= 1

        # 8. Photo EXIF Auto-Clustering -> Diary -> Stamps -> Image Upload
        cluster_r = client.post(
            "/api/v1/diaries/cluster-photos",
            headers=auth_header(bear_token),
            json={
                "home_lat": 31.2304,
                "home_lng": 121.4737,
                "photos": [
                    {"uri": "p0", "taken_at": 1700000000, "lat": 31.23, "lng": 121.47, "city_hint": "上海"},  # 在家应被过滤
                    {"uri": "p1", "taken_at": 1700100000, "lat": 25.71, "lng": 100.19, "city_hint": "大理"},
                    {"uri": "p2", "taken_at": 1700150000, "lat": 25.85, "lng": 100.13, "city_hint": "大理"},
                    {"uri": "p3", "taken_at": 1701000000, "lat": 24.44, "lng": 118.08, "city_hint": "厦门"},
                ],
            },
        )
        assert cluster_r.status_code == 200
        assert cluster_r.json()["draft_count"] == 2  # 自动分成大理 + 厦门两场旅行！

        up_r = client.post(
            "/api/v1/uploads/image",
            headers=auth_header(bear_token),
            files={"file": ("stamp.png", b"\x89PNG\r\n\x1a\nFAKEPNGDATA", "image/png")},
        )
        assert up_r.status_code == 200
        assert up_r.json()["url"].startswith("/uploads/")

        stamp_r = client.post(
            "/api/v1/stamps",
            headers=auth_header(bear_token),
            json={"album_name": "海岛手账", "title": "鼓浪屿灯塔章", "image_url": up_r.json()["url"], "city_name": "厦门"},
        )
        assert stamp_r.status_code == 201

        # 9. AI Companion SSE Streaming Multi-Card + Link Parser + Added Place Tracking
        with client.stream(
            "POST",
            "/api/v1/ai/chat/stream",
            headers=auth_header(bear_token),
            json={"prompt": "帮我们 4 个人规划厦门 3 天海岛慢游", "trip_id": "trp_dali_demo"},
        ) as sse:
            assert sse.status_code == 200
            raw_stream = "".join(sse.iter_text())
            assert "event: session" in raw_stream
            assert "event: thinking" in raw_stream
            assert "event: text_delta" in raw_stream
            assert "event: poi_list_card" in raw_stream
            assert "event: journey_plan_card" in raw_stream
            assert "event: done" in raw_stream

        sessions = client.get("/api/v1/ai/sessions", headers=auth_header(bear_token)).json()["items"]
        assert len(sessions) >= 1
        msgs = client.get(f"/api/v1/ai/sessions/{sessions[0]['id']}/messages", headers=auth_header(bear_token)).json()["items"]
        assert len(msgs) == 2 and len(msgs[1]["cards"]) >= 4

        parsed = client.post(
            "/api/v1/ai/parse-link",
            headers=auth_header(bear_token),
            json={"raw_text_or_url": "去厦门一定要逛沙坡尾艺术西区，下午去黄厝沙滩看日落，第二天去鼓浪屿！"},
        )
        assert parsed.status_code == 200
        assert parsed.json()["detected_city"] == "厦门"
        assert len(parsed.json()["extracted_pois"]) >= 3

        mark = client.post(
            "/api/v1/ai/added-places",
            headers=auth_header(bear_token),
            json={"journey_id": "trp_dali_demo", "message_uuid": msgs[1]["id"], "place_id": "poi_xm_shapowei"},
        )
        assert mark.status_code == 200 and mark.json()["recorded"] is True

        # 10. Real Users Directory + WeChat-style DM & Group Chat
        users_r = client.get("/api/v1/auth/users")
        assert users_r.status_code == 200 and users_r.json()["total"] >= 8

        chats_r = client.get("/api/v1/chats", headers=auth_header(bear_token))
        assert chats_r.status_code == 200 and len(chats_r.json()["items"]) >= 5

        dm_r = client.post(
            "/api/v1/chats/direct",
            headers=auth_header(bear_token),
            json={"target_user_id": newbie_id},
        )
        assert dm_r.status_code == 200
        dm_id = dm_r.json()["id"]

        send_dm = client.post(
            f"/api/v1/chats/{dm_id}/messages",
            headers=auth_header(bear_token),
            json={"content": "欢迎加入 WanderPop，一起去大唐不夜城逛小店！"},
        )
        assert send_dm.status_code == 200

        grp_r = client.post(
            "/api/v1/chats/group",
            headers=auth_header(bear_token),
            json={"name": "西安周末碳水群", "member_user_ids": ["usr_ali", "usr_peach", newbie_id]},
        )
        assert grp_r.status_code == 200 and grp_r.json()["member_count"] == 4

        grp_msgs = client.get(f"/api/v1/chats/{grp_r.json()['id']}/messages", headers=auth_header(newbie_token))
        assert grp_msgs.status_code == 200 and len(grp_msgs.json()["items"]) >= 1
