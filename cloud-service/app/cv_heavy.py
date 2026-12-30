"""Heavy Cloud CV pipeline for extracting a solvable binary maze grid from a photo."""

import time
from collections import deque
from typing import Dict, List, Tuple

import cv2
import numpy as np


def _order_quad_points(pts: np.ndarray) -> np.ndarray:
    rect = np.zeros((4, 2), dtype="float32")
    s = pts.sum(axis=1)
    rect[0] = pts[np.argmin(s)]  # top-left
    rect[2] = pts[np.argmax(s)]  # bottom-right
    diff = np.diff(pts, axis=1)
    rect[1] = pts[np.argmin(diff)]  # top-right
    rect[3] = pts[np.argmax(diff)]  # bottom-left
    return rect


def _try_perspective_deskew(gray: np.ndarray) -> Tuple[np.ndarray, bool]:
    h, w = gray.shape[:2]
    min_area = 0.20 * h * w
    blurred = cv2.GaussianBlur(gray, (5, 5), 0)
    edges = cv2.Canny(blurred, 50, 150)
    contours, _ = cv2.findContours(edges, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
    if not contours:
        return gray, False

    contours = sorted(contours, key=cv2.contourArea, reverse=True)
    for contour in contours[:5]:
        area = cv2.contourArea(contour)
        if area < min_area:
            break
        peri = cv2.arcLength(contour, True)
        approx = cv2.approxPolyDP(contour, 0.03 * peri, True)
        if len(approx) == 4:
            rect = _order_quad_points(approx.reshape(4, 2).astype("float32"))
            dst = np.array(
                [[0, 0], [511, 0], [511, 511], [0, 511]],
                dtype="float32",
            )
            matrix = cv2.getPerspectiveTransform(rect, dst)
            warped = cv2.warpPerspective(gray, matrix, (512, 512))
            return warped, True
    return gray, False


def _enforce_border_and_find_terminals(grid: List[List[int]]) -> Tuple[Tuple[int, int], Tuple[int, int]]:
    rows = len(grid)
    cols = len(grid[0])
    # Keep outer border solid walls so ball stays inside arena
    for r in range(rows):
        grid[r][0] = 1
        grid[r][cols - 1] = 1
    for c in range(cols):
        grid[0][c] = 1
        grid[rows - 1][c] = 1

    start = (1, 1)
    goal = (rows - 2, cols - 2)
    grid[start[0]][start[1]] = 0
    grid[goal[0]][goal[1]] = 0
    # Ensure immediate neighbors of start/goal aren't completely sealed
    grid[1][2] = 0
    grid[2][1] = 0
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


def _carve_minimal_path(grid: List[List[int]], start: Tuple[int, int], goal: Tuple[int, int]) -> None:
    """Weighted Dijkstra-like carve through minimum number of walls so maze stays playable."""
    import heapq

    rows, cols = len(grid), len(grid[0])
    dist = {(start[0], start[1]): 0}
    parent: Dict[Tuple[int, int], Tuple[int, int]] = {}
    heap = [(0, start[0], start[1])]
    while heap:
        cost, r, c = heapq.heappop(heap)
        if (r, c) == goal:
            break
        if cost > dist.get((r, c), 10**9):
            continue
        for dr, dc in ((-1, 0), (1, 0), (0, -1), (0, 1)):
            nr, nc = r + dr, c + dc
            if 1 <= nr < rows - 1 and 1 <= nc < cols - 1:
                step_cost = 1 + (5 if grid[nr][nc] == 1 else 0)
                new_cost = cost + step_cost
                if new_cost < dist.get((nr, nc), 10**9):
                    dist[(nr, nc)] = new_cost
                    parent[(nr, nc)] = (r, c)
                    heapq.heappush(heap, (new_cost, nr, nc))

    cur = goal
    while cur in parent:
        grid[cur[0]][cur[1]] = 0
        cur = parent[cur]
    grid[start[0]][start[1]] = 0


def extract_maze_heavy(image_bytes: bytes, grid_size: int = 24) -> Dict:
    """
    Cloud Heavy CV Pipeline:
    1. Decode full resolution image
    2. Downscale moderately (max 800px) & Non-Local Means denoising
    3. Quadrilateral contour detection & perspective warp deskew
    4. Adaptive Gaussian thresholding + morphological closing
    5. Cell-density pooling to binary grid + BFS solvability verification
    """
    t0 = time.perf_counter()
    arr = np.frombuffer(image_bytes, dtype=np.uint8)
    img = cv2.imdecode(arr, cv2.IMREAD_COLOR)
    if img is None:
        raise ValueError("Invalid image bytes — could not decode image")

    gray = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY)
    h, w = gray.shape[:2]
    max_dim = max(h, w)
    if max_dim > 800:
        scale = 800.0 / max_dim
        gray = cv2.resize(gray, (int(w * scale), int(h * scale)), interpolation=cv2.INTER_AREA)

    deskewed_gray, deskewed = _try_perspective_deskew(gray)
    # Non-local means denoising removes paper grain & JPEG artifacts before thresholding
    denoised = cv2.fastNlMeansDenoising(deskewed_gray, None, h=10, templateWindowSize=7, searchWindowSize=21)
    t_pre = time.perf_counter()

    # Adaptive Gaussian threshold handles uneven lighting & hand shadows
    binary = cv2.adaptiveThreshold(
        denoised,
        255,
        cv2.ADAPTIVE_THRESH_GAUSSIAN_C,
        cv2.THRESH_BINARY_INV,
        blockSize=25,
        C=8,
    )

    kernel = cv2.getStructuringElement(cv2.MORPH_RECT, (3, 3))
    cleaned = cv2.morphologyEx(binary, cv2.MORPH_CLOSE, kernel, iterations=1)
    cleaned = cv2.morphologyEx(cleaned, cv2.MORPH_OPEN, kernel, iterations=1)

    resized = cv2.resize(cleaned, (grid_size, grid_size), interpolation=cv2.INTER_AREA)
    # Dark pixels (walls) have high value after THRESH_BINARY_INV
    grid = [[1 if int(resized[r, c]) >= 95 else 0 for c in range(grid_size)] for r in range(grid_size)]

    start, goal = _enforce_border_and_find_terminals(grid)
    solvable = _is_solvable(grid, start, goal)
    carved = False
    if not solvable:
        _carve_minimal_path(grid, start, goal)
        solvable = _is_solvable(grid, start, goal)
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
        "deskewed": deskewed,
        "tier": "CLOUD_HEAVY",
        "preprocessing_ms": round((t_pre - t0) * 1000.0, 2),
        "inference_ms": round((t_end - t_pre) * 1000.0, 2),
        "total_server_ms": round((t_end - t0) * 1000.0, 2),
        "wall_ratio": round(wall_ratio, 3),
    }
