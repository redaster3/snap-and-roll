"""
Automated Edge vs. Cloud Experimental Evaluation Script for Snap & Roll.
Measures:
  1. End-to-End Latency & Jitter (p50, p95, p99 ms) + Server Inference Time
  2. Cloud WAN Bandwidth / Data Volume (Raw 2-Tier upload vs. Compact 3-Tier Edge->Cloud JSON)
  3. Wall Grid Extraction Accuracy (IoU vs. Ground Truth) & Solvability Rate

Outputs CSV + Matplotlib plots in benchmarks/output/.
"""

import argparse
import csv
import json
import time
from pathlib import Path
from typing import Dict, List

import httpx
import matplotlib.pyplot as plt
import numpy as np


def compute_iou(pred: List[List[int]], gt: List[List[int]]) -> float:
    p = np.array(pred, dtype=np.uint8)
    g = np.array(gt, dtype=np.uint8)
    inter = int(np.logical_and(p == 1, g == 1).sum())
    union = int(np.logical_or(p == 1, g == 1).sum())
    return float(inter) / float(union) if union > 0 else 1.0


def run_benchmark(edge_url: str, cloud_url: str, simulate_wan_ms: float, max_samples: int) -> None:
    data_root = Path(__file__).parent / "data"
    gt_path = data_root / "ground_truth.json"
    if not gt_path.exists():
        raise SystemExit("Run `python generate_test_mazes.py` first to generate benchmark images.")

    with open(gt_path, "r", encoding="utf-8") as f:
        ground_truth: Dict[str, List[List[int]]] = json.load(f)

    out_dir = Path(__file__).parent / "output"
    out_dir.mkdir(parents=True, exist_ok=True)
    rows = []

    resolutions = ["480p", "720p", "1080p"]
    with httpx.Client(timeout=30.0) as client:
        for res in resolutions:
            imgs = sorted((data_root / res).glob("*.jpg"))[:max_samples]
            for tier, url in (
                ("EDGE_3_TIER", f"{edge_url.rstrip('/')}/api/v1/edge/extract-maze"),
                ("CLOUD_2_TIER", f"{cloud_url.rstrip('/')}/api/v1/cloud/extract-maze"),
            ):
                for img_path in imgs:
                    payload_bytes = img_path.read_bytes()
                    t0 = time.perf_counter()
                    if tier == "CLOUD_2_TIER" and simulate_wan_ms > 0:
                        time.sleep(simulate_wan_ms / 1000.0)
                    resp = client.post(
                        url,
                        files={"file": (img_path.name, payload_bytes, "image/jpeg")},
                        data={"grid_size": "24"},
                    )
                    total_ms = (time.perf_counter() - t0) * 1000.0
                    resp.raise_for_status()
                    body = resp.json()
                    gt = ground_truth[img_path.name]
                    iou = compute_iou(body["grid"], gt)
                    rows.append(
                        {
                            "resolution": res,
                            "tier": tier,
                            "image": img_path.name,
                            "total_rtt_ms": round(total_ms, 2),
                            "inference_ms": body["inference_ms"],
                            "preprocessing_ms": body["preprocessing_ms"],
                            "raw_bytes": body["raw_bytes"],
                            "cloud_bytes": body["forwarded_bytes"],
                            "iou": round(iou, 4),
                            "solvable": int(body["solvable"]),
                        }
                    )

    csv_path = out_dir / "benchmark_results.csv"
    with open(csv_path, "w", newline="", encoding="utf-8") as f:
        writer = csv.DictWriter(f, fieldnames=list(rows[0].keys()))
        writer.writeheader()
        writer.writerows(rows)

    print(f"Saved {len(rows)} benchmark records to {csv_path}")
    _print_summary_and_plot(rows, resolutions, out_dir)


def _print_summary_and_plot(rows: List[Dict], resolutions: List[str], out_dir: Path) -> None:
    def subset(res: str, tier: str) -> List[Dict]:
        return [r for r in rows if r["resolution"] == res and r["tier"] == tier]

    print("\n=== SUMMARY (p50 / p95 / p99 RTT ms | Cloud Bytes | Mean IoU) ===")
    edge_p50, cloud_p50, edge_p95, cloud_p95 = [], [], [], []
    edge_kb, cloud_kb, edge_iou, cloud_iou = [], [], [], []

    for res in resolutions:
        er = subset(res, "EDGE_3_TIER")
        cr = subset(res, "CLOUD_2_TIER")
        e_lat = [x["total_rtt_ms"] for x in er]
        c_lat = [x["total_rtt_ms"] for x in cr]
        e_p50, e_p95, e_p99 = np.percentile(e_lat, [50, 95, 99])
        c_p50, c_p95, c_p99 = np.percentile(c_lat, [50, 95, 99])
        e_b = np.mean([x["cloud_bytes"] for x in er]) / 1024.0
        c_b = np.mean([x["cloud_bytes"] for x in cr]) / 1024.0
        e_i = np.mean([x["iou"] for x in er])
        c_i = np.mean([x["iou"] for x in cr])
        reduction = (1.0 - (e_b / max(c_b, 0.001))) * 100.0

        print(f"{res:>5s} | EDGE  p50={e_p50:6.1f} p95={e_p95:6.1f} p99={e_p99:6.1f} ms | Cloud={e_b:6.2f} KB | IoU={e_i:.3f}")
        print(f"{res:>5s} | CLOUD p50={c_p50:6.1f} p95={c_p95:6.1f} p99={c_p99:6.1f} ms | Cloud={c_b:6.2f} KB | IoU={c_i:.3f}  (Savings: {reduction:.1f}%)")

        edge_p50.append(e_p50)
        edge_p95.append(e_p95)
        cloud_p50.append(c_p50)
        cloud_p95.append(c_p95)
        edge_kb.append(e_b)
        cloud_kb.append(c_b)
        edge_iou.append(e_i)
        cloud_iou.append(c_i)

    x = np.arange(len(resolutions))
    w = 0.35

    # Plot 1: Latency Comparison
    plt.figure(figsize=(8, 4.8))
    plt.bar(x - w / 2, edge_p50, w, label="Edge 3-Tier (p50)", color="#10b981")
    plt.bar(x + w / 2, cloud_p50, w, label="Cloud 2-Tier (p50)", color="#3b82f6")
    plt.plot(x - w / 2, edge_p95, "o--", color="#047857", label="Edge p95")
    plt.plot(x + w / 2, cloud_p95, "s--", color="#1d4ed8", label="Cloud p95")
    plt.xticks(x, resolutions)
    plt.ylabel("End-to-End Latency (ms)")
    plt.title("Snap & Roll: End-to-End Latency (Edge 3-Tier vs Cloud 2-Tier)")
    plt.legend()
    plt.grid(axis="y", alpha=0.3)
    plt.tight_layout()
    plt.savefig(out_dir / "latency_comparison.png", dpi=160)
    plt.close()

    # Plot 2: WAN Bandwidth Reduction
    plt.figure(figsize=(8, 4.8))
    plt.bar(x - w / 2, edge_kb, w, label="Edge Forwarded JSON (KB)", color="#10b981")
    plt.bar(x + w / 2, cloud_kb, w, label="Cloud Raw Upload (KB)", color="#ef4444")
    plt.xticks(x, resolutions)
    plt.ylabel("Cloud WAN Payload (KB / frame)")
    plt.title("Snap & Roll: Vertical Data Volume Reduction (Edge Aggregation)")
    plt.legend()
    plt.grid(axis="y", alpha=0.3)
    plt.tight_layout()
    plt.savefig(out_dir / "bandwidth_savings.png", dpi=160)
    plt.close()

    # Plot 3: Accuracy (IoU)
    plt.figure(figsize=(8, 4.8))
    plt.bar(x - w / 2, edge_iou, w, label="Edge Light CV (Otsu)", color="#f59e0b")
    plt.bar(x + w / 2, cloud_iou, w, label="Cloud Heavy CV (Deskew + Adaptive)", color="#6366f1")
    plt.xticks(x, resolutions)
    plt.ylim(0, 1.05)
    plt.ylabel("Wall Grid IoU vs Ground Truth")
    plt.title("Snap & Roll: Accuracy Trade-off (Lightweight Edge vs Heavy Cloud)")
    plt.legend()
    plt.grid(axis="y", alpha=0.3)
    plt.tight_layout()
    plt.savefig(out_dir / "accuracy_iou.png", dpi=160)
    plt.close()
    print(f"Charts saved in {out_dir}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--edge-url", default="http://localhost:8001")
    parser.add_argument("--cloud-url", default="http://localhost:8000")
    parser.add_argument("--simulate-wan-ms", type=float, default=65.0)
    parser.add_argument("--samples", type=int, default=20)
    args = parser.parse_args()
    run_benchmark(args.edge_url, args.cloud_url, args.simulate_wan_ms, args.samples)
