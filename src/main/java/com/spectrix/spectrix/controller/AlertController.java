package com.spectrix.spectrix.controller;

import com.spectrix.spectrix.config.VisionNProperties;
import com.spectrix.spectrix.dto.AlertDtos;
import com.spectrix.spectrix.dto.ApiResponse;
import com.spectrix.spectrix.model.Alert;
import com.spectrix.spectrix.model.Operator;
import com.spectrix.spectrix.service.AlertService;
import com.spectrix.spectrix.service.ApiExceptions;
import com.spectrix.spectrix.service.AuthService;
import jakarta.validation.Valid;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoints for listing alerts, polling updates, media evidence, and human reviews. */
@RestController
@RequestMapping("/api/alerts")
public class AlertController {

    private final AlertService alertService;
    private final AuthService authService;
    private final VisionNProperties properties;

    public AlertController(
            AlertService alertService, AuthService authService, VisionNProperties properties) {
        this.alertService = alertService;
        this.authService = authService;
        this.properties = properties;
    }

    @GetMapping
    public ApiResponse<AlertDtos.AlertListResponse> listAlerts(
            @RequestParam(required = false) String status,
            @RequestParam(name = "pending_only", defaultValue = "false") boolean pendingOnly,
            @RequestParam(name = "camera_id", required = false) String cameraId,
            @RequestParam(name = "event_type", required = false) String eventType,
            @RequestParam(defaultValue = "50") int limit,
            @RequestParam(defaultValue = "0") int offset,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authHeader) {
        authService.resolveOptional(authHeader);
        int safeLimit = Math.max(1, Math.min(limit, 200));
        int safeOffset = Math.max(0, offset);
        return ApiResponse.ok(
                "Alerts retrieved successfully.",
                alertService.listAlerts(status, pendingOnly, cameraId, eventType, safeLimit, safeOffset));
    }

    @GetMapping("/updates")
    public ApiResponse<AlertDtos.AlertUpdatesResponse> pollUpdates(
            @RequestParam(required = false) String since,
            @RequestParam(defaultValue = "100") int limit,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authHeader) {
        authService.resolveOptional(authHeader);
        Instant sinceInstant = null;
        if (since != null && !since.isBlank()) {
            try {
                sinceInstant = Instant.parse(since.trim());
            } catch (DateTimeParseException e) {
                throw new ApiExceptions.BadRequestException(
                        "Invalid 'since' timestamp. Use ISO-8601 UTC format, e.g. 2026-12-29T10:00:00Z.");
            }
        }
        int safeLimit = Math.max(1, Math.min(limit, 500));
        return ApiResponse.ok(
                "Alert updates retrieved successfully.",
                alertService.getAlertUpdates(sinceInstant, safeLimit));
    }

    @GetMapping("/{alertId}")
    public ApiResponse<AlertDtos.AlertDetailResponse> getAlert(
            @PathVariable Long alertId,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authHeader) {
        authService.resolveOptional(authHeader);
        return ApiResponse.ok(
                "Alert retrieved successfully.", alertService.getAlertDetail(alertId));
    }

    @GetMapping("/{alertId}/media")
    public ResponseEntity<Resource> getAlertMedia(
            @PathVariable Long alertId,
            @RequestParam(defaultValue = "frame") String kind,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authHeader) {
        authService.resolveOptional(authHeader);
        if (!"frame".equalsIgnoreCase(kind) && !"clip".equalsIgnoreCase(kind)) {
            throw new ApiExceptions.BadRequestException("Parameter 'kind' must be 'frame' or 'clip'.");
        }

        Alert alert = alertService.getDetailedEntity(alertId);
        String rawPath = "frame".equalsIgnoreCase(kind) ? alert.getFramePath() : alert.getClipPath();
        if (rawPath == null || rawPath.isBlank()) {
            throw new ApiExceptions.NotFoundException(
                    "No saved " + kind + " evidence is associated with alert " + alertId + ".");
        }

        Path eventsRoot = Path.of(properties.getStorage().getEventsDir()).toAbsolutePath().normalize();
        Path resolved = Path.of(rawPath).toAbsolutePath().normalize();
        if (!resolved.startsWith(eventsRoot)) {
            throw new ApiExceptions.ForbiddenException("Access to the requested media path is forbidden.");
        }
        if (!Files.exists(resolved)) {
            throw new ApiExceptions.NotFoundException(
                    "Evidence file for alert " + alertId + " was not found on disk.");
        }

        MediaType mediaType = "frame".equalsIgnoreCase(kind)
                ? MediaType.IMAGE_JPEG
                : MediaType.parseMediaType("video/mp4");
        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + resolved.getFileName() + "\"")
                .body(new FileSystemResource(resolved));
    }

    @PatchMapping("/{alertId}/review")
    public ApiResponse<AlertDtos.AlertDetailResponse> reviewAlert(
            @PathVariable Long alertId,
            @Valid @RequestBody AlertDtos.AlertReviewRequest request,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authHeader) {
        Operator operator = authService.resolveOptional(authHeader);
        return ApiResponse.ok(
                "Alert review recorded successfully.",
                alertService.reviewAlert(alertId, request, operator));
    }
}
