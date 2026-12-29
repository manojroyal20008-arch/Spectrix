package com.spectrix.spectrix.model;

import com.fasterxml.jackson.annotation.JsonValue;

/** Rule-triggered suspicious event categories. */
public enum EventType {
    RESTRICTED_ZONE_INTRUSION("restricted_zone_intrusion"),
    OBJECT_REMOVED("object_removed"),
    LOITERING("loitering");

    private final String value;

    EventType(String value) {
        this.value = value;
    }

    @JsonValue
    public String getValue() {
        return value;
    }
}
