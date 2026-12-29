package com.spectrix.spectrix.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.spectrix.spectrix.model.AlertStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/** DTOs for alerts, polling updates, and human operator review records. */
public final class AlertDtos {

    private AlertDtos() {}

    public record ReviewResponse(
            Long id,
            @JsonProperty("alert_id") Long alertId,
            @JsonProperty("operator_id") Long operatorId,
            @JsonProperty("operator_name") String operatorName,
            @JsonProperty("previous_status") String previousStatus,
            @JsonProperty("new_status") String newStatus,
            String notes,
            @JsonProperty("reviewed_at") Instant reviewedAt) {}

    public record AlertSummaryResponse(
            Long id,
            @JsonProperty("camera_id") String cameraId,
            Instant timestamp,
            @JsonProperty("event_type") String eventType,
            @JsonProperty("rule_name") String ruleName,
            @JsonProperty("confidence_score") double confidenceScore,
            @JsonProperty("frame_path") String framePath,
            @JsonProperty("clip_path") String clipPath,
            String status,
            @JsonProperty("event_metadata") Map<String, Object> eventMetadata,
            @JsonProperty("created_at") Instant createdAt,
            @JsonProperty("updated_at") Instant updatedAt,
            @JsonProperty("frame_media_url") String frameMediaUrl,
            @JsonProperty("clip_media_url") String clipMediaUrl) {}

    public record AlertDetailResponse(
            Long id,
            @JsonProperty("camera_id") String cameraId,
            @JsonProperty("camera_name") String cameraName,
            @JsonProperty("camera_location") String cameraLocation,
            Instant timestamp,
            @JsonProperty("event_type") String eventType,
            @JsonProperty("rule_name") String ruleName,
            @JsonProperty("confidence_score") double confidenceScore,
            @JsonProperty("frame_path") String framePath,
            @JsonProperty("clip_path") String clipPath,
            String status,
            @JsonProperty("event_metadata") Map<String, Object> eventMetadata,
            @JsonProperty("created_at") Instant createdAt,
            @JsonProperty("updated_at") Instant updatedAt,
            @JsonProperty("frame_media_url") String frameMediaUrl,
            @JsonProperty("clip_media_url") String clipMediaUrl,
            List<ReviewResponse> reviews) {}

    public record AlertListResponse(List<AlertSummaryResponse> items, PaginationMeta pagination) {}

    public record AlertUpdatesResponse(
            @JsonProperty("server_time") Instant serverTime,
            Instant since,
            int count,
            List<AlertSummaryResponse> alerts) {}

    public record AlertReviewRequest(
            @NotNull AlertStatus status,
            @Size(max = 2000) String notes,
            @JsonProperty("operator_name") @Size(max = 120) String operatorName) {}
}
