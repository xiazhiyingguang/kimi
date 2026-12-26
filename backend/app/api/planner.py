from __future__ import annotations

from typing import Any

from fastapi import APIRouter
from pydantic import BaseModel, Field

from app.services.planner_service import audit_plan, generate_plan, repair_day_local

router = APIRouter(prefix="/api/v1/planner", tags=["M7 多约束智能排程与局部修复"])


class PlannerGenerateRequest(BaseModel):
    city: str = Field(default="西安")
    days: int = Field(default=2, ge=1, le=5)
    candidate_stops: list[dict[str, Any]] = Field(default_factory=list)
    flags: dict[str, bool] = Field(default_factory=dict)
    travel_mode: str = Field(default="walking")
    start_weekday: int | None = Field(default=None, ge=0, le=6)
    auto_fill: bool = Field(default=True)


class PlannerAuditRequest(BaseModel):
    days_plan: list[dict[str, Any]] = Field(default_factory=list)
    flags: dict[str, bool] = Field(default_factory=dict)
    travel_mode: str = Field(default="walking")
    start_weekday: int | None = Field(default=None, ge=0, le=6)


class PlannerRepairRequest(BaseModel):
    days_plan: list[dict[str, Any]] = Field(default_factory=list)
    target_day: int = Field(default=1, ge=1, le=5)
    scenario: str = Field(default="rain", description="rain | closed_or_queue | delay | add_stop")
    target_stop_name: str | None = None
    new_stop: dict[str, Any] | None = None
    rain_window: str | None = Field(default="14:00-18:00")
    delay_minutes: int = Field(default=90, ge=30, le=240)
    flags: dict[str, bool] = Field(default_factory=dict)
    travel_mode: str = Field(default="walking")
    start_weekday: int | None = Field(default=None, ge=0, le=6)


@router.post("/generate", summary="M7.1 OR-Tools CP-SAT 多约束智能排程")
def api_generate_plan(req: PlannerGenerateRequest):
    return generate_plan(
        city=req.city,
        days=req.days,
        candidate_stops=req.candidate_stops,
        flags=req.flags,
        travel_mode=req.travel_mode,
        start_weekday=req.start_weekday,
        auto_fill=req.auto_fill,
    )


@router.post("/audit", summary="M7.2 可解释行程体检判官")
def api_audit_plan(req: PlannerAuditRequest):
    return audit_plan(
        days_plan=req.days_plan,
        flags=req.flags,
        travel_mode=req.travel_mode,
        start_weekday=req.start_weekday,
    )


@router.post("/repair", summary="M7.3 毫秒级单日局部修复（锁定其余天数）")
def api_repair_plan(req: PlannerRepairRequest):
    return repair_day_local(
        days_plan=req.days_plan,
        target_day=req.target_day,
        scenario=req.scenario,
        target_stop_name=req.target_stop_name,
        new_stop=req.new_stop,
        rain_window=req.rain_window,
        delay_minutes=req.delay_minutes,
        flags=req.flags,
        travel_mode=req.travel_mode,
        start_weekday=req.start_weekday,
    )
