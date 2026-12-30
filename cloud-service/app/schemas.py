from datetime import datetime
from typing import List, Optional
from pydantic import BaseModel, Field


# ---------- Auth ----------
class RegisterRequest(BaseModel):
    email: str = Field(..., min_length=3, max_length=255)
    display_name: str = Field(..., min_length=1, max_length=120)
    password: str = Field(..., min_length=4, max_length=128)


class LoginRequest(BaseModel):
    email: str
    password: str


class GuestRequest(BaseModel):
    display_name: str = Field(default="Guest Player", max_length=120)


class UserResponse(BaseModel):
    id: str
    email: str
    display_name: str
    created_at: datetime


class TokenResponse(BaseModel):
    access_token: str
    token_type: str = "bearer"
    user: UserResponse


# ---------- Mazes CRUD ----------
class MazeBase(BaseModel):
    title: str = Field(..., min_length=1, max_length=120)
    difficulty: str = Field(default="MEDIUM", pattern="^(EASY|MEDIUM|HARD)$")
    grid_rows: int = Field(default=24, ge=8, le=64)
    grid_cols: int = Field(default=24, ge=8, le=64)
    grid: List[List[int]]
    start_r: int = Field(default=1, ge=0)
    start_c: int = Field(default=1, ge=0)
    goal_r: int = Field(default=22, ge=0)
    goal_c: int = Field(default=22, ge=0)
    latitude: Optional[float] = Field(default=None, ge=-90.0, le=90.0)
    longitude: Optional[float] = Field(default=None, ge=-180.0, le=180.0)
    weather_condition: str = "CLEAR"
    source_mode: str = "CLOUD"
    raw_bytes: int = 0
    forwarded_bytes: int = 0


class MazeCreateRequest(MazeBase):
    pass


class MazeUpdateRequest(BaseModel):
    title: Optional[str] = Field(default=None, min_length=1, max_length=120)
    difficulty: Optional[str] = Field(default=None, pattern="^(EASY|MEDIUM|HARD)$")
    grid: Optional[List[List[int]]] = None


class MazeResponse(BaseModel):
    id: str
    creator_id: str
    creator_name: str
    title: str
    difficulty: str
    grid_rows: int
    grid_cols: int
    grid: List[List[int]]
    start_r: int
    start_c: int
    goal_r: int
    goal_c: int
    latitude: Optional[float] = None
    longitude: Optional[float] = None
    distance_km: Optional[float] = None
    weather_condition: str
    source_mode: str
    raw_bytes: int
    forwarded_bytes: int
    created_at: datetime
    updated_at: datetime


# ---------- Runs & Ghosts ----------
class GhostFrame(BaseModel):
    t_ms: int
    x: float
    y: float


class MazeRunCreateRequest(BaseModel):
    duration_ms: int = Field(..., ge=100)
    collisions: int = Field(default=0, ge=0)
    weather_modifier: str = "CLEAR"
    ghost_frames: List[GhostFrame] = Field(default_factory=list)


class MazeRunResponse(BaseModel):
    id: str
    maze_id: str
    user_id: str
    player_name: str
    duration_ms: int
    collisions: int
    weather_modifier: str
    ghost_frames: List[GhostFrame]
    created_at: datetime


# ---------- CV Extraction & Edge Sync ----------
class ExtractionResponse(BaseModel):
    grid_rows: int
    grid_cols: int
    grid: List[List[int]]
    start_r: int
    start_c: int
    goal_r: int
    goal_c: int
    solvable: bool
    carved_path: bool
    deskewed: bool
    tier: str
    preprocessing_ms: float
    inference_ms: float
    total_server_ms: float
    raw_bytes: int
    forwarded_bytes: int
    wall_ratio: float


class EdgeSyncPayload(BaseModel):
    edge_node_id: str
    title: str = "Edge-Scanned Maze"
    grid_rows: int = 24
    grid_cols: int = 24
    grid: List[List[int]]
    start_r: int = 1
    start_c: int = 1
    goal_r: int = 22
    goal_c: int = 22
    latitude: Optional[float] = None
    longitude: Optional[float] = None
    raw_bytes: int = 0
    forwarded_bytes: int = 0
    inference_ms: float = 0.0
    persist_as_maze: bool = False


class EdgeSyncResponse(BaseModel):
    status: str
    edge_node_id: str
    maze_id: Optional[str] = None
    raw_bytes: int
    forwarded_bytes: int
    bandwidth_reduction_pct: float


# ---------- Weather ----------
class WeatherResponse(BaseModel):
    condition: str  # CLEAR | RAIN | WIND | SNOW | NIGHT
    description: str
    temperature_c: float
    wind_speed_ms: float
    friction: float
    wind_ax: float
    wind_ay: float
    spotlight_radius: float  # <= 0 means full daylight visibility
    source: str  # openweather | simulated
