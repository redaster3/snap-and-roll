"""Real-time WebSocket multiplayer race room hub."""

import json
from typing import Dict
from fastapi import WebSocket


class RoomManager:
    def __init__(self) -> None:
        # room_id -> { player_id: WebSocket }
        self.rooms: Dict[str, Dict[str, WebSocket]] = {}

    async def connect(self, room_id: str, player_id: str, websocket: WebSocket) -> None:
        await websocket.accept()
        self.rooms.setdefault(room_id, {})[player_id] = websocket
        await self.broadcast(
            room_id,
            {"type": "player_joined", "player_id": player_id, "count": len(self.rooms[room_id])},
            exclude=None,
        )

    def disconnect(self, room_id: str, player_id: str) -> None:
        room = self.rooms.get(room_id)
        if not room:
            return
        room.pop(player_id, None)
        if not room:
            self.rooms.pop(room_id, None)

    async def broadcast(self, room_id: str, message: dict, exclude: str | None = None) -> None:
        room = self.rooms.get(room_id, {})
        payload = json.dumps(message)
        stale = []
        for pid, ws in list(room.items()):
            if exclude is not None and pid == exclude:
                continue
            try:
                await ws.send_text(payload)
            except Exception:
                stale.append(pid)
        for pid in stale:
            room.pop(pid, None)
        if room_id in self.rooms and not self.rooms[room_id]:
            self.rooms.pop(room_id, None)

    def room_count(self, room_id: str) -> int:
        return len(self.rooms.get(room_id, {}))


room_manager = RoomManager()
