from __future__ import annotations

import os
import tempfile
from pathlib import Path

_TMP_DIR = tempfile.mkdtemp(prefix="wanderpop_m7_")
os.environ.setdefault("DATABASE_URL", f"sqlite:///{Path(_TMP_DIR, 'test.db').as_posix()}")
os.environ.setdefault("UPLOAD_DIR", str(Path(_TMP_DIR, "uploads")))

from fastapi.testclient import TestClient

from app.main import app


def test_m7_cpsat_generate_audit_and_local_repair():
    with TestClient(app) as client:
        # 1) M7.1 CP-SAT 多约束智能排程（周五起 2 天，绝不早起 + 避排队）
        gen = client.post(
            "/api/v1/planner/generate",
            json={
                "city": "西安",
                "days": 2,
                "start_weekday": 4,  # 周五、周六
                "flags": {"绝不早起": True, "排队超过 20 分钟": True},
                "candidate_stops": [
                    {"name": "大悦城天台", "city": "西安"},
                    {"name": "大雁塔北广场", "city": "西安"},
                    {"name": "大唐不夜城", "city": "西安"},
                    {"name": "翠华路", "city": "西安"},
                    {"name": "曲江隐世咖啡", "city": "西安"},
                    {"name": "长安十二时辰", "city": "西安"},
                ],
            },
        )
        assert gen.status_code == 200
        gdata = gen.json()
        assert gdata["ok"] is True
        assert gdata["solver"] == "ortools_cp_sat"
        assert len(gdata["days_plan"]) == 2
        # 验证大唐不夜城一定排在 18:00 之后，且绝不早起首站 >= 10:30
        all_stops = [st for d in gdata["days_plan"] for st in d["stops"]]
        datang = next(s for s in all_stops if s["name"] == "大唐不夜城")
        assert datang["start_time"] >= "18:00"
        for d in gdata["days_plan"]:
            if d["stops"]:
                assert d["stops"][0]["start_time"] >= "10:30"
        assert gdata["audit"]["hard_count"] == 0

        # 2) M7.2 可解释行程体检判官：故意构造周一陕历博闭馆 + 14:00 逛大唐不夜城 + 08:30 早起冲突
        bad_audit = client.post(
            "/api/v1/planner/audit",
            json={
                "start_weekday": 0,  # 周一
                "flags": {"绝不早起": True, "排队超过 20 分钟": True},
                "days_plan": [
                    {
                        "day": 1,
                        "weekday": 0,
                        "stops": [
                            {"name": "陕西历史博物馆", "city": "西安", "start_time": "08:30", "end_time": "11:00"},
                            {"name": "大唐不夜城", "city": "西安", "start_time": "14:00", "end_time": "15:30"},
                        ],
                    }
                ],
            },
        )
        assert bad_audit.status_code == 200
        adata = bad_audit.json()
        codes = {iss["code"] for iss in adata["issues"]}
        assert "CLOSED_WEEKDAY" in codes
        assert "LIGHTING_TOO_EARLY" in codes
        assert "TOO_EARLY_CONFLICT" in codes
        assert "HIGH_QUEUE_RISK" in codes
        assert adata["hard_count"] >= 2
        assert adata["grade"] == "存在硬伤"

        # 3) M7.3 毫秒级局部修复：只修第 1 天暴雨，第 2 天必须 100% 锁定未动
        base_days = gdata["days_plan"]
        locked_day2_before = base_days[1]

        rain_rep = client.post(
            "/api/v1/planner/repair",
            json={
                "days_plan": base_days,
                "target_day": 1,
                "scenario": "rain",
                "rain_window": "14:00-18:00",
                "start_weekday": 4,
            },
        )
        assert rain_rep.status_code == 200
        rdata = rain_rep.json()
        assert rdata["ok"] is True
        assert rdata["diff"]["unaffected_days_preserved"] is True
        assert rdata["diff"]["locked_days"] == [2]
        assert rdata["days_plan"][1] == locked_day2_before

        # 4) 延误 90 分钟 & 临时加点 & 闭馆平替
        delay_rep = client.post(
            "/api/v1/planner/repair",
            json={
                "days_plan": base_days,
                "target_day": 1,
                "scenario": "delay",
                "delay_minutes": 90,
                "start_weekday": 4,
            },
        )
        assert delay_rep.status_code == 200
        assert delay_rep.json()["days_plan"][1] == locked_day2_before

        add_rep = client.post(
            "/api/v1/planner/repair",
            json={
                "days_plan": base_days,
                "target_day": 2,
                "scenario": "add_stop",
                "new_stop": {"name": "曲江书城", "city": "西安"},
                "start_weekday": 4,
            },
        )
        assert add_rep.status_code == 200
        add_json = add_rep.json()
        assert add_json["days_plan"][0] == base_days[0]
        assert any(s["name"] == "曲江书城" for s in add_json["days_plan"][1]["stops"])
