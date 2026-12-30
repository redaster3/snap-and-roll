"""Local SQLite store-and-forward buffer for Edge -> Cloud vertical aggregation."""

import json
import os
import sqlite3
import time
from typing import Dict, List

import httpx

EDGE_CACHE_DB = os.getenv("EDGE_CACHE_DB", "./edge_cache.db")
CLOUD_SERVICE_URL = os.getenv("CLOUD_SERVICE_URL", "http://localhost:8000").rstrip("/")
EDGE_NODE_ID = os.getenv("EDGE_NODE_ID", "edge-lab-pc-01")


def _connect() -> sqlite3.Connection:
    db_dir = os.path.dirname(EDGE_CACHE_DB)
    if db_dir:
        os.makedirs(db_dir, exist_ok=True)
    conn = sqlite3.connect(EDGE_CACHE_DB, check_same_thread=False)
    conn.row_factory = sqlite3.Row
    return conn


def init_cache() -> None:
    conn = _connect()
    try:
        conn.execute(
            """
            CREATE TABLE IF NOT EXISTS pending_sync (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                payload_json TEXT NOT NULL,
                raw_bytes INTEGER NOT NULL,
                forwarded_bytes INTEGER NOT NULL,
                synced INTEGER NOT NULL DEFAULT 0,
                created_at REAL NOT NULL
            )
            """
        )
        conn.commit()
    finally:
        conn.close()


def enqueue_compact_result(payload: Dict, raw_bytes: int) -> int:
    encoded = json.dumps(payload, separators=(",", ":")).encode("utf-8")
    forwarded_bytes = len(encoded)
    conn = _connect()
    try:
        conn.execute(
            """
            INSERT INTO pending_sync (payload_json, raw_bytes, forwarded_bytes, synced, created_at)
            VALUES (?, ?, ?, 0, ?)
            """,
            (encoded.decode("utf-8"), raw_bytes, forwarded_bytes, time.time()),
        )
        conn.commit()
    finally:
        conn.close()
    return forwarded_bytes


async def flush_pending_sync(batch_size: int = 10) -> Dict:
    conn = _connect()
    try:
        rows: List[sqlite3.Row] = conn.execute(
            "SELECT id, payload_json FROM pending_sync WHERE synced = 0 ORDER BY id ASC LIMIT ?",
            (batch_size,),
        ).fetchall()
    finally:
        conn.close()

    if not rows:
        return {"flushed": 0, "failed": 0}

    flushed_ids: List[int] = []
    failed = 0
    url = f"{CLOUD_SERVICE_URL}/api/v1/cloud/edge-sync"
    async with httpx.AsyncClient(timeout=3.0) as client:
        for row in rows:
            try:
                body = json.loads(row["payload_json"])
                resp = await client.post(url, json=body)
                if resp.status_code < 300:
                    flushed_ids.append(row["id"])
                else:
                    failed += 1
            except Exception:
                failed += 1
                break  # Cloud unreachable; keep queued in SQLite for resilience

    if flushed_ids:
        conn = _connect()
        try:
            placeholders = ",".join("?" for _ in flushed_ids)
            conn.execute(f"UPDATE pending_sync SET synced = 1 WHERE id IN ({placeholders})", flushed_ids)
            conn.commit()
        finally:
            conn.close()

    return {"flushed": len(flushed_ids), "failed": failed}


def get_cache_stats() -> Dict:
    conn = _connect()
    try:
        row = conn.execute(
            """
            SELECT
                COUNT(*) AS total_frames,
                COALESCE(SUM(CASE WHEN synced = 0 THEN 1 ELSE 0 END), 0) AS pending_frames,
                COALESCE(SUM(CASE WHEN synced = 1 THEN 1 ELSE 0 END), 0) AS synced_frames,
                COALESCE(SUM(raw_bytes), 0) AS total_raw_bytes,
                COALESCE(SUM(forwarded_bytes), 0) AS total_forwarded_bytes
            FROM pending_sync
            """
        ).fetchone()
    finally:
        conn.close()

    raw_b = int(row["total_raw_bytes"])
    fwd_b = int(row["total_forwarded_bytes"])
    savings_pct = round((1.0 - (fwd_b / float(raw_b))) * 100.0, 2) if raw_b > 0 else 0.0
    return {
        "edge_node_id": EDGE_NODE_ID,
        "cloud_service_url": CLOUD_SERVICE_URL,
        "total_frames_processed": int(row["total_frames"]),
        "pending_sync_frames": int(row["pending_frames"]),
        "synced_frames": int(row["synced_frames"]),
        "total_raw_bytes": raw_b,
        "total_forwarded_bytes": fwd_b,
        "bandwidth_reduction_pct": savings_pct,
    }
