<#
.SYNOPSIS
    Standalone end-to-end demo script for the VisionN Java + Spring Boot backend.
.DESCRIPTION
    Simulates the full human-in-the-loop workflow:
      1. Health check (GET /api/health)
      2. Generate 3 synthetic CCTV demo clips (POST /api/detect/demo-clips) OR use -VideoPath
      3. Register cameras with rule zones (POST /api/cameras)
      4. Run OpenCV (Java) detection pipeline (POST /api/detect)
      5. Poll GET /api/alerts/updates and pending queue (GET /api/alerts?pending_only=true)
      6. Inspect alert details (GET /api/alerts/{id})
      7. Submit simulated human reviews (PATCH /api/alerts/{id}/review)
.EXAMPLE
    .\run_demo.ps1 -MockDetector
    .\run_demo.ps1 -VideoPath "uploads/clips/real_cctv.mp4"
#>
param(
    [string]$BaseUrl = "http://127.0.0.1:8000",
    [switch]$MockDetector,
    [string]$VideoPath = ""
)

$ErrorActionPreference = "Stop"
$Base = $BaseUrl.TrimEnd("/")

function Invoke-VisionNApi {
    param(
        [string]$Method,
        [string]$Path,
        $Body = $null
    )
    $uri = "$Base$Path"
    $params = @{ Method = $Method; Uri = $uri; ContentType = "application/json" }
    if ($null -ne $Body) {
        $params.Body = ($Body | ConvertTo-Json -Depth 10)
    }
    return Invoke-RestMethod @params
}

Write-Host "========================================================================"
Write-Host "VisionN End-to-End Demo (Java + Spring Boot + OpenCV + YOLO ONNX + MySQL)"
Write-Host "========================================================================"

$health = Invoke-VisionNApi -Method "GET" -Path "/api/health"
Write-Host "[OK] $($health.data.stack) | DB: $($health.data.database) | HITL: $($health.data.human_in_the_loop_enforced)"
$demoStart = (Get-Date).ToUniversalTime().ToString("yyyy-MM-ddTHH:mm:ssZ")

if ($VideoPath) {
    $scenarios = @(
        @{
            camera = @{
                id = "CAM-LIVE-01"
                name = "Live Demo Camera"
                location = "Main Corridor"
                source_url = $VideoPath
                status = "Active"
                rule_config = @{
                    restricted_zones = @(@{ name = "Demo-Zone"; bbox = @(0.45, 0.25, 0.95, 0.95) })
                    loitering_zones = @(@{ name = "Entry-Wait"; bbox = @(0.05, 0.25, 0.55, 0.95) })
                    monitored_object_zones = @(@{ name = "Desk-Item"; bbox = @(0.20, 0.35, 0.80, 0.90) })
                    loitering_threshold_seconds = 3.0
                    object_removal_absence_seconds = 2.0
                    cooldown_seconds = 10.0
                }
            }
            reviewStatus = "Confirmed / Genuine Incident"
            reviewNotes = "Verified live demo clip event."
        }
    )
} else {
    Write-Host "`n[1/5] Generating synthetic CCTV clips via POST /api/detect/demo-clips..."
    $clips = (Invoke-VisionNApi -Method "POST" -Path "/api/detect/demo-clips").data
    Write-Host "  - restricted_zone: $($clips.restricted_zone)"
    Write-Host "  - waiting:         $($clips.loitering)"
    Write-Host "  - object_removed:  $($clips.object_removed)"

    $scenarios = @(
        @{
            camera = @{
                id = "CAM-DEMO-01"
                name = "North Vault Entrance"
                location = "Central Metro Hub - Level B2"
                source_url = $clips.restricted_zone
                status = "Active"
                rule_config = @{
                    restricted_zones = @(@{ name = "Vault-Restricted"; bbox = @(0.56, 0.30, 0.95, 0.89) })
                    cooldown_seconds = 15.0
                }
            }
            reviewStatus = "Confirmed / Genuine Incident"
            reviewNotes = "Operator confirmed unauthorized entry into vault zone."
        },
        @{
            camera = @{
                id = "CAM-DEMO-02"
                name = "East Concourse Lobby"
                location = "Central Metro Hub - Gate 4"
                source_url = $clips.loitering
                status = "Active"
                rule_config = @{
                    loitering_zones = @(@{ name = "Gate4-Lobby"; bbox = @(0.33, 0.28, 0.70, 0.89) })
                    loitering_threshold_seconds = 2.5
                    cooldown_seconds = 15.0
                }
            }
            reviewStatus = "False Alert"
            reviewNotes = "Operator verified person was waiting for scheduled shuttle."
        },
        @{
            camera = @{
                id = "CAM-DEMO-03"
                name = "Public Locker Bay"
                location = "Central Metro Hub - Concourse South"
                source_url = $clips.object_removed
                status = "Active"
                rule_config = @{
                    monitored_object_zones = @(@{ name = "Locker-Drop-Zone"; bbox = @(0.34, 0.44, 0.66, 0.83) })
                    watched_classes = @("backpack", "handbag", "suitcase")
                    object_removal_absence_seconds = 2.0
                    cooldown_seconds = 15.0
                }
            }
            reviewStatus = "Confirmed / Genuine Incident"
            reviewNotes = "Operator confirmed unattended bag was removed without owner present."
        }
    )
}

Write-Host "`n[2/5] Registering cameras via POST /api/cameras..."
foreach ($s in $scenarios) {
    $camId = $s.camera.id
    try {
        Invoke-VisionNApi -Method "POST" -Path "/api/cameras" -Body $s.camera | Out-Null
        Write-Host "  [REGISTERED]     $camId"
    } catch {
        $patch = @{
            name = $s.camera.name
            location = $s.camera.location
            source_url = $s.camera.source_url
            status = $s.camera.status
            rule_config = $s.camera.rule_config
        }
        Invoke-VisionNApi -Method "PATCH" -Path "/api/cameras/$camId" -Body $patch | Out-Null
        Write-Host "  [REUSED/UPDATED] $camId"
    }
}

Write-Host "`n[3/5] Running OpenCV detection pipeline via POST /api/detect..."
$reviewByCam = @{}
$createdAlertIds = @()
foreach ($s in $scenarios) {
    $camId = $s.camera.id
    $reviewByCam[$camId] = @{ status = $s.reviewStatus; notes = $s.reviewNotes }
    $detectReq = @{
        camera_id = $camId
        frame_stride = 3
        max_frames = 300
        save_clip = $true
        use_mock_detector = [bool]$MockDetector
    }
    $res = (Invoke-VisionNApi -Method "POST" -Path "/api/detect" -Body $detectReq).data
    Write-Host "  - $camId [$($res.detector_backend)]: analyzed $($res.frames_analyzed)/$($res.frames_read) frames, $($res.raw_detections_count) raw detections -> $($res.events_triggered) alert(s)"
    foreach ($a in $res.alerts_created) {
        if ($a.status -ne "Potential Event") {
            throw "HITL invariant violated! Alert $($a.id) started with status '$($a.status)'"
        }
        $createdAlertIds += $a.id
        Write-Host "      Alert #$($a.id) | $($a.event_type) | conf=$($a.confidence_score) | status=$($a.status) | frame=$($a.frame_path)"
    }
}

Write-Host "`n[4/5] Polling GET /api/alerts/updates and pending queue..."
$updates = (Invoke-VisionNApi -Method "GET" -Path "/api/alerts/updates?since=$demoStart").data
$pending = (Invoke-VisionNApi -Method "GET" -Path "/api/alerts?pending_only=true").data
Write-Host "  - New/updated alerts since start: $($updates.count)"
Write-Host "  - Pending alerts awaiting human review: $($pending.pagination.total)"

Write-Host "`n[5/5] Simulating human operator reviews via PATCH /api/alerts/{id}/review..."
foreach ($alertId in $createdAlertIds) {
    $detail = (Invoke-VisionNApi -Method "GET" -Path "/api/alerts/$alertId").data
    $plan = $reviewByCam[$detail.camera_id]
    $reviewBody = @{
        status = $plan.status
        notes = $plan.notes
        operator_name = "Demo Operator (NEXITH '26)"
    }
    $reviewed = (Invoke-VisionNApi -Method "PATCH" -Path "/api/alerts/$alertId/review" -Body $reviewBody).data
    $lastReview = $reviewed.reviews[-1]
    Write-Host "  - Alert #$alertId ($($reviewed.camera_id) / $($reviewed.event_type)): '$($lastReview.previous_status)' -> '$($reviewed.status)'"
    Write-Host "      Notes: $($lastReview.notes)"
    Write-Host "      Evidence: frame=$($reviewed.frame_path) | clip=$($reviewed.clip_path)"
}

Write-Host "`n[DONE] VisionN Java + Spring Boot end-to-end demo completed successfully."
