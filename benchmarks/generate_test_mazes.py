"""Generate synthetic photographed paper mazes with ground-truth 24x24 grids for benchmarking."""

import argparse
import json
import os
import random
from pathlib import Path
from typing import List, Tuple

import cv2
import numpy as np

RESOLUTIONS = {
    "480p": (640, 480),
    "720p": (1280, 720),
    "1080p": (1920, 1080),
}


def generate_random_maze_grid(n: int = 24, seed: int = 0) -> List[List[int]]:
    rng = random.Random(seed)
    grid = [[1 for _ in range(n)] for _ in range(n)]
    # Recursive backtracker on odd cells
    stack: List[Tuple[int, int]] = [(1, 1)]
    grid[1][1] = 0
    while stack:
        r, c = stack[-1]
        candidates = []
        for dr, dc in ((-2, 0), (2, 0), (0, -2), (0, 2)):
            nr, nc = r + dr, c + dc
            if 1 <= nr < n - 1 and 1 <= nc < n - 1 and grid[nr][nc] == 1:
                candidates.append((nr, nc, r + dr // 2, c + dc // 2))
        if candidates:
            nr, nc, mr, mc = rng.choice(candidates)
            grid[mr][mc] = 0
            grid[nr][nc] = 0
            stack.append((nr, nc))
        else:
            stack.pop()
    grid[1][1] = 0
    grid[n - 2][n - 2] = 0
    grid[n - 2][n - 3] = 0
    return grid


def render_photographed_maze(
    grid: List[List[int]],
    width: int,
    height: int,
    rng: np.random.Generator,
    apply_distortion: bool = True,
) -> np.ndarray:
    n = len(grid)
    side = min(width, height) - int(min(width, height) * 0.12)
    cell = max(4, side // n)
    board_px = cell * n

    # Slightly warm paper canvas
    canvas = np.full((height, width, 3), (236, 238, 240), dtype=np.uint8)
    ox = (width - board_px) // 2
    oy = (height - board_px) // 2

    # Subtle paper texture noise
    noise = rng.normal(0, 4.0, (height, width, 1)).astype(np.float32)
    canvas = np.clip(canvas.astype(np.float32) + noise, 0, 255).astype(np.uint8)

    # Draw dark marker walls
    for r in range(n):
        for c in range(n):
            if grid[r][c] == 1:
                x1, y1 = ox + c * cell, oy + r * cell
                x2, y2 = x1 + cell, y1 + cell
                cv2.rectangle(canvas, (x1, y1), (x2, y2), (24, 24, 28), thickness=-1)

    if apply_distortion:
        # Mild perspective tilt simulating handheld smartphone photo
        jitter = int(min(width, height) * 0.03)
        src = np.float32([[0, 0], [width, 0], [width, height], [0, height]])
        dst = np.float32(
            [
                [rng.integers(0, jitter), rng.integers(0, jitter)],
                [width - rng.integers(0, jitter), rng.integers(0, jitter)],
                [width - rng.integers(0, jitter), height - rng.integers(0, jitter)],
                [rng.integers(0, jitter), height - rng.integers(0, jitter)],
            ]
        )
        m = cv2.getPerspectiveTransform(src, dst)
        canvas = cv2.warpPerspective(canvas, m, (width, height), borderValue=(220, 222, 224))

        # Diagonal illumination gradient (simulates desk lamp / hand shadow)
        xs = np.linspace(0.62, 1.08, width, dtype=np.float32)
        ys = np.linspace(0.85, 1.05, height, dtype=np.float32)
        grad = np.outer(ys, xs)[:, :, None]
        canvas = np.clip(canvas.astype(np.float32) * grad, 0, 255).astype(np.uint8)

    return canvas


def main(num_samples: int = 50) -> None:
    out_root = Path(__file__).parent / "data"
    out_root.mkdir(parents=True, exist_ok=True)
    gt_file = out_root / "ground_truth.json"
    gt_records = {}

    for res_name, (w, h) in RESOLUTIONS.items():
        res_dir = out_root / res_name
        res_dir.mkdir(parents=True, exist_ok=True)
        for i in range(num_samples):
            grid = generate_random_maze_grid(n=24, seed=100 + i)
            rng = np.random.default_rng(1000 + i)
            img = render_photographed_maze(grid, w, h, rng, apply_distortion=True)
            img_path = res_dir / f"maze_{i:02d}.jpg"
            cv2.imwrite(str(img_path), img, [int(cv2.IMWRITE_JPEG_QUALITY), 88])
            if res_name == "480p":
                gt_records[f"maze_{i:02d}.jpg"] = grid

    with open(gt_file, "w", encoding="utf-8") as f:
        json.dump(gt_records, f)

    print(f"Generated {num_samples} synthetic photographed mazes x {len(RESOLUTIONS)} resolutions in {out_root}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description="Generate synthetic photographed paper mazes for benchmarking.")
    parser.add_argument("--samples", type=int, default=50, help="Number of mazes per resolution (default: 50)")
    args = parser.parse_args()
    main(num_samples=max(1, args.samples))
