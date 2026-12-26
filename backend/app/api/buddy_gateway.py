from __future__ import annotations

import uuid
from typing import Any

import httpx
from fastapi import APIRouter, File, Header, HTTPException, UploadFile
from pydantic import BaseModel, Field

from app.core.config import get_settings

router = APIRouter(prefix="/api/v1/buddy", tags=["Buddy Supabase 网关"])


def _supabase_headers(authorization: str | None) -> dict[str, str]:
    settings = get_settings()
    api_key = settings.supabase_publishable_key or settings.supabase_secret_key
    if not settings.supabase_url or not api_key:
        raise HTTPException(status_code=503, detail="后端尚未配置 SUPABASE_URL / SUPABASE_PUBLISHABLE_KEY")
    headers = {"apikey": api_key, "Accept": "application/json"}
    if authorization:
        headers["Authorization"] = authorization
    return headers


async def _verify_supabase_user(authorization: str | None) -> dict[str, Any]:
    if not authorization or not authorization.lower().startswith("bearer "):
        raise HTTPException(status_code=401, detail="缺少 Supabase Bearer Token")
    settings = get_settings()
    async with httpx.AsyncClient(timeout=10.0) as client:
        resp = await client.get(
            f"{settings.supabase_url.rstrip('/')}/auth/v1/user",
            headers=_supabase_headers(authorization),
        )
    if resp.status_code != 200:
        raise HTTPException(status_code=401, detail="Supabase 登录凭证无效或已过期")
    return resp.json()


class PreferencesPayload(BaseModel):
    prefs: dict[str, float] = Field(default_factory=dict)
    flags: dict[str, bool] = Field(default_factory=dict)


class MemoryCreatePayload(BaseModel):
    content: str = Field(..., min_length=1, max_length=240)
    source: str = Field(default="manual", max_length=32)


@router.get("/status", summary="检查后端与 Supabase 云端联通状态")
async def buddy_gateway_status():
    settings = get_settings()
    configured = bool(settings.supabase_url and (settings.supabase_publishable_key or settings.supabase_secret_key))
    return {
        "ok": True,
        "supabase_configured": configured,
        "supabase_url": settings.supabase_url,
        "features": {
            "auth": True,
            "preferences_sync": True,
            "storage_buckets": ["post-images", "avatars", "voice-media"],
            "tencent_web_api_ready": bool(settings.tencent_map_web_key),
            "llm_ready": bool(settings.llm_api_key),
        },
    }


@router.get("/me/preferences", summary="读取当前 Supabase 登录用户的云端偏好与开关")
async def get_my_preferences(authorization: str | None = Header(default=None)):
    user = await _verify_supabase_user(authorization)
    uid = user["id"]
    settings = get_settings()
    async with httpx.AsyncClient(timeout=10.0) as client:
        resp = await client.get(
            f"{settings.supabase_url.rstrip('/')}/rest/v1/user_preferences?user_id=eq.{uid}&select=*",
            headers=_supabase_headers(authorization),
        )
    if resp.status_code >= 400:
        raise HTTPException(status_code=resp.status_code, detail=resp.text)
    rows = resp.json()
    return rows[0] if rows else {"user_id": uid, "prefs": {}, "flags": {}}


@router.put("/me/preferences", summary="保存当前 Supabase 登录用户的云端偏好与开关")
async def save_my_preferences(payload: PreferencesPayload, authorization: str | None = Header(default=None)):
    user = await _verify_supabase_user(authorization)
    uid = user["id"]
    settings = get_settings()
    headers = _supabase_headers(authorization)
    headers["Content-Type"] = "application/json"
    headers["Prefer"] = "resolution=merge-duplicates,return=representation"
    async with httpx.AsyncClient(timeout=10.0) as client:
        resp = await client.post(
            f"{settings.supabase_url.rstrip('/')}/rest/v1/user_preferences?on_conflict=user_id",
            headers=headers,
            json={"user_id": uid, "prefs": payload.prefs, "flags": payload.flags},
        )
    if resp.status_code >= 400:
        raise HTTPException(status_code=resp.status_code, detail=resp.text)
    return {"ok": True, "data": resp.json()}


@router.post("/me/memories", summary="新增一条宠物记忆并持久化到 Supabase")
async def add_my_memory(payload: MemoryCreatePayload, authorization: str | None = Header(default=None)):
    user = await _verify_supabase_user(authorization)
    uid = user["id"]
    settings = get_settings()
    headers = _supabase_headers(authorization)
    headers["Content-Type"] = "application/json"
    headers["Prefer"] = "return=representation"
    row = {"id": f"mem_{uuid.uuid4().hex[:12]}", "user_id": uid, "content": payload.content.strip(), "source": payload.source}
    async with httpx.AsyncClient(timeout=10.0) as client:
        resp = await client.post(
            f"{settings.supabase_url.rstrip('/')}/rest/v1/user_memories",
            headers=headers,
            json=row,
        )
    if resp.status_code >= 400:
        raise HTTPException(status_code=resp.status_code, detail=resp.text)
    return {"ok": True, "memory": resp.json()[0]}


@router.post("/media/{bucket}", summary="经由后端代理上传图片/语音至 Supabase Storage")
async def upload_media_to_supabase(
    bucket: str,
    file: UploadFile = File(...),
    authorization: str | None = Header(default=None),
):
    if bucket not in {"post-images", "avatars", "voice-media"}:
        raise HTTPException(status_code=400, detail="不支持的存储桶名称")
    user = await _verify_supabase_user(authorization)
    uid = user["id"]
    raw = await file.read()
    if not raw or len(raw) > 15 * 1024 * 1024:
        raise HTTPException(status_code=400, detail="文件为空或超过 15MB 限制")

    ext = (file.filename or "file.bin").rsplit(".", 1)[-1].lower()[:8]
    object_path = f"{uid}/{uuid.uuid4().hex[:16]}.{ext}"
    settings = get_settings()
    headers = _supabase_headers(authorization)
    headers["Content-Type"] = file.content_type or "application/octet-stream"
    headers["x-upsert"] = "true"

    upload_url = f"{settings.supabase_url.rstrip('/')}/storage/v1/object/{bucket}/{object_path}"
    async with httpx.AsyncClient(timeout=20.0) as client:
        resp = await client.post(upload_url, headers=headers, content=raw)
    if resp.status_code >= 400:
        raise HTTPException(status_code=resp.status_code, detail=resp.text)

    public_url = f"{settings.supabase_url.rstrip('/')}/storage/v1/object/public/{bucket}/{object_path}"
    return {"ok": True, "bucket": bucket, "path": object_path, "url": public_url}
