package com.spectrix.spectrix.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Set;

/**
 * Lifecycle states for a VisionN surveillance alert.
 *
 * <p>Human-in-the-loop invariant: AI pipelines may ONLY create alerts in
 * {@link #POTENTIAL_EVENT}. Only human operator review endpoints may transition
 * an alert to {@link #UNDER_REVIEW}, {@link #CONFIRMED_INCIDENT}, or
 * {@link #FALSE_ALERT}.
 */
public enum AlertStatus {
    POTENTIAL_EVENT("Potential Event"),
    UNDER_REVIEW("Under Review"),
    CONFIRMED_INCIDENT("Confirmed / Genuine Incident"),
    FALSE_ALERT("False Alert");

    public static final Set<String> PENDING_LABELS =
            Set.of(POTENTIAL_EVENT.label, UNDER_REVIEW.label);

    public static final Set<AlertStatus> OPERATOR_ALLOWED =
            Set.of(UNDER_REVIEW, CONFIRMED_INCIDENT, FALSE_ALERT);

    private final String label;

    AlertStatus(String label) {
        this.label = label;
    }

    @JsonValue
    public String getLabel() {
        return label;
    }

    public boolean isOperatorAllowed() {
        return OPERATOR_ALLOWED.contains(this);
    }

    @JsonCreator
    public static AlertStatus fromValue(String value) {
        if (value == null) {
            throw new IllegalArgumentException("Alert status is required.");
        }
        for (AlertStatus status : values()) {
            if (status.label.equalsIgnoreCase(value.trim())
                    || status.name().equalsIgnoreCase(value.trim())) {
                return status;
            }
        }
        throw new IllegalArgumentException(
                "Invalid alert status '" + value + "'. Allowed: Potential Event, Under Review, "
                        + "Confirmed / Genuine Incident, False Alert.");
    }
}
