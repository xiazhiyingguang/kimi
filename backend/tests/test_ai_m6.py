from __future__ import annotations

import os
import tempfile
from pathlib import Path

_TMP_DIR = tempfile.mkdtemp(prefix="wanderpop_m6_")
os.environ.setdefault("DATABASE_URL", f"sqlite:///{Path(_TMP_DIR, 'test.db').as_posix()}")
os.environ.setdefault("UPLOAD_DIR", str(Path(_TMP_DIR, "uploads")))
# 单元测试在离线沙箱运行，验证端点协议与降级闭环；真实 DeepSeek 链路另由云端实测验证
os.environ["LLM_API_KEY"] = ""

from fastapi.testclient import TestClient

from app.main import app


def test_m6_ai_endpoints_and_audit_integration():
    with TestClient(app) as client:
        login = client.post("/api/v1/auth/login", json={"username": "bear", "password": "password123"})
        assert login.status_code == 200
        headers = {"Authorization": f"Bearer {login.json()['access_token']}"}

        # 1) 攻略解析 + 联动 M7 体检判官
        parsed = client.post(
            "/api/v1/ai/parse-link",
            headers=headers,
            json={"raw_text_or_url": "西安2日游：上午去大雁塔北广场，中午翠华路吃肉夹馍，下午去大唐不夜城和长安十二时辰。"},
        )
        assert parsed.status_code == 200
        pdata = parsed.json()
        assert pdata["detected_city"] == "西安"
        assert len(pdata["extracted_pois"]) >= 2
        assert "audit" in pdata and "score" in pdata["audit"]

        # 2) 双宠串门破冰卡片生成
        visit = client.post(
            "/api/v1/ai/visit-generate",
            headers=headers,
            json={"intent": "交换私藏去处", "my_pet": "青团", "target_nickname": "长安阿梨", "target_pet": "阿橘"},
        )
        assert visit.status_code == 200
        vdata = visit.json()
        assert vdata["match_score"] >= 78
        assert vdata["pet_opening"] and vdata["target_reply"]

        # 3) 碎碎念偏好提炼
        mem = client.post(
            "/api/v1/ai/extract-memories",
            headers=headers,
            json={"memos": ["下次想去海边看日落，带上相机。", "下雨天躲进咖啡馆听雨也很舒服。"]},
        )
        assert mem.status_code == 200
        mdata = mem.json()
        assert len(mdata["memories"]) >= 1
