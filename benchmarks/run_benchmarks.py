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


def plot_from_csv(csv_path: Path, out_dir: Path) -> None:
    if not csv_path.exists():
        raise SystemExit(f"Benchmark CSV not found at {csv_path}. Run without --plot-only first.")
    rows: List[Dict] = []
    with open(csv_path, "r", encoding="utf-8") as f:
        reader = csv.DictReader(f)
        for r in reader:
            rows.append(
                {
                    "resolution": r["resolution"],
                    "tier": r["tier"],
                    "image": r["image"],
                    "total_rtt_ms": float(r["total_rtt_ms"]),
                    "inference_ms": float(r["inference_ms"]),
                    "preprocessing_ms": float(r["preprocessing_ms"]),
                    "raw_bytes": int(r["raw_bytes"]),
                    "cloud_bytes": int(r["cloud_bytes"]),
                    "iou": float(r["iou"]),
                    "solvable": int(r["solvable"]),
                }
            )
    if not rows:
        raise SystemExit(f"No benchmark rows found in {csv_path}.")
    out_dir.mkdir(parents=True, exist_ok=True)
    resolutions = [res for res in ("480p", "720p", "1080p") if any(r["resolution"] == res for r in rows)]
    _print_summary_and_plot(rows, resolutions, out_dir)


def _print_summary_and_plot(rows: List[Dict], resolutions: List[str], out_dir: Path) -> None:
    def subset(res: str, tier: str) -> List[Dict]:
        return [r for r in rows if r["resolution"] == res and r["tier"] == tier]

    print("\n=== SUMMARY (p50 / p95 / p99 RTT ms | Cloud Bytes | Mean IoU | Solvable) ===")
    edge_p50, cloud_p50, edge_p95, cloud_p95 = [], [], [], []
    edge_kb, cloud_kb, edge_iou, cloud_iou = [], [], [], []
    edge_pre, edge_inf, edge_net = [], [], []
    cloud_pre, cloud_inf, cloud_net = [], [], []
    edge_energy_mj, cloud_energy_mj = [], []

    p_lan_mw = 850.0   # Active Wi-Fi LAN radio + CPU model
    p_wan_mw = 1400.0  # Active WAN uplink / radio tail + CPU model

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
        e_solv = np.mean([x["solvable"] for x in er]) * 100.0
        c_solv = np.mean([x["solvable"] for x in cr]) * 100.0
        reduction = (1.0 - (e_b / max(c_b, 0.001))) * 100.0

        ep = float(np.mean([x["preprocessing_ms"] for x in er]))
        ei = float(np.mean([x["inference_ms"] for x in er]))
        en = float(np.mean([max(0.0, x["total_rtt_ms"] - x["preprocessing_ms"] - x["inference_ms"]) for x in er]))
        cp = float(np.mean([x["preprocessing_ms"] for x in cr]))
        ci = float(np.mean([x["inference_ms"] for x in cr]))
        cn = float(np.mean([max(0.0, x["total_rtt_ms"] - x["preprocessing_ms"] - x["inference_ms"]) for x in cr]))

        e_mj = float(np.mean(e_lat)) / 1000.0 * p_lan_mw
        c_mj = float(np.mean(c_lat)) / 1000.0 * p_wan_mw

        print(
            f"{res:>5s} | EDGE  p50={e_p50:6.1f} p95={e_p95:6.1f} p99={e_p99:6.1f} ms "
            f"| Cloud={e_b:6.2f} KB | IoU={e_i:.3f} | Solv={e_solv:5.1f}% | E~{e_mj:5.1f} mJ"
        )
        print(
            f"{res:>5s} | CLOUD p50={c_p50:6.1f} p95={c_p95:6.1f} p99={c_p99:6.1f} ms "
            f"| Cloud={c_b:6.2f} KB | IoU={c_i:.3f} | Solv={c_solv:5.1f}% | E~{c_mj:5.1f} mJ  (Savings: {reduction:.1f}%)"
        )

        edge_p50.append(e_p50)
        edge_p95.append(e_p95)
        cloud_p50.append(c_p50)
        cloud_p95.append(c_p95)
        edge_kb.append(e_b)
        cloud_kb.append(c_b)
        edge_iou.append(e_i)
        cloud_iou.append(c_i)
        edge_pre.append(ep)
        edge_inf.append(ei)
        edge_net.append(en)
        cloud_pre.append(cp)
        cloud_inf.append(ci)
        cloud_net.append(cn)
        edge_energy_mj.append(e_mj)
        cloud_energy_mj.append(c_mj)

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

    # Plot 4: Latency Breakdown & Estimated Mobile Energy per Frame
    fig, (ax1, ax2) = plt.subplots(1, 2, figsize=(12.2, 4.8))

    ep_arr = np.array(edge_pre)
    ei_arr = np.array(edge_inf)
    en_arr = np.array(edge_net)
    cp_arr = np.array(cloud_pre)
    ci_arr = np.array(cloud_inf)
    cn_arr = np.array(cloud_net)

    ax1.bar(x - w / 2, en_arr, w, label="Network + Queue (Edge)", color="#34d399")
    ax1.bar(x - w / 2, ep_arr, w, bottom=en_arr, label="Preprocess (Edge)", color="#10b981")
    ax1.bar(x - w / 2, ei_arr, w, bottom=en_arr + ep_arr, label="Inference (Edge)", color="#065f46")

    ax1.bar(x + w / 2, cn_arr, w, label="Network + Queue (Cloud)", color="#93c5fd")
    ax1.bar(x + w / 2, cp_arr, w, bottom=cn_arr, label="Preprocess (Cloud)", color="#3b82f6")
    ax1.bar(x + w / 2, ci_arr, w, bottom=cn_arr + cp_arr, label="Inference (Cloud)", color="#1e3a8a")

    ax1.set_xticks(x)
    ax1.set_xticklabels(resolutions)
    ax1.set_ylabel("Mean Latency Breakdown (ms)")
    ax1.set_title("Latency Breakdown (Network + Preprocess + Infer)")
    ax1.set_ylim(0, float(np.max(cn_arr + cp_arr + ci_arr)) * 1.38)
    ax1.legend(fontsize=7.5, loc="upper center", ncol=2)
    ax1.grid(axis="y", alpha=0.3)

    ax2.bar(x - w / 2, edge_energy_mj, w, label="Edge 3-Tier (850 mW LAN model)", color="#10b981")
    ax2.bar(x + w / 2, cloud_energy_mj, w, label="Cloud 2-Tier (1400 mW WAN model)", color="#ef4444")
    ax2.set_xticks(x)
    ax2.set_xticklabels(resolutions)
    ax2.set_ylabel("Estimated Energy per Frame (mJ)")
    ax2.set_title("Est. Mobile Radio+Compute Energy (Model Estimate)")
    ax2.set_ylim(0, float(max(max(edge_energy_mj), max(cloud_energy_mj))) * 1.28)
    ax2.legend(fontsize=8, loc="upper center", ncol=1)
    ax2.grid(axis="y", alpha=0.3)

    fig.suptitle("Snap & Roll: Latency Breakdown & Estimated Mobile Energy", fontsize=12)
    fig.tight_layout()
    fig.savefig(out_dir / "resource_energy_comparison.png", dpi=160)
    plt.close(fig)

    print(f"Charts saved in {out_dir}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("--edge-url", default="http://localhost:8001")
    parser.add_argument("--cloud-url", default="http://localhost:8000")
    parser.add_argument("--simulate-wan-ms", type=float, default=65.0)
    parser.add_argument("--samples", type=int, default=20)
    parser.add_argument(
        "--plot-only",
        action="store_true",
        help="Regenerate summary statistics and charts from existing benchmarks/output/benchmark_results.csv",
    )
    args = parser.parse_args()
    if args.plot_only:
        out_dir = Path(__file__).parent / "output"
        plot_from_csv(out_dir / "benchmark_results.csv", out_dir)
    else:
        run_benchmark(args.edge_url, args.cloud_url, args.simulate_wan_ms, args.samples)
