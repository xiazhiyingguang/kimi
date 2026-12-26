from __future__ import annotations

import json
import os
import uuid
from pathlib import Path
from typing import Optional

from fastapi import APIRouter, Depends, File, HTTPException, Query, UploadFile, status
from sqlalchemy import desc, select
from sqlalchemy.orm import Session

from app.api.trips import require_trip_member
from app.core.config import get_settings
from app.core.database import get_db
from app.core.security import get_current_user
from app.core.ws_manager import room_manager
from app.models.entities import (
    LedgerExpense,
    PlaceCollection,
    PlaceCollectionItem,
    StampCollect,
    TravelDiary,
    TripMember,
    User,
    new_id,
)
from app.schemas.dto import (
    CollectionCreateRequest,
    CollectionItemCreateRequest,
    DiaryCreateRequest,
    ExpenseCreateRequest,
    PhotoClusterRequest,
    StampCreateRequest,
)
from app.services.ai_service import cluster_photos_to_diary_drafts
from app.services.ledger_service import compute_splits_cny, get_rate_to_cny, simplify_debts

router = APIRouter(prefix="/api/v1", tags=["收藏夹、多币种AA记账、旅行日记、印章收集与文件上传"])


# ---------- 1. 地点收藏夹 ----------
@router.get("/collections", summary="获取我的与公开地点收藏夹")
def list_collections(user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    cols = (
        db.execute(
            select(PlaceCollection)
            .where((PlaceCollection.owner_id == user.id) | (PlaceCollection.is_public.is_(True)))
            .order_by(desc(PlaceCollection.created_at))
        )
        .scalars()
        .all()
    )
    result = []
    for c in cols:
        items = db.execute(select(PlaceCollectionItem).where(PlaceCollectionItem.collection_id == c.id)).scalars().all()
        result.append(
            {
                "id": c.id,
                "owner_id": c.owner_id,
                "title": c.title,
                "description": c.description,
                "city_name": c.city_name,
                "is_public": c.is_public,
                "item_count": len(items),
                "items": [
                    {
                        "id": i.id,
                        "poi_id": i.poi_id,
                        "name": i.name,
                        "category": i.category,
                        "lat": i.lat,
                        "lng": i.lng,
                        "remark": i.remark,
                    }
                    for i in items
                ],
            }
        )
    return {"items": result}


@router.post("/collections", status_code=status.HTTP_201_CREATED, summary="创建地点收藏夹")
def create_collection(body: CollectionCreateRequest, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    col = PlaceCollection(
        id=new_id("col"),
        owner_id=user.id,
        title=body.title,
        description=body.description,
        city_name=body.city_name,
        is_public=body.is_public,
    )
    db.add(col)
    db.commit()
    return {"id": col.id, "title": col.title, "city_name": col.city_name, "is_public": col.is_public}


@router.post("/collections/{collection_id}/items", status_code=status.HTTP_201_CREATED, summary="向收藏夹添加地点")
def add_collection_item(
    collection_id: str,
    body: CollectionItemCreateRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    col = db.get(PlaceCollection, collection_id)
    if not col:
        raise HTTPException(status_code=404, detail="收藏夹不存在")
    item = PlaceCollectionItem(
        id=new_id("pci"),
        collection_id=collection_id,
        poi_id=body.poi_id or new_id("poi"),
        name=body.name,
        category=body.category,
        lat=body.lat,
        lng=body.lng,
        remark=body.remark,
        added_by=user.id,
    )
    db.add(item)
    db.commit()
    return {"id": item.id, "collection_id": collection_id, "name": item.name, "poi_id": item.poi_id}


# ---------- 2. 旅途多币种记账 & 多人 AA 最小转账结算 ----------
@router.get("/trips/{trip_id}/ledger", summary="获取行程账单明细、分类统计及最少转账次数 AA 结算方案")
def get_trip_ledger(trip_id: str, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    require_trip_member(db, trip_id, user.id, require_edit=False)
    expenses = (
        db.execute(select(LedgerExpense).where(LedgerExpense.trip_id == trip_id).order_by(desc(LedgerExpense.created_at)))
        .scalars()
        .all()
    )
    member_rows = db.execute(
        select(User).join(TripMember, TripMember.user_id == User.id).where(TripMember.trip_id == trip_id)
    ).scalars().all()
    user_map = {u.id: {"nickname": u.nickname, "avatar_emoji": u.avatar_emoji} for u in member_rows}
    summary = simplify_debts(expenses, user_map)
    return {
        "trip_id": trip_id,
        "summary": summary,
        "expenses": [
            {
                "id": e.id,
                "title": e.title,
                "category": e.category,
                "amount": e.amount,
                "currency": e.currency,
                "exchange_rate": e.exchange_rate,
                "amount_cny": e.amount_cny,
                "payer_user_id": e.payer_user_id,
                "payer_nickname": user_map.get(e.payer_user_id, {}).get("nickname", e.payer_user_id),
                "split_mode": e.split_mode,
                "splits_cny": json.loads(e.splits_json or "{}"),
                "poi_id": e.poi_id,
                "receipt_url": e.receipt_url,
                "created_at": e.created_at.isoformat(),
            }
            for e in expenses
        ],
    }


@router.post("/trips/{trip_id}/ledger/expenses", status_code=status.HTTP_201_CREATED, summary="新增一笔旅途多币种消费（自动汇率换算与 AA 分摊）")
async def create_expense(
    trip_id: str,
    body: ExpenseCreateRequest,
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    require_trip_member(db, trip_id, user.id, require_edit=True)
    payer_id = body.payer_user_id or user.id
    rate = get_rate_to_cny(body.currency)
    amount_cny = round(body.amount * rate, 2)

    participants = body.participant_user_ids
    if not participants and body.split_mode == "EQUAL":
        participants = db.execute(select(TripMember.user_id).where(TripMember.trip_id == trip_id)).scalars().all()

    splits = compute_splits_cny(
        amount_cny=amount_cny,
        split_mode=body.split_mode,
        participant_user_ids=participants,
        custom_splits=body.custom_splits,
        rate_to_cny=rate,
        fallback_payer_id=payer_id,
    )
    exp = LedgerExpense(
        id=new_id("exp"),
        trip_id=trip_id,
        payer_user_id=payer_id,
        title=body.title,
        category=body.category,
        amount=body.amount,
        currency=body.currency.upper(),
        exchange_rate=rate,
        amount_cny=amount_cny,
        poi_id=body.poi_id,
        split_mode=body.split_mode,
        splits_json=json.dumps(splits, ensure_ascii=False),
        receipt_url=body.receipt_url,
    )
    db.add(exp)
    db.commit()
    await room_manager.broadcast(trip_id, {"type": "LEDGER_UPDATED", "trip_id": trip_id, "expense_id": exp.id})
    return {
        "id": exp.id,
        "title": exp.title,
        "amount": exp.amount,
        "currency": exp.currency,
        "amount_cny": exp.amount_cny,
        "splits_cny": splits,
    }


# ---------- 3. 旅行日记 & 相册 EXIF 自动聚类 ----------
@router.post("/diaries/cluster-photos", summary="根据本地照片时间与 GPS 坐标自动过滤常驻地并聚类生成旅行日记草案")
def cluster_photos(body: PhotoClusterRequest, user: User = Depends(get_current_user)):
    drafts = cluster_photos_to_diary_drafts(
        photos=[p.model_dump() for p in body.photos],
        home_lat=body.home_lat,
        home_lng=body.home_lng,
        min_distance_from_home_km=body.min_distance_from_home_km,
        split_gap_hours=body.split_gap_hours,
    )
    return {"draft_count": len(drafts), "drafts": drafts}


@router.get("/diaries", summary="获取旅行日记列表（支持按公开或个人过滤）")
def list_diaries(mine_only: bool = Query(default=False), user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    stmt = select(TravelDiary)
    if mine_only:
        stmt = stmt.where(TravelDiary.user_id == user.id)
    else:
        stmt = stmt.where((TravelDiary.user_id == user.id) | (TravelDiary.is_public.is_(True)))
    rows = db.execute(stmt.order_by(desc(TravelDiary.created_at))).scalars().all()
    return {
        "items": [
            {
                "id": d.id,
                "user_id": d.user_id,
                "trip_id": d.trip_id,
                "title": d.title,
                "city_name": d.city_name,
                "content_markdown": d.content_markdown,
                "photos": json.loads(d.photos_json or "[]"),
                "theme_color": d.theme_color,
                "is_public": d.is_public,
                "created_at": d.created_at.isoformat(),
            }
            for d in rows
        ]
    }


@router.post("/diaries", status_code=status.HTTP_201_CREATED, summary="发布/保存旅行日记")
def create_diary(body: DiaryCreateRequest, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    diary = TravelDiary(
        id=new_id("dry"),
        user_id=user.id,
        trip_id=body.trip_id,
        title=body.title,
        city_name=body.city_name,
        content_markdown=body.content_markdown,
        photos_json=json.dumps(body.photos, ensure_ascii=False),
        theme_color=body.theme_color,
        is_public=body.is_public,
    )
    db.add(diary)
    db.commit()
    return {"id": diary.id, "title": diary.title, "city_name": diary.city_name}


# ---------- 4. SnapCollect 印章 / 抠图贴纸收藏 ----------
@router.get("/stamps", summary="获取个人印章/贴纸收藏（支持按国家、城市、集章册筛选）")
def list_stamps(
    country: Optional[str] = Query(default=None),
    city_name: Optional[str] = Query(default=None),
    album_name: Optional[str] = Query(default=None),
    user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
):
    stmt = select(StampCollect).where(StampCollect.user_id == user.id)
    if country:
        stmt = stmt.where(StampCollect.country == country)
    if city_name:
        stmt = stmt.where(StampCollect.city_name == city_name)
    if album_name:
        stmt = stmt.where(StampCollect.album_name == album_name)
    rows = db.execute(stmt.order_by(desc(StampCollect.created_at))).scalars().all()
    return {
        "total": len(rows),
        "items": [
            {
                "id": s.id,
                "album_name": s.album_name,
                "title": s.title,
                "image_url": s.image_url,
                "country": s.country,
                "city_name": s.city_name,
                "lat": s.lat,
                "lng": s.lng,
                "note": s.note,
                "created_at": s.created_at.isoformat(),
            }
            for s in rows
        ],
    }


@router.post("/stamps", status_code=status.HTTP_201_CREATED, summary="入库一枚旅途抠图贴纸/纪念印章")
def create_stamp(body: StampCreateRequest, user: User = Depends(get_current_user), db: Session = Depends(get_db)):
    stamp = StampCollect(
        id=new_id("stp"),
        user_id=user.id,
        album_name=body.album_name,
        title=body.title,
        image_url=body.image_url,
        country=body.country,
        city_name=body.city_name,
        lat=body.lat,
        lng=body.lng,
        note=body.note,
    )
    db.add(stamp)
    db.commit()
    return {"id": stamp.id, "title": stamp.title, "album_name": stamp.album_name}


# ---------- 5. 图片 / 媒体上传接口 ----------
@router.post("/uploads/image", summary="上传旅行照片/抠图PNG/小票图片，返回可访问 URL")
async def upload_image(file: UploadFile = File(...), user: User = Depends(get_current_user)):
    settings = get_settings()
    upload_root = Path(settings.upload_dir)
    upload_root.mkdir(parents=True, exist_ok=True)
    ext = Path(file.filename or "image.png").suffix.lower()
    if ext not in (".png", ".jpg", ".jpeg", ".webp", ".gif"):
        raise HTTPException(status_code=400, detail="仅支持 png / jpg / jpeg / webp / gif 图片格式")
    content = await file.read()
    if len(content) > 10 * 1024 * 1024:
        raise HTTPException(status_code=413, detail="图片大小不能超过 10MB")
    filename = f"{user.id}_{uuid.uuid4().hex[:10]}{ext}"
    dest = upload_root / filename
    dest.write_bytes(content)
    return {"filename": filename, "size_bytes": len(content), "url": f"/uploads/{filename}"}
