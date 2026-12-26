from __future__ import annotations

from dataclasses import dataclass, field
from datetime import datetime, timezone
from typing import Any

from fastapi import WebSocket


@dataclass
class RoomConnection:
    websocket: WebSocket
    user_id: str
    nickname: str
    avatar_emoji: str
    viewing_day: int = 1
    connected_at: str = field(default_factory=lambda: datetime.now(timezone.utc).isoformat())


class TripRoomManager:
    """多人协同行程房 WebSocket 连接管理器：维护在线成员状态并向房间内广播实时事件"""

    def __init__(self) -> None:
        self._rooms: dict[str, list[RoomConnection]] = {}

    async def connect(self, trip_id: str, conn: RoomConnection) -> None:
        await conn.websocket.accept()
        self._rooms.setdefault(trip_id, []).append(conn)
        await self.broadcast(
            trip_id,
            {
                "type": "MEMBER_PRESENCE",
                "trip_id": trip_id,
                "online_members": self.list_online(trip_id),
            },
        )

    async def disconnect(self, trip_id: str, websocket: WebSocket) -> None:
        conns = self._rooms.get(trip_id, [])
        self._rooms[trip_id] = [c for c in conns if c.websocket is not websocket]
        if not self._rooms[trip_id]:
            self._rooms.pop(trip_id, None)
            return
        await self.broadcast(
            trip_id,
            {
                "type": "MEMBER_PRESENCE",
                "trip_id": trip_id,
                "online_members": self.list_online(trip_id),
            },
        )

    async def update_presence(self, trip_id: str, websocket: WebSocket, viewing_day: int) -> None:
        for c in self._rooms.get(trip_id, []):
            if c.websocket is websocket:
                c.viewing_day = viewing_day
                break
        await self.broadcast(
            trip_id,
            {
                "type": "MEMBER_PRESENCE",
                "trip_id": trip_id,
                "online_members": self.list_online(trip_id),
            },
        )

    def list_online(self, trip_id: str) -> list[dict[str, Any]]:
        seen: dict[str, dict[str, Any]] = {}
        for c in self._rooms.get(trip_id, []):
            seen[c.user_id] = {
                "user_id": c.user_id,
                "nickname": c.nickname,
                "avatar_emoji": c.avatar_emoji,
                "viewing_day": c.viewing_day,
            }
        return list(seen.values())

    async def broadcast(self, trip_id: str, payload: dict[str, Any]) -> None:
        conns = list(self._rooms.get(trip_id, []))
        dead: list[WebSocket] = []
        for c in conns:
            try:
                await c.websocket.send_json(payload)
            except Exception:
                dead.append(c.websocket)
        if dead:
            self._rooms[trip_id] = [c for c in self._rooms.get(trip_id, []) if c.websocket not in dead]


room_manager = TripRoomManager()
