# Snap & Roll — 3-Tier Geo-Pinned Photo-to-Maze Tilt Game

**Snap & Roll** is a complete **3-Tier Continuum (`Mobile ↔ Edge Node ↔ Cloud Service`)** Android & Docker project built for **Mobile Applications and Cloud Computing**. It lets players photograph a hand-drawn paper maze (or generate a synthetic test photo on an emulator), extract a solvable `24x24` grid via OpenCV on either a **Tier 2 Edge Node** or a **Tier 3 Cloud Service**, geo-pin the maze with GPS, and play it using **tilt/orientation sensors** under **live OpenWeather physics** — solo against ghost replays or head-to-head over **WebSockets**.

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
                                          ├── OpenWeather API (with offline fallback)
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
| 8 | **External API** | `cloud-service/app/weather.py` (**OpenWeather API** → live friction, wind & night flashlight modifiers) |
| 9 | **Custom CRUD API (Docker)** | `POST / GET / GET /nearby / PUT / DELETE /api/v1/mazes` running in Docker (`docker-compose.yml`) |
| 10 | **Data Storage** | **PostgreSQL 16** (Cloud), **SQLite** (Edge cache buffer), **Room** (Android offline-first DB) |

### 3-Tier Continuum Requirements (`exam_project_plan.md`)
- **Mobile Sensing**: CameraX + Orientation (`TYPE_ROTATION_VECTOR` / TRIAD) + GPS (`FusedLocationProviderClient`).
- **Edge Processing + Cloud Comparison**: `edge-node/app/cv_light.py` (fast Otsu, EXIF strip) vs. `cloud-service/app/cv_heavy.py` (perspective deskew, NLM denoise, adaptive Gaussian threshold).
- **Deadline-Aware Smart Offloading**: `SelectOffloadTierUseCase.kt` computes $T_{\text{remote}} = \frac{D_{\text{vol}}}{BW} + RTT + T_{\text{compute}}$ against $T_{\text{deadline}} = 120\text{ ms}$ with automatic fallback.
- **Vertical Aggregation / Bandwidth Reduction**: Edge forwards only compact JSON grids (~1–2 KB) instead of raw `480p`/`720p`/`1080p` JPEGs (`>95%` WAN reduction).
- **Experimental Evaluation**: `benchmarks/generate_test_mazes.py` + `benchmarks/run_benchmarks.py` produce CSV metrics + Matplotlib charts (`latency_comparison.png`, `bandwidth_savings.png`, `accuracy_iou.png`).

---

## Quick Start

### 1. Start the 3-Tier Backend (Docker)
Copy `.env.example` to `.env` (optional: add your `OPENWEATHER_API_KEY`; without it, realistic regional weather simulation is used automatically):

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
python generate_test_mazes.py
python run_benchmarks.py --simulate-wan-ms 65 --samples 20
```
Generated charts are saved in `benchmarks/output/`:
- `latency_comparison.png` (`p50`/`p95` RTT)
- `bandwidth_savings.png` (Raw upload vs. Edge JSON aggregation)
- `accuracy_iou.png` (IoU accuracy comparison)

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
