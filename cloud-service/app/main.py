"""Snap & Roll — Tier 3 Cloud Service (FastAPI + PostgreSQL + Heavy OpenCV + WebSocket Hub)."""

import json
import math
import uuid
from contextlib import asynccontextmanager
from typing import List, Optional

from fastapi import Depends, FastAPI, File, Form, HTTPException, Query, UploadFile, WebSocket, WebSocketDisconnect, status
from fastapi.middleware.cors import CORSMiddleware
from sqlalchemy.orm import Session

from .auth import (
    create_access_token,
    create_guest_user,
    get_current_user,
    get_optional_user,
    hash_password,
    verify_password,
)
from .cv_heavy import extract_maze_heavy
from .database import Base, SessionLocal, engine, get_db
from .models import Maze, MazeRun, User
from .multiplayer import room_manager
from .schemas import (
    EdgeSyncPayload,
    EdgeSyncResponse,
    ExtractionResponse,
    GhostFrame,
    GuestRequest,
    LoginRequest,
    MazeCreateRequest,
    MazeResponse,
    MazeRunCreateRequest,
    MazeRunResponse,
    MazeUpdateRequest,
    RegisterRequest,
    TokenResponse,
    UserResponse,
    WeatherResponse,
)
from .weather import fetch_weather_modifiers


def _haversine_km(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    r = 6371.0
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dp = math.radians(lat2 - lat1)
    dl = math.radians(lon2 - lon1)
    a = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return r * 2 * math.atan2(math.sqrt(a), math.sqrt(1 - a))


def _serialize_maze(maze: Maze, distance_km: Optional[float] = None) -> MazeResponse:
    return MazeResponse(
        id=maze.id,
        creator_id=maze.creator_id,
        creator_name=maze.creator.display_name if maze.creator else "Unknown",
        title=maze.title,
        difficulty=maze.difficulty,
        grid_rows=maze.grid_rows,
        grid_cols=maze.grid_cols,
        grid=json.loads(maze.grid_json),
        start_r=maze.start_r,
        start_c=maze.start_c,
        goal_r=maze.goal_r,
        goal_c=maze.goal_c,
        latitude=maze.latitude,
        longitude=maze.longitude,
        distance_km=round(distance_km, 2) if distance_km is not None else None,
        weather_condition=maze.weather_condition,
        source_mode=maze.source_mode,
        raw_bytes=maze.raw_bytes,
        forwarded_bytes=maze.forwarded_bytes,
        created_at=maze.created_at,
        updated_at=maze.updated_at,
    )


def _starter_grid(pattern: str) -> List[List[int]]:
    n = 24
    g = [[0 for _ in range(n)] for _ in range(n)]
    for i in range(n):
        g[0][i] = 1
        g[n - 1][i] = 1
        g[i][0] = 1
        g[i][n - 1] = 1

    if pattern == "classic":
        for c in range(1, 19):
            g[4][c] = 1
        for c in range(5, 23):
            g[8][c] = 1
        for c in range(1, 18):
            g[12][c] = 1
        for c in range(6, 23):
            g[16][c] = 1
        for c in range(1, 19):
            g[20][c] = 1
    elif pattern == "spiral":
        for r in range(3, 21):
            g[r][4] = 1
        g[18][4] = 0
        for c in range(4, 20):
            g[3][c] = 1
        g[3][6] = 0
        for r in range(6, 20):
            g[r][19] = 1
        g[18][19] = 0
        for c in range(8, 19):
            g[19][c] = 1
        g[19][14] = 0
        for r in range(8, 16):
            g[r][10] = 1
        for c in range(10, 16):
            g[8][c] = 1
    else:  # pillars
        for r in (4, 8, 12, 16, 20):
            for c in (4, 8, 12, 16, 20):
                g[r][c] = 1
                if c + 1 < n - 1:
                    g[r][c + 1] = 1
                if r + 1 < n - 1 and (r + c) % 8 == 0:
                    g[r + 1][c] = 1
    g[1][1] = 0
    g[n - 2][n - 2] = 0
    return g


def _seed_database() -> None:
    db = SessionLocal()
    try:
        seed_user = db.query(User).filter(User.id == "seed-system").first()
        if not seed_user:
            seed_user = User(
                id="seed-system",
                email="campus@snaproll.local",
                display_name="Snap & Roll Lab",
                password_hash=hash_password(uuid.uuid4().hex),
            )
            db.add(seed_user)
            db.commit()

        if db.query(Maze).count() > 0:
            return

        starters = [
            ("seed-maze-classic", "Campus Quad Run", "EASY", "classic", 45.4781, 9.2275, "CLEAR"),
            ("seed-maze-spiral", "Engineering Spiral", "MEDIUM", "spiral", 45.4795, 9.2312, "RAIN"),
            ("seed-maze-pillars", "Clocktower Pillars", "HARD", "pillars", 45.4760, 9.2248, "WIND"),
        ]
        for mid, title, diff, pat, lat, lon, weather in starters:
            db.add(
                Maze(
                    id=mid,
                    creator_id=seed_user.id,
                    title=title,
                    difficulty=diff,
                    grid_rows=24,
                    grid_cols=24,
                    grid_json=json.dumps(_starter_grid(pat)),
                    start_r=1,
                    start_c=1,
                    goal_r=22,
                    goal_c=22,
                    latitude=lat,
                    longitude=lon,
                    weather_condition=weather,
                    source_mode="SEED",
                )
            )
        db.commit()
    finally:
        db.close()


@asynccontextmanager
async def lifespan(app: FastAPI):
    Base.metadata.create_all(bind=engine)
    _seed_database()
    yield


app = FastAPI(
    title="Snap & Roll — Tier 3 Cloud Service",
    version="1.0.0",
    description="CRUD API, Auth, OpenWeather Integration, Heavy OpenCV Extraction & Multiplayer WebSocket Hub",
    lifespan=lifespan,
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

_edge_sync_log: List[dict] = []


@app.get("/health")
def health():
    return {
        "status": "ok",
        "tier": "CLOUD",
        "service": "snap-and-roll-cloud",
        "edge_sync_events": len(_edge_sync_log),
    }


# ---------- Auth ----------
@app.post("/api/v1/auth/register", response_model=TokenResponse, status_code=status.HTTP_201_CREATED)
def register(payload: RegisterRequest, db: Session = Depends(get_db)):
    existing = db.query(User).filter(User.email == payload.email.lower().strip()).first()
    if existing:
        raise HTTPException(status_code=409, detail="Email is already registered")
    user = User(
        id=f"usr-{uuid.uuid4().hex[:12]}",
        email=payload.email.lower().strip(),
        display_name=payload.display_name.strip(),
        password_hash=hash_password(payload.password),
    )
    db.add(user)
    db.commit()
    db.refresh(user)
    token = create_access_token(user.id, user.email)
    return TokenResponse(
        access_token=token,
        user=UserResponse(id=user.id, email=user.email, display_name=user.display_name, created_at=user.created_at),
    )


@app.post("/api/v1/auth/login", response_model=TokenResponse)
def login(payload: LoginRequest, db: Session = Depends(get_db)):
    user = db.query(User).filter(User.email == payload.email.lower().strip()).first()
    if not user or not verify_password(payload.password, user.password_hash):
        raise HTTPException(status_code=401, detail="Invalid email or password")
    token = create_access_token(user.id, user.email)
    return TokenResponse(
        access_token=token,
        user=UserResponse(id=user.id, email=user.email, display_name=user.display_name, created_at=user.created_at),
    )


@app.post("/api/v1/auth/guest", response_model=TokenResponse)
def guest_login(payload: GuestRequest, db: Session = Depends(get_db)):
    user = create_guest_user(db, payload.display_name)
    token = create_access_token(user.id, user.email)
    return TokenResponse(
        access_token=token,
        user=UserResponse(id=user.id, email=user.email, display_name=user.display_name, created_at=user.created_at),
    )


@app.get("/api/v1/auth/me", response_model=UserResponse)
def me(user: User = Depends(get_current_user)):
    return UserResponse(id=user.id, email=user.email, display_name=user.display_name, created_at=user.created_at)


# ---------- Mazes CRUD ----------
@app.post("/api/v1/mazes", response_model=MazeResponse, status_code=status.HTTP_201_CREATED)
def create_maze(
    payload: MazeCreateRequest,
    db: Session = Depends(get_db),
    user: User = Depends(get_current_user),
):
    maze = Maze(
        id=f"maze-{uuid.uuid4().hex[:12]}",
        creator_id=user.id,
        title=payload.title.strip(),
        difficulty=payload.difficulty,
        grid_rows=payload.grid_rows,
        grid_cols=payload.grid_cols,
        grid_json=json.dumps(payload.grid),
        start_r=payload.start_r,
        start_c=payload.start_c,
        goal_r=payload.goal_r,
        goal_c=payload.goal_c,
        latitude=payload.latitude,
        longitude=payload.longitude,
        weather_condition=payload.weather_condition,
        source_mode=payload.source_mode,
        raw_bytes=payload.raw_bytes,
        forwarded_bytes=payload.forwarded_bytes,
    )
    db.add(maze)
    db.commit()
    db.refresh(maze)
    return _serialize_maze(maze)


@app.get("/api/v1/mazes", response_model=List[MazeResponse])
def list_mazes(
    limit: int = Query(default=50, ge=1, le=200),
    difficulty: Optional[str] = Query(default=None),
    db: Session = Depends(get_db),
):
    query = db.query(Maze)
    if difficulty:
        query = query.filter(Maze.difficulty == difficulty.upper())
    mazes = query.order_by(Maze.created_at.desc()).limit(limit).all()
    return [_serialize_maze(m) for m in mazes]


@app.get("/api/v1/mazes/nearby", response_model=List[MazeResponse])
def nearby_mazes(
    lat: float = Query(..., ge=-90.0, le=90.0),
    lon: float = Query(..., ge=-180.0, le=180.0),
    radius_km: float = Query(default=25.0, ge=0.1, le=20000.0),
    db: Session = Depends(get_db),
):
    mazes = db.query(Maze).all()
    results = []
    for m in mazes:
        if m.latitude is not None and m.longitude is not None:
            dist = _haversine_km(lat, lon, m.latitude, m.longitude)
            if dist <= radius_km:
                results.append((dist, m))
        else:
            results.append((9999.0, m))
    results.sort(key=lambda pair: pair[0])
    return [_serialize_maze(m, None if d >= 9999.0 else d) for d, m in results]


@app.get("/api/v1/mazes/{maze_id}", response_model=MazeResponse)
def get_maze(maze_id: str, db: Session = Depends(get_db)):
    maze = db.query(Maze).filter(Maze.id == maze_id).first()
    if not maze:
        raise HTTPException(status_code=404, detail="Maze not found")
    return _serialize_maze(maze)


@app.put("/api/v1/mazes/{maze_id}", response_model=MazeResponse)
def update_maze(
    maze_id: str,
    payload: MazeUpdateRequest,
    db: Session = Depends(get_db),
    user: User = Depends(get_current_user),
):
    maze = db.query(Maze).filter(Maze.id == maze_id).first()
    if not maze:
        raise HTTPException(status_code=404, detail="Maze not found")
    if maze.creator_id != user.id:
        raise HTTPException(status_code=403, detail="Only the maze creator can update this maze")

    if payload.title is not None:
        maze.title = payload.title.strip()
    if payload.difficulty is not None:
        maze.difficulty = payload.difficulty
    if payload.grid is not None:
        maze.grid_json = json.dumps(payload.grid)
        maze.grid_rows = len(payload.grid)
        maze.grid_cols = len(payload.grid[0]) if payload.grid else 0

    db.commit()
    db.refresh(maze)
    return _serialize_maze(maze)


@app.delete("/api/v1/mazes/{maze_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_maze(
    maze_id: str,
    db: Session = Depends(get_db),
    user: User = Depends(get_current_user),
):
    maze = db.query(Maze).filter(Maze.id == maze_id).first()
    if not maze:
        raise HTTPException(status_code=404, detail="Maze not found")
    if maze.creator_id != user.id:
        raise HTTPException(status_code=403, detail="Only the maze creator can delete this maze")
    db.delete(maze)
    db.commit()
    return None


# ---------- Runs & Leaderboards ----------
@app.post("/api/v1/mazes/{maze_id}/runs", response_model=MazeRunResponse, status_code=status.HTTP_201_CREATED)
def submit_run(
    maze_id: str,
    payload: MazeRunCreateRequest,
    db: Session = Depends(get_db),
    user: Optional[User] = Depends(get_optional_user),
):
    maze = db.query(Maze).filter(Maze.id == maze_id).first()
    if not maze:
        raise HTTPException(status_code=404, detail="Maze not found")

    if user is None:
        user = db.query(User).filter(User.id == "seed-system").first()

    run = MazeRun(
        id=f"run-{uuid.uuid4().hex[:12]}",
        maze_id=maze_id,
        user_id=user.id,
        player_name=user.display_name if user.id != "seed-system" else "Guest Player",
        duration_ms=payload.duration_ms,
        collisions=payload.collisions,
        weather_modifier=payload.weather_modifier,
        ghost_frames_json=json.dumps([f.model_dump() for f in payload.ghost_frames[:300]]),
    )
    db.add(run)
    db.commit()
    db.refresh(run)
    return MazeRunResponse(
        id=run.id,
        maze_id=run.maze_id,
        user_id=run.user_id,
        player_name=run.player_name,
        duration_ms=run.duration_ms,
        collisions=run.collisions,
        weather_modifier=run.weather_modifier,
        ghost_frames=[GhostFrame(**f) for f in json.loads(run.ghost_frames_json)],
        created_at=run.created_at,
    )


@app.get("/api/v1/mazes/{maze_id}/runs", response_model=List[MazeRunResponse])
def leaderboard(maze_id: str, limit: int = Query(default=20, ge=1, le=100), db: Session = Depends(get_db)):
    runs = (
        db.query(MazeRun)
        .filter(MazeRun.maze_id == maze_id)
        .order_by(MazeRun.duration_ms.asc())
        .limit(limit)
        .all()
    )
    return [
        MazeRunResponse(
            id=r.id,
            maze_id=r.maze_id,
            user_id=r.user_id,
            player_name=r.player_name,
            duration_ms=r.duration_ms,
            collisions=r.collisions,
            weather_modifier=r.weather_modifier,
            ghost_frames=[GhostFrame(**f) for f in json.loads(r.ghost_frames_json)],
            created_at=r.created_at,
        )
        for r in runs
    ]


# ---------- Heavy Cloud CV Extraction ----------
@app.post("/api/v1/cloud/extract-maze", response_model=ExtractionResponse)
async def cloud_extract_maze(
    file: UploadFile = File(...),
    grid_size: int = Form(default=24),
):
    raw_bytes = await file.read()
    if not raw_bytes:
        raise HTTPException(status_code=400, detail="Empty image upload")
    try:
        result = extract_maze_heavy(raw_bytes, grid_size=max(12, min(48, grid_size)))
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc

    return ExtractionResponse(
        **result,
        raw_bytes=len(raw_bytes),
        forwarded_bytes=len(raw_bytes),  # 2-Tier Cloud-Only sends full raw image across WAN
    )


# ---------- Tier 2 Edge -> Tier 3 Cloud Vertical Aggregation ----------
@app.post("/api/v1/cloud/edge-sync", response_model=EdgeSyncResponse)
def edge_sync(payload: EdgeSyncPayload, db: Session = Depends(get_db)):
    compact_bytes = payload.forwarded_bytes or len(json.dumps(payload.grid).encode("utf-8"))
    raw_bytes = max(payload.raw_bytes, compact_bytes)
    reduction_pct = round((1.0 - (compact_bytes / float(raw_bytes))) * 100.0, 2) if raw_bytes > 0 else 0.0

    created_maze_id: Optional[str] = None
    if payload.persist_as_maze:
        seed_user = db.query(User).filter(User.id == "seed-system").first()
        if seed_user:
            maze = Maze(
                id=f"edge-{uuid.uuid4().hex[:10]}",
                creator_id=seed_user.id,
                title=payload.title,
                difficulty="MEDIUM",
                grid_rows=payload.grid_rows,
                grid_cols=payload.grid_cols,
                grid_json=json.dumps(payload.grid),
                start_r=payload.start_r,
                start_c=payload.start_c,
                goal_r=payload.goal_r,
                goal_c=payload.goal_c,
                latitude=payload.latitude,
                longitude=payload.longitude,
                weather_condition="CLEAR",
                source_mode="EDGE",
                raw_bytes=raw_bytes,
                forwarded_bytes=compact_bytes,
            )
            db.add(maze)
            db.commit()
            created_maze_id = maze.id

    _edge_sync_log.append(
        {
            "edge_node_id": payload.edge_node_id,
            "raw_bytes": raw_bytes,
            "forwarded_bytes": compact_bytes,
            "inference_ms": payload.inference_ms,
            "reduction_pct": reduction_pct,
        }
    )
    if len(_edge_sync_log) > 500:
        del _edge_sync_log[:-500]

    return EdgeSyncResponse(
        status="synced",
        edge_node_id=payload.edge_node_id,
        maze_id=created_maze_id,
        raw_bytes=raw_bytes,
        forwarded_bytes=compact_bytes,
        bandwidth_reduction_pct=reduction_pct,
    )


@app.get("/api/v1/cloud/edge-sync/summary")
def edge_sync_summary():
    if not _edge_sync_log:
        return {"events": 0, "total_raw_bytes": 0, "total_forwarded_bytes": 0, "avg_reduction_pct": 0.0}
    total_raw = sum(e["raw_bytes"] for e in _edge_sync_log)
    total_fwd = sum(e["forwarded_bytes"] for e in _edge_sync_log)
    pct = round((1.0 - (total_fwd / float(max(total_raw, 1)))) * 100.0, 2)
    return {
        "events": len(_edge_sync_log),
        "total_raw_bytes": total_raw,
        "total_forwarded_bytes": total_fwd,
        "avg_reduction_pct": pct,
    }


# ---------- External Weather API ----------
@app.get("/api/v1/weather", response_model=WeatherResponse)
async def get_weather(
    lat: float = Query(default=45.4781, ge=-90.0, le=90.0),
    lon: float = Query(default=9.2275, ge=-180.0, le=180.0),
):
    data = await fetch_weather_modifiers(lat, lon)
    return WeatherResponse(**data)


# ---------- Real-time Multiplayer WebSocket ----------
@app.websocket("/ws/rooms/{maze_id}")
async def websocket_room(
    websocket: WebSocket,
    maze_id: str,
    player_id: str = Query(default="anon"),
    display_name: str = Query(default="Racer"),
):
    await room_manager.connect(maze_id, player_id, websocket)
    try:
        while True:
            raw = await websocket.receive_text()
            try:
                data = json.loads(raw)
            except json.JSONDecodeError:
                continue
            data["player_id"] = player_id
            data["display_name"] = display_name
            await room_manager.broadcast(maze_id, data, exclude=player_id)
    except WebSocketDisconnect:
        room_manager.disconnect(maze_id, player_id)
        await room_manager.broadcast(
            maze_id,
            {"type": "player_left", "player_id": player_id, "count": room_manager.room_count(maze_id)},
        )
