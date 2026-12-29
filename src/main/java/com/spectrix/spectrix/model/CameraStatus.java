package com.spectrix.spectrix.model;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/** Operational status of a registered CCTV camera feed. */
public enum CameraStatus {
    ACTIVE("Active"),
    INACTIVE("Inactive"),
    MAINTENANCE("Maintenance");

    private final String label;

    CameraStatus(String label) {
        this.label = label;
    }

    @JsonValue
    public String getLabel() {
        return label;
    }

    @JsonCreator
    public static CameraStatus fromValue(String value) {
        if (value == null) {
            return ACTIVE;
        }
        for (CameraStatus status : values()) {
            if (status.label.equalsIgnoreCase(value) || status.name().equalsIgnoreCase(value)) {
                return status;
            }
        }
        throw new IllegalArgumentException(
                "Invalid camera status '" + value + "'. Allowed: Active, Inactive, Maintenance.");
    }
}
