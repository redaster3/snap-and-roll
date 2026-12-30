from datetime import datetime, timezone
from sqlalchemy import (
    Column,
    DateTime,
    Float,
    ForeignKey,
    Integer,
    String,
    Text,
)
from sqlalchemy.orm import relationship
from .database import Base


def _utcnow() -> datetime:
    return datetime.now(timezone.utc)


class User(Base):
    __tablename__ = "users"

    id = Column(String(64), primary_key=True, index=True)
    email = Column(String(255), unique=True, index=True, nullable=False)
    display_name = Column(String(120), nullable=False)
    password_hash = Column(String(255), nullable=False)
    firebase_uid = Column(String(128), nullable=True, index=True)
    created_at = Column(DateTime(timezone=True), default=_utcnow, nullable=False)

    mazes = relationship("Maze", back_populates="creator")
    runs = relationship("MazeRun", back_populates="user")


class Maze(Base):
    __tablename__ = "mazes"

    id = Column(String(64), primary_key=True, index=True)
    creator_id = Column(String(64), ForeignKey("users.id"), nullable=False, index=True)
    title = Column(String(120), nullable=False)
    difficulty = Column(String(24), nullable=False, default="MEDIUM")
    grid_rows = Column(Integer, nullable=False, default=24)
    grid_cols = Column(Integer, nullable=False, default=24)
    grid_json = Column(Text, nullable=False)  # 2D JSON array of 0 (open) / 1 (wall)
    start_r = Column(Integer, nullable=False, default=1)
    start_c = Column(Integer, nullable=False, default=1)
    goal_r = Column(Integer, nullable=False, default=22)
    goal_c = Column(Integer, nullable=False, default=22)
    latitude = Column(Float, nullable=True)
    longitude = Column(Float, nullable=True)
    weather_condition = Column(String(32), nullable=False, default="CLEAR")
    source_mode = Column(String(32), nullable=False, default="CLOUD")  # EDGE | CLOUD | SEED
    raw_bytes = Column(Integer, nullable=False, default=0)
    forwarded_bytes = Column(Integer, nullable=False, default=0)
    created_at = Column(DateTime(timezone=True), default=_utcnow, nullable=False)
    updated_at = Column(DateTime(timezone=True), default=_utcnow, onupdate=_utcnow, nullable=False)

    creator = relationship("User", back_populates="mazes")
    runs = relationship("MazeRun", back_populates="maze", cascade="all, delete-orphan")


class MazeRun(Base):
    __tablename__ = "maze_runs"

    id = Column(String(64), primary_key=True, index=True)
    maze_id = Column(String(64), ForeignKey("mazes.id", ondelete="CASCADE"), nullable=False, index=True)
    user_id = Column(String(64), ForeignKey("users.id"), nullable=False, index=True)
    player_name = Column(String(120), nullable=False)
    duration_ms = Column(Integer, nullable=False)
    collisions = Column(Integer, nullable=False, default=0)
    weather_modifier = Column(String(32), nullable=False, default="CLEAR")
    ghost_frames_json = Column(Text, nullable=False, default="[]")
    created_at = Column(DateTime(timezone=True), default=_utcnow, nullable=False)

    maze = relationship("Maze", back_populates="runs")
    user = relationship("User", back_populates="runs")
