from __future__ import annotations

from contextlib import asynccontextmanager
from pathlib import Path

from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
from fastapi.staticfiles import StaticFiles

from app.api import ai, auth, buddy_gateway, chat, collab, lbs, planner, plaza, social_extras, spots, trips
from app.core.config import get_settings
from app.core.database import Base, SessionLocal, check_database_health, engine
from app.core.middleware import RequestContextMiddleware, register_exception_handlers
from app.services.seed_service import seed_demo_data


@asynccontextmanager
async def lifespan(app: FastAPI):
    settings = get_settings()
    Path(settings.upload_dir).mkdir(parents=True, exist_ok=True)
    Base.metadata.create_all(bind=engine)
    db = SessionLocal()
    try:
        seed_demo_data(db)
    finally:
        db.close()
    yield


def create_app() -> FastAPI:
    settings = get_settings()
    app = FastAPI(
        title=settings.app_name,
        version=settings.app_version,
        description=(
            "WanderPop 多人互动旅行社交 App 完整后端服务：涵盖 Supabase Postgres / Auth / Storage 网关、"
            "JWT 鉴权、好友与共同足迹、地图社交广场（BBox 空间查询 + 一键抄作业 Fork）、"
            "多人协同行程房（15 类节点 + 拖拽重排 + 乐观锁 + 历史快照 + 回收站）、"
            "WebSocket 实时房间广播、灵感投票池、协作分工清单、本地共享算路缓存、"
            "多币种 AA 最小转账结算、相册 EXIF 自动聚类旅行日记、印章收藏与 AI 流式多卡片（SSE）+ 游记解析。"
        ),
        lifespan=lifespan,
    )

    app.add_middleware(RequestContextMiddleware)
    app.add_middleware(
        CORSMiddleware,
        allow_origins=["*"],
        allow_credentials=True,
        allow_methods=["*"],
        allow_headers=["*"],
    )
    register_exception_handlers(app)

    upload_dir = Path(settings.upload_dir)
    upload_dir.mkdir(parents=True, exist_ok=True)
    app.mount("/uploads", StaticFiles(directory=str(upload_dir)), name="uploads")

    app.include_router(buddy_gateway.router)
    app.include_router(lbs.router)
    app.include_router(planner.router)
    app.include_router(auth.router)
    app.include_router(chat.router)
    app.include_router(spots.router)
    app.include_router(plaza.router)
    app.include_router(trips.router)
    app.include_router(collab.router)
    app.include_router(social_extras.router)
    app.include_router(ai.router)

    @app.get("/health", tags=["健康检查"])
    def health():
        db_health = check_database_health()
        return {
            "status": "ok" if db_health["ok"] else "degraded",
            "service": settings.app_name,
            "version": settings.app_version,
            "database": db_health,
            "supabase": {
                "configured": bool(settings.supabase_url and (settings.supabase_publishable_key or settings.supabase_secret_key)),
                "url": settings.supabase_url,
            },
        }

    return app


app = create_app()
