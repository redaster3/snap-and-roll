# Snap & Roll — 3-Tier Geo-Pinned Photo-to-Maze Tilt Game

**Snap & Roll** is a complete **3-Tier Continuum (`Mobile ↔ Edge Node ↔ Cloud Service`)** Android & Docker project built for **Mobile Applications and Cloud Computing**. It lets players photograph a hand-drawn paper maze (or generate a synthetic test photo on an emulator), extract a solvable `24x24` grid via OpenCV on either a **Tier 2 Edge Node** or a **Tier 3 Cloud Service**, geo-pin the maze with GPS, and play it using **tilt/orientation sensors** under **live weather physics (OpenWeatherMap / keyless Open-Meteo API)** — solo against ghost replays or head-to-head over **WebSockets**.

---

## Architecture Overview

```text
Tier 1: Android App (Kotlin / Compose / Clean Architecture)
   ├── CameraX + Overhead Bubble-Level Reticle
   ├── Sensors (Rotation Vector / TRIAD + Low-Pass Filter + Fused GPS)
   ├── Custom 2D Graphics Canvas (DRF [-1,1] -> SRF Change-of-Basis Matrix)
   ├── Room Offline-First DB + Pre-seeded Starter Mazes
   └── Deadline-Aware Smart Offloading (Edge vs. Cloud)
         │                                     │
         │ HTTP/REST over LAN (port 8001)      │ HTTPS/REST & WebSocket (port 8000)
         ▼                                     ▼
Tier 2: Edge Node (Docker / FastAPI)   Tier 3: Cloud Service (Docker / FastAPI)
   ├── Fast Lightweight OpenCV (Otsu)     ├── Heavy OpenCV (Deskew + NLM + Adaptive)
   ├── Privacy EXIF & Background Strip    ├── Full CRUD API + JWT Auth (PostgreSQL)
   └── SQLite Store-and-Forward Buffer ───┼──> Edge Sync Endpoint (Compact JSON ~2 KB)
                                          ├── Live Weather API (Open-Meteo keyless / OpenWeatherMap)
                                          └── Real-time WebSocket Race Room Hub
```

---

## Syllabus & Exam Requirements Mapping

### 10-Point Checklist (`01_introduction.pdf`, Slide 10)
| # | Requirement | Where Implemented |
| :- | :--- | :--- |
| 1 | **Cloud Services** | `cloud-service/app/main.py` (REST API, weather, sync, WebSockets) |
| 2 | **Multi-users** | `cloud-service/app/multiplayer.py` + `MultiplayerWebSocketClient.kt` + Ghost Replays |
| 3 | **2D Graphics** | `presentation/components/MazeCanvas.kt` (explicit DRF→SRF matrix, weather FX, inclinometer HUD, bar charts) |
| 4 | **Sensors** | `OrientationSensorDataSource.kt` (Rotation Vector / TRIAD + low-pass filter) & `GpsLocationDataSource.kt` (GPS + bearing angle $\beta - \theta$) |
| 5 | **Camera / Image** | `ScanScreen.kt` (CameraX capture + synthetic photo generator) + OpenCV (`cv_light.py`, `cv_heavy.py`) |
| 6 | **Concurrency** | Kotlin Coroutines, `StateFlow`, `callbackFlow` (`60 FPS` physics + `15 Hz` WS + async API), FastAPI async tasks |
| 7 | **Authentication** | `cloud-service/app/auth.py` (bcrypt + JWT register/login/guest) + `AuthRepositoryImpl.kt` |
| 8 | **External API** | `cloud-service/app/weather.py` (**OpenWeatherMap / keyless Open-Meteo API** → live friction, wind & night flashlight modifiers, offline simulation fallback) |
| 9 | **Custom CRUD API (Docker)** | `POST / GET / GET /nearby / PUT / DELETE /api/v1/mazes` running in Docker (`docker-compose.yml`) |
| 10 | **Data Storage** | **PostgreSQL 16** (Cloud), **SQLite** (Edge cache buffer), **Room** (Android offline-first DB) |

### 3-Tier Continuum Requirements (`exam_project_plan.md`)
- **Mobile Sensing**: CameraX + Orientation (`TYPE_ROTATION_VECTOR` / TRIAD) + GPS (`FusedLocationProviderClient`).
- **Edge Processing + Cloud Comparison**: `edge-node/app/cv_light.py` (fast Otsu, EXIF strip) vs. `cloud-service/app/cv_heavy.py` (perspective deskew, NLM denoise, adaptive Gaussian threshold).
- **Deadline-Aware Smart Offloading**: `SelectOffloadTierUseCase.kt` computes $T_{\text{remote}} = \frac{D_{\text{vol}}}{BW} + RTT + T_{\text{compute}}$ against $T_{\text{deadline}} = 120\text{ ms}$ with automatic fallback.
- **Vertical Aggregation / Bandwidth Reduction**: Edge forwards only compact JSON grids (~1–2 KB) instead of raw `480p`/`720p`/`1080p` JPEGs (`>95%` WAN reduction).
- **Experimental Evaluation**: `benchmarks/generate_test_mazes.py` + `benchmarks/run_benchmarks.py` produce CSV metrics + Matplotlib charts (`latency_comparison.png`, `bandwidth_savings.png`, `accuracy_iou.png`, `resource_energy_comparison.png`), paired with on-device CPU/Memory/Energy telemetry in the Android **Lab** tab.

---

## Quick Start

### 1. Start the 3-Tier Backend (Docker)
Copy `.env.example` to `.env`. **Live external weather works out-of-the-box with no API key required** via the keyless **Open-Meteo API** (`source: "open-meteo"`). Optionally set `OPENWEATHER_API_KEY` to use **OpenWeatherMap** instead (`source: "openweather"`). If both are unreachable (e.g., offline), deterministic regional simulation is used as fallback (`source: "simulated"`).

```powershell
cd snap-and-roll
Copy-Item .env.example .env
docker compose up --build
```

Verify health checks:
- Cloud Service API Docs: `http://localhost:8000/docs`
- Edge Node API Docs: `http://localhost:8001/docs`

### 2. Run the Android App (Android Studio)
1. Open `snap-and-roll/android-app` in **Android Studio** (Ladybug / JDK 17).
2. Let Gradle sync (all dependencies resolve from Google & Maven Central — **no `google-services.json` is required to build**).
3. Run on:
   - **Android Emulator**: Default endpoints (`http://10.0.2.2:8001/` and `http://10.0.2.2:8000/`) point directly to your host Docker containers. Toggle **Emulator Tilt Sliders** in the **Play** tab and use **Synthetic Photo** in the **Scan** tab.
   - **Physical Android Phone (same Wi-Fi LAN)**: Open the **Lab** tab and set Edge/Cloud URLs to `http://<YOUR-PC-LAN-IP>:8001/` and `http://<YOUR-PC-LAN-IP>:8000/`.
4. *(Optional)* To integrate Firebase Auth/Firestore alongside the FastAPI backend, register the package `com.mobilecourse.snaproll` in Firebase Console and drop `google-services.json` into `android-app/app/`.

### 3. Run Experimental Benchmarks (Evaluation Charts)
```powershell
cd snap-and-roll/benchmarks
pip install -r requirements.txt
python generate_test_mazes.py --samples 50
python run_benchmarks.py --simulate-wan-ms 65 --samples 20
# Regenerate summary statistics and charts from an existing CSV without running servers:
python run_benchmarks.py --plot-only
```
Generated charts are saved in `benchmarks/output/`:
- `latency_comparison.png` (`p50`/`p95` RTT)
- `bandwidth_savings.png` (Raw upload vs. Edge JSON aggregation)
- `accuracy_iou.png` (IoU accuracy comparison)
- `resource_energy_comparison.png` (Latency breakdown + estimated mobile radio/compute energy per frame)

---

## Experimental Evaluation (Requirement 5)

### Methodology
- **Dataset**: 20 synthetic distorted photographed `24x24` mazes per resolution across `480p`, `720p`, and `1080p` (`120` measured requests total, recorded in [benchmark_results.csv](benchmarks/output/benchmark_results.csv)), with perspective jitter and diagonal illumination gradients to simulate handheld smartphone captures.
- **Paths Compared**:
  - **Edge 3-Tier (`EDGE_3_TIER`)**: Mobile → Edge Node (Docker/FastAPI, lightweight Otsu OpenCV + EXIF strip) → compact anonymized JSON forwarded asynchronously to Cloud.
  - **Cloud 2-Tier (`CLOUD_2_TIER`)**: Mobile → Cloud Service (Docker/FastAPI, heavy perspective deskew + NLM denoise + adaptive Gaussian threshold) uploading the raw JPEG frame, with `--simulate-wan-ms 65` injected to model a WAN uplink.

### Quantitative Results (`n = 20` frames / resolution / tier)

| Resolution | Tier | p50 RTT (ms) | p95 RTT (ms) | p99 RTT (ms) | Pre + Infer (ms) | Raw (KB) | Cloud WAN (KB) | WAN Saved | Mean IoU | Solvable | Est. Energy (mJ)* |
| :--- | :--- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| **480p** | Edge 3-Tier | 48.1 | 50.6 | 51.0 | 2.10 + 0.51 | 41.70 | **1.41** | **96.6%** | 0.470 | 100% | ~40.5 |
| **480p** | Cloud 2-Tier | 135.7 | 179.5 | 186.3 | 70.27 + 2.02 | 41.70 | 41.70 | 0.0% | **0.847** | 100% | ~202.2 |
| **720p** | Edge 3-Tier | 10.3 | 51.7 | 51.9 | 2.70 + 0.42 | 99.70 | **1.41** | **98.6%** | 0.431 | 100% | ~20.1 |
| **720p** | Cloud 2-Tier | 143.3 | 178.3 | 181.9 | 71.91 + 1.60 | 99.70 | 99.70 | 0.0% | **0.862** | 100% | ~207.1 |
| **1080p** | Edge 3-Tier | 55.2 | 56.2 | 56.4 | 6.32 + 0.41 | 199.55 | **1.41** | **99.3%** | 0.432 | 100% | ~43.3 |
| **1080p** | Cloud 2-Tier | 145.2 | 190.1 | 192.4 | 76.49 + 1.62 | 199.55 | 199.55 | 0.0% | **0.866** | 100% | ~217.1 |

*\*Model estimate from mean RTT and active radio+CPU power (`P_LAN = 850 mW`, `P_WAN = 1400 mW`). For live device measurements, use the Android **Lab** tab (`BatteryManager` when supported) or Android Studio Energy Profiler.*

### Evaluation Charts

![End-to-End Latency Comparison](benchmarks/output/latency_comparison.png)

![WAN Bandwidth Reduction](benchmarks/output/bandwidth_savings.png)

![Accuracy IoU Comparison](benchmarks/output/accuracy_iou.png)

![Latency Breakdown and Estimated Mobile Energy](benchmarks/output/resource_energy_comparison.png)

### Trade-Off Discussion (Course Slides Tie-In)
- **Latency & Deadline Offloading (Slides 13–15)**: Edge 3-Tier keeps `p95` latency at `50.6–56.2 ms`, well inside the `120 ms` offloading deadline in `SelectOffloadTierUseCase.kt`, whereas Cloud 2-Tier reaches `178.3–190.1 ms` `p95` (`~2.6×–14×` higher median RTT). Server-side preprocessing (perspective deskew + NLM denoising) adds `70–76 ms` on the Cloud path vs. `2–6 ms` on the Edge path. *(Note: the lower `720p` Edge median of `10.3 ms` reflects occasional loopback/background-task scheduling avoidance on Windows compared with ~45 ms waits in several `480p`/`1080p` requests; Edge `p95` remains consistent at `~51–56 ms` across all resolutions.)*
- **Vertical Aggregation / Data Volume Bottleneck (Slide 16)**: Forwarding only the extracted `24x24` grid JSON (`~1.41 KB`) instead of raw JPEGs reduces Cloud WAN egress by **96.6% (`480p`) to 99.3% (`1080p`)**, keeping backhaul traffic constant regardless of camera resolution.
- **Accuracy vs. Speed (Slide 25)**: Heavy Cloud CV nearly doubles wall-grid IoU (**0.847–0.866** vs. **0.431–0.470** on distorted/unevenly lit frames) because perspective deskew and adaptive Gaussian thresholding handle shadows and tilt far better than global Otsu thresholding. Both pipelines still guarantee **100% solvable** mazes via BFS validation and corridor carving.
- **Mobile Energy, CPU & Memory (Slide 3 Req. 5 & Slide 25)**: Offloading over a short Wi-Fi LAN burst reduces estimated per-frame mobile energy by **~79–90%** (`20.1–43.3 mJ` vs. `202.2–217.1 mJ`) by shortening radio active/tail time. The Android **Lab** tab captures live per-tier **App CPU (`ms`)**, **Peak Heap (`MB`)**, **Battery (`%`)**, and **Energy (`mJ`)** during `Run Live Comparison` (`BatteryManager.BATTERY_PROPERTY_CURRENT_NOW` on supported phones, falling back to the radio+CPU model on emulators). To record hardware traces for your oral defense: open **Android Studio → View → Tool Windows → Profiler → Attach to `Snap & Roll`**, select **Energy / CPU / Memory**, and run the **Lab** comparison once per tier.

---

## Repository Structure

```text
snap-and-roll/
├── docker-compose.yml
├── .env.example
├── .gitignore
├── README.md
├── cloud-service/          # Tier 3: FastAPI + PostgreSQL + Heavy OpenCV + WebSockets
│   ├── Dockerfile
│   ├── requirements.txt
│   └── app/
│       ├── main.py
│       ├── auth.py
│       ├── database.py
│       ├── models.py
│       ├── schemas.py
│       ├── cv_heavy.py
│       ├── weather.py
│       └── multiplayer.py
├── edge-node/              # Tier 2: FastAPI + Lightweight OpenCV + SQLite Buffer
│   ├── Dockerfile
│   ├── requirements.txt
│   └── app/
│       ├── main.py
│       ├── cv_light.py
│       └── cache_sync.py
├── benchmarks/             # Experimental Evaluation Suite
│   ├── requirements.txt
│   ├── generate_test_mazes.py
│   └── run_benchmarks.py
└── android-app/            # Tier 1: Kotlin + Jetpack Compose + Clean Architecture
    ├── build.gradle.kts
    ├── settings.gradle.kts
    ├── gradle.properties
    └── app/
        ├── build.gradle.kts
        └── src/
            ├── main/
            │   ├── AndroidManifest.xml
            │   └── java/com/mobilecourse/snaproll/
            │       ├── di/AppContainer.kt
            │       ├── domain/        # Models, Repositories, 5 Stateless Use Cases
            │       ├── data/          # Room DB, Retrofit, WebSocket, Sensors, Repos
            │       └── presentation/  # Theme, 2D MazeCanvas, 4 Screens + ViewModels
            └── test/java/com/mobilecourse/snaproll/domain/DomainUseCasesTest.kt
```
