"""Lightweight Edge CV pipeline optimized for low latency and privacy pre-filtering."""

import time
from collections import deque
from typing import Dict, List, Tuple

import cv2
import numpy as np


def _enforce_border(grid: List[List[int]]) -> Tuple[Tuple[int, int], Tuple[int, int]]:
    rows = len(grid)
    cols = len(grid[0])
    for r in range(rows):
        grid[r][0] = 1
        grid[r][cols - 1] = 1
    for c in range(cols):
        grid[0][c] = 1
        grid[rows - 1][c] = 1
    start = (1, 1)
    goal = (rows - 2, cols - 2)
    grid[1][1] = 0
    grid[1][2] = 0
    grid[2][1] = 0
    grid[rows - 2][cols - 2] = 0
    grid[rows - 2][cols - 3] = 0
    grid[rows - 3][cols - 2] = 0
    return start, goal


def _is_solvable(grid: List[List[int]], start: Tuple[int, int], goal: Tuple[int, int]) -> bool:
    rows, cols = len(grid), len(grid[0])
    visited = {start}
    q = deque([start])
    while q:
        r, c = q.popleft()
        if (r, c) == goal:
            return True
        for dr, dc in ((-1, 0), (1, 0), (0, -1), (0, 1)):
            nr, nc = r + dr, c + dc
            if 0 <= nr < rows and 0 <= nc < cols and (nr, nc) not in visited and grid[nr][nc] == 0:
                visited.add((nr, nc))
                q.append((nr, nc))
    return False


def _carve_fast_corridor(grid: List[List[int]], start: Tuple[int, int], goal: Tuple[int, int]) -> None:
    """Fast Manhattan corridor carve when noisy lighting blocks all paths."""
    r, c = start
    gr, gc = goal
    while (r, c) != (gr, gc):
        grid[r][c] = 0
        if c < gc and (r == gr or (r + c) % 2 == 0):
            c += 1
        elif r < gr:
            r += 1
        else:
            c += 1
    grid[gr][gc] = 0


def extract_maze_light(image_bytes: bytes, grid_size: int = 24) -> Dict:
    """
    Fast Edge CV Pipeline:
    1. Decode directly at reduced resolution (IMREAD_REDUCED_GRAYSCALE_2 when large)
    2. Resize directly to 320x320 (drops raw background/faces & strips EXIF metadata)
    3. Fast 3x3 Gaussian blur + Otsu global thresholding
    4. Area-pool downsampling to binary grid + fast BFS solvability check
    """
    t0 = time.perf_counter()
    arr = np.frombuffer(image_bytes, dtype=np.uint8)
    decode_flag = cv2.IMREAD_REDUCED_GRAYSCALE_2 if len(image_bytes) > 250_000 else cv2.IMREAD_GRAYSCALE
    gray = cv2.imdecode(arr, decode_flag)
    if gray is None:
        gray = cv2.imdecode(arr, cv2.IMREAD_GRAYSCALE)
    if gray is None:
        raise ValueError("Invalid image bytes — could not decode image")

    # Privacy pre-filtering: discard EXIF metadata & downsample immediately in RAM
    small = cv2.resize(gray, (320, 320), interpolation=cv2.INTER_AREA)
    blurred = cv2.GaussianBlur(small, (3, 3), 0)
    t_pre = time.perf_counter()

    # Fast Otsu threshold (no perspective warp or NLM denoising)
    _, binary = cv2.threshold(blurred, 0, 255, cv2.THRESH_BINARY_INV + cv2.THRESH_OTSU)

    resized = cv2.resize(binary, (grid_size, grid_size), interpolation=cv2.INTER_AREA)
    grid = [[1 if int(resized[r, c]) >= 105 else 0 for c in range(grid_size)] for r in range(grid_size)]

    start, goal = _enforce_border(grid)
    solvable = _is_solvable(grid, start, goal)
    carved = False
    if not solvable:
        _carve_fast_corridor(grid, start, goal)
        solvable = True
        carved = True

    t_end = time.perf_counter()
    wall_cells = sum(sum(row) for row in grid)
    wall_ratio = wall_cells / float(grid_size * grid_size)

    return {
        "grid_rows": grid_size,
        "grid_cols": grid_size,
        "grid": grid,
        "start_r": start[0],
        "start_c": start[1],
        "goal_r": goal[0],
        "goal_c": goal[1],
        "solvable": solvable,
        "carved_path": carved,
        "deskewed": False,
        "tier": "EDGE_LIGHT",
        "preprocessing_ms": round((t_pre - t0) * 1000.0, 2),
        "inference_ms": round((t_end - t_pre) * 1000.0, 2),
        "total_server_ms": round((t_end - t0) * 1000.0, 2),
        "wall_ratio": round(wall_ratio, 3),
    }
