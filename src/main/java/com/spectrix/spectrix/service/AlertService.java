package com.spectrix.spectrix.service;

import com.spectrix.spectrix.detection.DetectionPipeline;
import com.spectrix.spectrix.detection.RuleEngine;
import com.spectrix.spectrix.dto.AlertDtos;
import com.spectrix.spectrix.dto.PaginationMeta;
import com.spectrix.spectrix.model.Alert;
import com.spectrix.spectrix.model.AlertStatus;
import com.spectrix.spectrix.model.Camera;
import com.spectrix.spectrix.model.Operator;
import com.spectrix.spectrix.model.Review;
import com.spectrix.spectrix.repository.AlertRepository;
import com.spectrix.spectrix.repository.ReviewRepository;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Manages alerts, polling updates, and human-in-the-loop review decisions.
 *
 * <p><b>Human-in-the-loop guarantee:</b> {@link #createAlertFromEvent} accepts
 * NO status argument and unconditionally persists alerts as
 * {@link AlertStatus#POTENTIAL_EVENT}. Only {@link #reviewAlert} may transition
 * an alert to {@code Under Review}, {@code Confirmed / Genuine Incident}, or
 * {@code False Alert}.
 */
@Service
public class AlertService {

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final AlertRepository alertRepository;
    private final ReviewRepository reviewRepository;
    private final ObjectMapper objectMapper;
    private final AlertWebSocketHandler webSocketHandler;

    public AlertService(
            AlertRepository alertRepository,
            ReviewRepository reviewRepository,
            ObjectMapper objectMapper,
            AlertWebSocketHandler webSocketHandler) {
        this.alertRepository = alertRepository;
        this.reviewRepository = reviewRepository;
        this.objectMapper = objectMapper;
        this.webSocketHandler = webSocketHandler;
    }

    @Transactional
    public Alert createAlertFromEvent(Camera camera, DetectionPipeline.SavedEvent savedEvent) {
        RuleEngine.RuleEvent event = savedEvent.event();
        Alert alert = new Alert();
        alert.setCamera(camera);
        alert.setEventTimestamp(event.timestamp());
        alert.setEventType(event.eventType());
        alert.setRuleName(event.ruleName());
        alert.setConfidenceScore(event.confidenceScore());
        alert.setFramePath(savedEvent.framePath());
        alert.setClipPath(savedEvent.clipPath());
        // Strictly locked: AI must NEVER auto-confirm or auto-dismiss an alert.
        alert.setStatus(AlertStatus.POTENTIAL_EVENT.getLabel());
        alert.setEventMetadataJson(objectMapper.writeValueAsString(event.metadata()));
        return alertRepository.save(alert);
    }

    @Transactional(readOnly = true)
    public AlertDtos.AlertListResponse listAlerts(
            String status,
            boolean pendingOnly,
            String cameraId,
            String eventType,
            int limit,
            int offset) {
        Specification<Alert> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (pendingOnly) {
                predicates.add(root.get("status").in(AlertStatus.PENDING_LABELS));
            } else if (status != null && !status.isBlank()) {
                predicates.add(cb.equal(root.get("status"), status.trim()));
            }
            if (cameraId != null && !cameraId.isBlank()) {
                predicates.add(cb.equal(root.get("camera").get("id"), cameraId.trim()));
            }
            if (eventType != null && !eventType.isBlank()) {
                predicates.add(cb.equal(root.get("eventType"), eventType.trim()));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        int pageIndex = offset / Math.max(limit, 1);
        PageRequest pageable = PageRequest.of(pageIndex, limit, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Alert> page = alertRepository.findAll(spec, pageable);

        return new AlertDtos.AlertListResponse(
                page.getContent().stream().map(this::toSummary).toList(),
                new PaginationMeta(page.getTotalElements(), limit, offset));
    }

    @Transactional(readOnly = true)
    public AlertDtos.AlertUpdatesResponse getAlertUpdates(Instant since, int limit) {
        PageRequest pageable = PageRequest.of(0, limit);
        List<Alert> alerts = since != null
                ? alertRepository.findByUpdatedAtAfterOrderByUpdatedAtAsc(since, pageable)
                : alertRepository.findAllByOrderByUpdatedAtAsc(pageable);

        List<AlertDtos.AlertSummaryResponse> serialized =
                alerts.stream().map(this::toSummary).toList();
        return new AlertDtos.AlertUpdatesResponse(Instant.now(), since, serialized.size(), serialized);
    }

    @Transactional(readOnly = true)
    public Alert getDetailedEntity(Long alertId) {
        return alertRepository
                .findDetailedById(alertId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Alert " + alertId + " was not found."));
    }

    @Transactional(readOnly = true)
    public AlertDtos.AlertDetailResponse getAlertDetail(Long alertId) {
        return toDetail(getDetailedEntity(alertId));
    }

    @Transactional
    public AlertDtos.AlertDetailResponse reviewAlert(
            Long alertId,
            AlertDtos.AlertReviewRequest request,
            Operator operator) {
        if (!request.status().isOperatorAllowed()) {
            throw new ApiExceptions.UnprocessableException(
                    "Operators cannot revert an alert to '" + request.status().getLabel()
                            + "'. Allowed review statuses: Under Review, Confirmed / Genuine Incident, False Alert.");
        }

        Alert alert = getDetailedEntity(alertId);
        String previousStatus = alert.getStatus();
        Instant now = Instant.now();

        String resolvedOperatorName = operator != null
                ? operator.getFullName()
                : (request.operatorName() != null && !request.operatorName().isBlank()
                        ? request.operatorName().trim()
                        : "anonymous-operator");

        Review review = new Review();
        review.setAlert(alert);
        review.setOperator(operator);
        review.setOperatorName(resolvedOperatorName);
        review.setPreviousStatus(previousStatus);
        review.setNewStatus(request.status().getLabel());
        review.setNotes(request.notes());
        review.setReviewedAt(now);
        reviewRepository.save(review);

        alert.setStatus(request.status().getLabel());
        alert.setUpdatedAt(now);
        alertRepository.save(alert);

        AlertDtos.AlertDetailResponse detail = toDetail(getDetailedEntity(alertId));
        webSocketHandler.broadcast("alert_reviewed", detail);
        return detail;
    }

    public AlertDtos.AlertSummaryResponse toSummary(Alert alert) {
        return new AlertDtos.AlertSummaryResponse(
                alert.getId(),
                alert.getCamera().getId(),
                alert.getEventTimestamp(),
                alert.getEventType(),
                alert.getRuleName(),
                alert.getConfidenceScore(),
                alert.getFramePath(),
                alert.getClipPath(),
                alert.getStatus(),
                deserializeMetadata(alert.getEventMetadataJson()),
                alert.getCreatedAt(),
                alert.getUpdatedAt(),
                alert.getFramePath() != null ? "/api/alerts/" + alert.getId() + "/media?kind=frame" : null,
                alert.getClipPath() != null ? "/api/alerts/" + alert.getId() + "/media?kind=clip" : null);
    }

    public AlertDtos.AlertDetailResponse toDetail(Alert alert) {
        List<AlertDtos.ReviewResponse> reviews = alert.getReviews().stream()
                .map(r -> new AlertDtos.ReviewResponse(
                        r.getId(),
                        alert.getId(),
                        r.getOperator() != null ? r.getOperator().getId() : null,
                        r.getOperatorName(),
                        r.getPreviousStatus(),
                        r.getNewStatus(),
                        r.getNotes(),
                        r.getReviewedAt()))
                .toList();

        return new AlertDtos.AlertDetailResponse(
                alert.getId(),
                alert.getCamera().getId(),
                alert.getCamera().getName(),
                alert.getCamera().getLocation(),
                alert.getEventTimestamp(),
                alert.getEventType(),
                alert.getRuleName(),
                alert.getConfidenceScore(),
                alert.getFramePath(),
                alert.getClipPath(),
                alert.getStatus(),
                deserializeMetadata(alert.getEventMetadataJson()),
                alert.getCreatedAt(),
                alert.getUpdatedAt(),
                alert.getFramePath() != null ? "/api/alerts/" + alert.getId() + "/media?kind=frame" : null,
                alert.getClipPath() != null ? "/api/alerts/" + alert.getId() + "/media?kind=clip" : null,
                reviews);
    }

    private Map<String, Object> deserializeMetadata(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        return objectMapper.readValue(json, MAP_TYPE);
    }
}
