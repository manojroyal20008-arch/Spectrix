# VisionN — AI Surveillance Support Backend (NEXITH '26)

REST + WebSocket backend with an integrated operator dashboard, built to match your project technology stack:

| Layer | Technology | Purpose |
|---|---|---|
| Backend & Rules | **Java 21 + Spring Boot 4** | REST APIs, activity rule engine, alerts, human verification workflow |
| Video Processing | **OpenCV (Java)** (`org.openpnp:opencv:4.9.0-0`) | Video frame reading, annotation, clip saving, DNN inference |
| Object Detection | **YOLOv8 ONNX** (via OpenCV DNN) | Detect people and watched objects (`models/yolov8n.onnx`) |
| Database | **MySQL** (+ optional `h2` dev profile) | Store cameras, alerts, timestamps, review audit logs, operators |
| Dashboard | **Spring Boot static resources** | Same-origin operator console for cameras, incident review, and detection runs |

> **Human-in-the-Loop Guarantee:** Object detection alone does not prove theft. Raw detections never raise alerts directly — every detection passes through `SimpleTracker` → `RuleEngine`, and AI-created alerts are strictly locked to `"Potential Event"`. Only a human operator calling `PATCH /api/alerts/{id}/review` can mark an alert `"Under Review"`, `"Confirmed / Genuine Incident"`, or `"False Alert"`.

---

## Project Structure

```text
D:\Spectrix\
├── pom.xml                                  # Maven config (Spring Boot, Validation, WebSocket, OpenCV Java, MySQL)
├── .env.example                             # Environment variables template
├── run_demo.ps1                             # Standalone end-to-end PowerShell demo script
├── train_model.ps1                          # Simple COCO sample fine-tuning + ONNX export
├── models/
│   └── .gitkeep                             # Place yolov8n.onnx here for real YOLO detection
├── uploads/
│   ├── clips/.gitkeep                       # Sample / input CCTV video clips
│   └── events/.gitkeep                      # Saved annotated JPG frames & MP4 event clips
└── src/main/
    ├── java/com/spectrix/spectrix/
    │   ├── SpectrixApplication.java         # Spring Boot entry point
    │   ├── config/                          # VisionNProperties, CORS/storage, WebSocket, GlobalExceptionHandler
    │   ├── model/                           # JPA entities: Camera, Alert, Review, Operator + status enums
    │   ├── repository/                      # Spring Data JPA repositories
    │   ├── dto/                             # Request/response Java records + unified JSON envelopes
    │   ├── detection/                       # OpenCV DNN YoloOnnxDetector, MockColorBlobDetector, SimpleTracker, Zone, RuleEngine, DetectionPipeline
    │   ├── service/                         # CameraService, AlertService, DetectionService, AuthService, AlertWebSocketHandler
    │   ├── controller/                      # HealthController, CameraController, AlertController, DetectController, AuthController
    │   └── demo/DemoClipGenerator.java      # Generates 3 synthetic CCTV MP4 clips via OpenCV Java
    └── resources/
        ├── static/                          # Spectrix operator dashboard (served at /)
        ├── application.properties           # Default MySQL profile
        ├── application-h2.properties        # Zero-install H2 (MySQL-mode) fallback profile
        └── sql/schema.sql                   # Explicit MySQL DDL reference script
```

---

## Setup & Installation

### 1. Prerequisites
- **Java 21 JDK** (`java -version`)
- **MySQL 8.x** running on `localhost:3306` *(or run with the built-in `h2` profile if MySQL is not installed yet)*

### 2. Configure MySQL
Hibernate auto-creates tables via `ddl-auto=update`, and `createDatabaseIfNotExist=true` is enabled in the JDBC URL. You can also run [schema.sql](file:///d:/Spectrix/src/main/resources/sql/schema.sql) manually.

Override credentials via environment variables (defaults: `root` / `root`):
```powershell
$env:DB_URL="jdbc:mysql://localhost:3306/visionn?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC"
$env:DB_USERNAME="root"
$env:DB_PASSWORD="your_mysql_password"
```

### 3. Add YOLOv8 ONNX Model (for real CCTV detection)
Place an exported YOLOv8 nano ONNX model (standard `[1, 84, 8400]` output layout) at:
```text
D:\Spectrix\models\yolov8n.onnx
```
*(Or override with `YOLO_MODEL_PATH`.)* If you want to demo offline before exporting the ONNX file, use `-MockDetector` with `run_demo.ps1` (explicitly opt-in OpenCV HSV detector running through the exact same `SimpleTracker` + `RuleEngine`).

### 4. Fine-tune the model with a sample dataset
Install Python 3.10 or newer, then run this from the project folder:
```powershell
.\train_model.ps1
```
The first run installs Ultralytics, downloads its small COCO128 sample dataset and pretrained YOLOv8n weights, fine-tunes for 10 epochs, and exports the result to `models/yolov8n.onnx`. To do a tiny test run first, use `.\train_model.ps1 -Dataset coco8 -Epochs 1`. The COCO datasets keep all 80 class IDs expected by the current Java detector. Restart the backend after training to load the new model.

---

## Running the Backend Locally

### Option A — MySQL (primary database)
```powershell
.\mvnw.cmd spring-boot:run
```

### Option B — Zero-install H2 profile (MySQL compatibility mode)
```powershell
.\mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=h2
```

Verify health:
```powershell
curl.exe http://127.0.0.1:8000/api/health
```

Open the operator dashboard at **http://127.0.0.1:8000/**. It loads camera and alert data from this backend, subscribes to `/ws/alerts` for live events, and provides camera registration, video analysis, evidence inspection, and human review actions. If you use VS Code Live Server (port 5500) or a dev server on port 3000/5173, the dashboard connects to port 8000 automatically; other ports can use `?backend=http://localhost:8000`. If `AUTH_REQUIRED=true`, use the operator sign-in control in the dashboard.

---

## Running the End-to-End Demo (`run_demo.ps1`)

With the Spring Boot server running in Terminal 1, run `run_demo.ps1` in Terminal 2:

### Offline-safe demo (synthetic CCTV clips generated in Java + OpenCV)
```powershell
.\run_demo.ps1 -MockDetector
```

### Real YOLOv8 ONNX demo (with your own CCTV clip)
```powershell
.\run_demo.ps1 -VideoPath "uploads/clips/your_clip.mp4"
```

This executes the full flow: `GET /api/health` → generate/load clips → `POST /api/cameras` → `POST /api/detect` → `GET /api/alerts/updates` → `GET /api/alerts?pending_only=true` → `GET /api/alerts/{id}` → `PATCH /api/alerts/{id}/review`.

---

## REST & WebSocket API Reference

All JSON responses share a consistent envelope:
- **Success:** `{ "success": true, "message": "...", "data": { ... } }`
- **Error:** `{ "success": false, "error": { "code": "...", "message": "...", "details": ... } }`

### `GET /api/health`
```json
{
  "success": true,
  "message": "VisionN backend is running.",
  "data": {
    "service": "VisionN Surveillance Backend API",
    "version": "1.0.0",
    "stack": "Java 21 + Spring Boot + OpenCV + YOLOv8 ONNX",
    "database": "MySQL",
    "auth_required": false,
    "human_in_the_loop_enforced": true,
    "server_time": "2026-12-29T10:00:00Z"
  }
}
```

### `POST /api/cameras`
Request:
```json
{
  "id": "CAM-001",
  "name": "North Vault Entrance",
  "location": "Central Metro Hub - Level B2",
  "source_url": "uploads/clips/vault.mp4",
  "status": "Active",
  "rule_config": {
    "restricted_zones": [{ "name": "Vault-Zone", "bbox": [0.55, 0.30, 0.95, 0.90] }],
    "loitering_zones": [{ "name": "Entry-Apron", "polygon": [[0.1, 0.3], [0.5, 0.3], [0.5, 0.9], [0.1, 0.9]] }],
    "monitored_object_zones": [{ "name": "Locker-Bay", "bbox": [0.3, 0.4, 0.65, 0.85] }],
    "loitering_threshold_seconds": 8.0,
    "object_removal_absence_seconds": 3.0,
    "cooldown_seconds": 10.0,
    "watched_classes": ["backpack", "handbag", "suitcase"]
  }
}
```
Response `201 Created`: returns `{ "success": true, "message": "Camera registered successfully.", "data": { ... } }`.

### `GET /api/cameras` | `GET /api/cameras/{cameraId}` | `PATCH /api/cameras/{cameraId}`
Supports `?status=Active&limit=100&offset=0`.

### `POST /api/detect`
Request:
```json
{
  "camera_id": "CAM-001",
  "video_path": "uploads/clips/demo_restricted_zone.mp4",
  "frame_stride": 3,
  "max_frames": 300,
  "save_clip": true,
  "use_mock_detector": false
}
```
Response `200 OK`:
```json
{
  "success": true,
  "message": "Detection analysis completed.",
  "data": {
    "camera_id": "CAM-001",
    "source_used": "uploads/clips/demo_restricted_zone.mp4",
    "detector_backend": "opencv-dnn-yolo:models/yolov8n.onnx",
    "frames_read": 75,
    "frames_analyzed": 25,
    "raw_detections_count": 22,
    "events_triggered": 1,
    "alerts_created": [
      {
        "id": 1,
        "camera_id": "CAM-001",
        "timestamp": "2026-12-29T10:02:00.400Z",
        "event_type": "restricted_zone_intrusion",
        "rule_name": "restricted_zone",
        "confidence_score": 0.91,
        "frame_path": "uploads/events/CAM-001_restricted_zone_20261229T100200_400_0.jpg",
        "clip_path": "uploads/events/CAM-001_restricted_zone_20261229T100200_400_0.mp4",
        "status": "Potential Event",
        "event_metadata": { "zone_name": "Vault-Zone", "track_id": 1, "object_class": "person" },
        "frame_media_url": "/api/alerts/1/media?kind=frame",
        "clip_media_url": "/api/alerts/1/media?kind=clip"
      }
    ],
    "note": "Object detection alone does not prove theft. Every alert passed through the activity rule layer and was saved as 'Potential Event' awaiting human review."
  }
}
```

### `POST /api/detect/demo-clips`
Generates 3 synthetic CCTV MP4 clips inside `uploads/clips/` via OpenCV (Java).

### `GET /api/alerts`
Query params: `pending_only=true`, `status=...`, `camera_id=...`, `event_type=...`, `limit=50`, `offset=0`.

### `GET /api/alerts/updates?since=2026-12-29T10:00:00Z`
Lightweight polling endpoint returning alerts created or updated strictly after `since`.

### `GET /api/alerts/{id}`
Returns full alert metadata, camera name/location, evidence URLs, and full `reviews` audit history.

### `GET /api/alerts/{id}/media?kind=frame|clip`
Streams the saved annotated JPEG (`image/jpeg`) or MP4 clip (`video/mp4`) with path-traversal protection.

### `PATCH /api/alerts/{id}/review`
Allowed `status` values: `"Under Review"`, `"Confirmed / Genuine Incident"`, `"False Alert"`.

Request:
```json
{
  "status": "Confirmed / Genuine Incident",
  "notes": "Confirmed unauthorized entry after reviewing event clip.",
  "operator_name": "Officer Rao"
}
```

### Optional Auth: `POST /api/auth/register` | `POST /api/auth/login` | `GET /api/auth/me`
Toggle enforcement with `AUTH_REQUIRED=true`.

### Real-Time WebSocket: `WS /ws/alerts`
Connect to `ws://127.0.0.1:8000/ws/alerts` to receive live `connected`, `alert_created`, and `alert_reviewed` JSON events. Send `"ping"` to receive `pong`.

---

## Recommended `.gitignore` Additions (Optional)
Existing `.gitignore` was left untouched. Consider adding:
```gitignore
uploads/clips/*.mp4
uploads/events/*.jpg
uploads/events/*.mp4
models/*.onnx
visionn-h2.*.db
```
