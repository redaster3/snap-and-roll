"""Snap & Roll — Tier 2 Edge Node (Fast OpenCV + Privacy Pre-Filter + SQLite Sync Buffer)."""

import asyncio
import json
import os
from contextlib import asynccontextmanager

from fastapi import BackgroundTasks, FastAPI, File, Form, HTTPException, UploadFile
from fastapi.middleware.cors import CORSMiddleware

from .cache_sync import (
    EDGE_NODE_ID,
    enqueue_compact_result,
    flush_pending_sync,
    get_cache_stats,
    init_cache,
)
from .cv_light import extract_maze_light

SYNC_INTERVAL_SECONDS = int(os.getenv("SYNC_INTERVAL_SECONDS", "5"))
_sync_task: asyncio.Task | None = None


async def _background_sync_loop() -> None:
    while True:
        try:
            await flush_pending_sync(batch_size=20)
        except Exception:
            pass
        await asyncio.sleep(SYNC_INTERVAL_SECONDS)


@asynccontextmanager
async def lifespan(app: FastAPI):
    global _sync_task
    init_cache()
    _sync_task = asyncio.create_task(_background_sync_loop())
    try:
        yield
    finally:
        if _sync_task:
            _sync_task.cancel()


app = FastAPI(
    title="Snap & Roll — Tier 2 Edge Node",
    version="1.0.0",
    description="Low-latency local CV inference, privacy metadata stripping, and compact Edge->Cloud sync",
    lifespan=lifespan,
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)


@app.get("/health")
def health():
    stats = get_cache_stats()
    return {
        "status": "ok",
        "tier": "EDGE",
        "service": "snap-and-roll-edge",
        **stats,
    }


@app.get("/api/v1/edge/stats")
def edge_stats():
    return get_cache_stats()


@app.post("/api/v1/edge/flush")
async def manual_flush():
    return await flush_pending_sync(batch_size=50)


@app.post("/api/v1/edge/extract-maze")
async def edge_extract_maze(
    background_tasks: BackgroundTasks,
    file: UploadFile = File(...),
    grid_size: int = Form(default=24),
    forward_to_cloud: bool = Form(default=True),
    persist_as_maze: bool = Form(default=False),
    title: str = Form(default="Edge-Scanned Maze"),
    latitude: float | None = Form(default=None),
    longitude: float | None = Form(default=None),
):
    raw_bytes = await file.read()
    if not raw_bytes:
        raise HTTPException(status_code=400, detail="Empty image upload")

    try:
        result = extract_maze_light(raw_bytes, grid_size=max(12, min(48, grid_size)))
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc

    # Build compact anonymized JSON payload (no raw image, no EXIF metadata!)
    compact_payload = {
        "edge_node_id": EDGE_NODE_ID,
        "title": title,
        "grid_rows": result["grid_rows"],
        "grid_cols": result["grid_cols"],
        "grid": result["grid"],
        "start_r": result["start_r"],
        "start_c": result["start_c"],
        "goal_r": result["goal_r"],
        "goal_c": result["goal_c"],
        "latitude": latitude,
        "longitude": longitude,
        "raw_bytes": len(raw_bytes),
        "inference_ms": result["inference_ms"],
        "persist_as_maze": persist_as_maze,
    }
    compact_bytes = len(json.dumps(compact_payload, separators=(",", ":")).encode("utf-8"))
    compact_payload["forwarded_bytes"] = compact_bytes

    if forward_to_cloud:
        enqueue_compact_result(compact_payload, len(raw_bytes))
        background_tasks.add_task(flush_pending_sync, 5)

    return {
        **result,
        "raw_bytes": len(raw_bytes),
        "forwarded_bytes": compact_bytes,
    }
