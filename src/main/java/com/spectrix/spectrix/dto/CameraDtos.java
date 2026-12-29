package com.spectrix.spectrix.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.spectrix.spectrix.model.CameraStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/** DTOs for camera registration, zone rule configuration, and responses. */
public final class CameraDtos {

    private CameraDtos() {}

    public record ZoneDefinition(
            @NotBlank @Size(max = 80) String name,
            List<List<Double>> polygon,
            List<Double> bbox) {}

    public record CameraRuleConfig(
            @JsonProperty("restricted_zones") @Valid List<ZoneDefinition> restrictedZones,
            @JsonProperty("loitering_zones") @Valid List<ZoneDefinition> loiteringZones,
            @JsonProperty("monitored_object_zones") @Valid List<ZoneDefinition> monitoredObjectZones,
            @JsonProperty("loitering_threshold_seconds") @Positive Double loiteringThresholdSeconds,
            @JsonProperty("object_removal_absence_seconds") @Positive Double objectRemovalAbsenceSeconds,
            @JsonProperty("cooldown_seconds") @PositiveOrZero Double cooldownSeconds,
            @JsonProperty("watched_classes") List<String> watchedClasses,
            @JsonProperty("confidence_threshold") @DecimalMin("0.05") @DecimalMax("1.0")
                    Double confidenceThreshold) {}

    public record CameraCreateRequest(
            @NotBlank @Size(min = 2, max = 64) @Pattern(regexp = "^[A-Za-z0-9_-]+$") String id,
            @NotBlank @Size(min = 2, max = 120) String name,
            @NotBlank @Size(min = 2, max = 255) String location,
            @JsonProperty("source_url") @NotBlank @Size(max = 512) String sourceUrl,
            CameraStatus status,
            @JsonProperty("rule_config") @Valid CameraRuleConfig ruleConfig) {}

    public record CameraUpdateRequest(
            @Size(min = 2, max = 120) String name,
            @Size(min = 2, max = 255) String location,
            @JsonProperty("source_url") @Size(max = 512) String sourceUrl,
            CameraStatus status,
            @JsonProperty("rule_config") @Valid CameraRuleConfig ruleConfig) {}

    public record CameraResponse(
            String id,
            String name,
            String location,
            @JsonProperty("source_url") String sourceUrl,
            String status,
            @JsonProperty("rule_config") CameraRuleConfig ruleConfig,
            @JsonProperty("created_at") Instant createdAt,
            @JsonProperty("updated_at") Instant updatedAt) {}

    public record CameraListResponse(List<CameraResponse> items, long total) {}
}
