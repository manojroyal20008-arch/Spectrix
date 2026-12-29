package com.spectrix.spectrix.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/** DTOs for manual detection runs ({@code POST /api/detect}). */
public final class DetectDtos {

    private DetectDtos() {}

    public record DetectRequest(
            @JsonProperty("camera_id") @NotBlank @Size(min = 2, max = 64) String cameraId,
            @JsonProperty("video_path") @Size(max = 512) String videoPath,
            @JsonProperty("frame_stride") @Min(1) @Max(60) Integer frameStride,
            @JsonProperty("max_frames") @Min(1) @Max(5000) Integer maxFrames,
            @JsonProperty("rule_override") @Valid CameraDtos.CameraRuleConfig ruleOverride,
            @JsonProperty("save_clip") Boolean saveClip,
            @JsonProperty("use_mock_detector") Boolean useMockDetector) {}

    public record DetectResponse(
            @JsonProperty("camera_id") String cameraId,
            @JsonProperty("source_used") String sourceUsed,
            @JsonProperty("detector_backend") String detectorBackend,
            @JsonProperty("frames_read") int framesRead,
            @JsonProperty("frames_analyzed") int framesAnalyzed,
            @JsonProperty("raw_detections_count") int rawDetectionsCount,
            @JsonProperty("events_triggered") int eventsTriggered,
            @JsonProperty("alerts_created") List<AlertDtos.AlertSummaryResponse> alertsCreated,
            String note) {}
}
