package com.spectrix.spectrix.detection;

import com.spectrix.spectrix.config.VisionNProperties;
import com.spectrix.spectrix.dto.CameraDtos;
import com.spectrix.spectrix.model.EventType;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Configurable activity rule layer layered on top of raw object detections.
 *
 * <p><b>Core invariant:</b> Object detection alone does NOT prove theft or any
 * incident. Raw detections NEVER raise alerts directly. Alerts are emitted ONLY
 * when one of the configured rules is satisfied (with cooldown gating):
 * <ol>
 *   <li>{@code restricted_zone}: A tracked {@code person}'s foot-point enters a restricted zone.</li>
 *   <li>{@code loitering}: A tracked {@code person} stays in a zone past {@code loiteringThresholdSeconds}.</li>
 *   <li>{@code object_removed}: A previously present watched object disappears past {@code objectRemovalAbsenceSeconds}.</li>
 * </ol>
 */
public class RuleEngine {

    public record RuleConfig(
            List<Zone> restrictedZones,
            List<Zone> loiteringZones,
            List<Zone> monitoredObjectZones,
            double loiteringThresholdSeconds,
            double objectRemovalAbsenceSeconds,
            double cooldownSeconds,
            Set<String> watchedClasses,
            double confidenceThreshold) {

        public static RuleConfig merge(
                CameraDtos.CameraRuleConfig cameraCfg,
                CameraDtos.CameraRuleConfig overrideCfg,
                VisionNProperties properties) {
            List<Zone> restricted = parseZones(
                    overrideCfg != null && overrideCfg.restrictedZones() != null
                            ? overrideCfg.restrictedZones()
                            : (cameraCfg != null ? cameraCfg.restrictedZones() : null));
            List<Zone> loitering = parseZones(
                    overrideCfg != null && overrideCfg.loiteringZones() != null
                            ? overrideCfg.loiteringZones()
                            : (cameraCfg != null ? cameraCfg.loiteringZones() : null));
            List<Zone> objectZones = parseZones(
                    overrideCfg != null && overrideCfg.monitoredObjectZones() != null
                            ? overrideCfg.monitoredObjectZones()
                            : (cameraCfg != null ? cameraCfg.monitoredObjectZones() : null));

            double loiterSec = firstNonNull(
                    overrideCfg != null ? overrideCfg.loiteringThresholdSeconds() : null,
                    cameraCfg != null ? cameraCfg.loiteringThresholdSeconds() : null,
                    properties.getRules().getLoiteringThresholdSeconds());
            double removalSec = firstNonNull(
                    overrideCfg != null ? overrideCfg.objectRemovalAbsenceSeconds() : null,
                    cameraCfg != null ? cameraCfg.objectRemovalAbsenceSeconds() : null,
                    properties.getRules().getObjectRemovalAbsenceSeconds());
            double cooldownSec = firstNonNull(
                    overrideCfg != null ? overrideCfg.cooldownSeconds() : null,
                    cameraCfg != null ? cameraCfg.cooldownSeconds() : null,
                    properties.getRules().getAlertCooldownSeconds());
            double confThresh = firstNonNull(
                    overrideCfg != null ? overrideCfg.confidenceThreshold() : null,
                    cameraCfg != null ? cameraCfg.confidenceThreshold() : null,
                    properties.getDetection().getConfidenceThreshold());

            List<String> rawWatched =
                    overrideCfg != null && overrideCfg.watchedClasses() != null
                            ? overrideCfg.watchedClasses()
                            : (cameraCfg != null && cameraCfg.watchedClasses() != null
                                    ? cameraCfg.watchedClasses()
                                    : properties.getRules().getWatchedObjectClasses());
            Set<String> watched = rawWatched.stream()
                    .map(s -> s.toLowerCase(Locale.ROOT).trim())
                    .filter(s -> !s.isEmpty())
                    .collect(Collectors.toSet());

            return new RuleConfig(
                    restricted, loitering, objectZones, loiterSec, removalSec, cooldownSec, watched, confThresh);
        }

        private static List<Zone> parseZones(List<CameraDtos.ZoneDefinition> defs) {
            if (defs == null || defs.isEmpty()) {
                return List.of();
            }
            List<Zone> zones = new ArrayList<>(defs.size());
            for (CameraDtos.ZoneDefinition def : defs) {
                zones.add(Zone.fromDefinition(def));
            }
            return zones;
        }

        private static double firstNonNull(Double a, Double b, double fallback) {
            if (a != null) return a;
            if (b != null) return b;
            return fallback;
        }
    }

    public record RuleEvent(
            String cameraId,
            Instant timestamp,
            String eventType,
            String ruleName,
            double confidenceScore,
            double[] bbox,
            String zoneName,
            Map<String, Object> metadata) {}

    private static final class ObjectZoneState {
        final String className;
        final String zoneName;
        double lastSeenSec;
        double lastConfidence;
        double[] lastBbox;
        boolean removalReported;

        ObjectZoneState(
                String className,
                String zoneName,
                double timestampSec,
                double confidence,
                double[] bbox) {
            this.className = className;
            this.zoneName = zoneName;
            this.lastSeenSec = timestampSec;
            this.lastConfidence = confidence;
            this.lastBbox = bbox;
        }
    }

    private final String cameraId;
    private final RuleConfig config;
    private final Map<String, Double> loiterEntrySec = new HashMap<>();
    private final Map<String, ObjectZoneState> objectPresence = new HashMap<>();
    private final Map<String, Double> lastAlertSec = new HashMap<>();

    public RuleEngine(String cameraId, RuleConfig config) {
        this.cameraId = cameraId;
        this.config = config;
    }

    public List<RuleEvent> evaluate(
            List<SimpleTracker.TrackedObject> trackedObjects,
            double timestampSec,
            Instant eventWallTime,
            int frameWidth,
            int frameHeight) {
        List<RuleEvent> events = new ArrayList<>();
        checkRestrictedZones(trackedObjects, timestampSec, eventWallTime, frameWidth, frameHeight, events);
        checkLoiteringZones(trackedObjects, timestampSec, eventWallTime, frameWidth, frameHeight, events);
        checkObjectRemoval(trackedObjects, timestampSec, eventWallTime, frameWidth, frameHeight, events);
        return events;
    }

    private boolean canFire(String ruleName, String zoneName, double timestampSec) {
        String key = ruleName + "::" + zoneName;
        Double last = lastAlertSec.get(key);
        if (last != null && (timestampSec - last) < config.cooldownSeconds()) {
            return false;
        }
        lastAlertSec.put(key, timestampSec);
        return true;
    }

    private void checkRestrictedZones(
            List<SimpleTracker.TrackedObject> trackedObjects,
            double timestampSec,
            Instant eventWallTime,
            int frameWidth,
            int frameHeight,
            List<RuleEvent> events) {
        for (Zone zone : config.restrictedZones()) {
            for (SimpleTracker.TrackedObject obj : trackedObjects) {
                if (!"person".equals(obj.className())) {
                    continue;
                }
                if (zone.containsPoint(obj.bottomCenterX(), obj.bottomCenterY(), frameWidth, frameHeight)) {
                    if (canFire("restricted_zone", zone.name(), timestampSec)) {
                        double[] bbox = {round1(obj.x1()), round1(obj.y1()), round1(obj.x2()), round1(obj.y2())};
                        Map<String, Object> meta = new LinkedHashMap<>();
                        meta.put("zone_name", zone.name());
                        meta.put("track_id", obj.trackId());
                        meta.put("object_class", obj.className());
                        meta.put("video_timestamp_sec", round2(timestampSec));
                        meta.put("bbox", bbox);
                        events.add(
                                new RuleEvent(
                                        cameraId,
                                        eventWallTime,
                                        EventType.RESTRICTED_ZONE_INTRUSION.getValue(),
                                        "restricted_zone",
                                        round4(obj.confidence()),
                                        bbox,
                                        zone.name(),
                                        meta));
                    }
                    break;
                }
            }
        }
    }

    private void checkLoiteringZones(
            List<SimpleTracker.TrackedObject> trackedObjects,
            double timestampSec,
            Instant eventWallTime,
            int frameWidth,
            int frameHeight,
            List<RuleEvent> events) {
        Set<String> activeKeys = new HashSet<>();
        for (Zone zone : config.loiteringZones()) {
            for (SimpleTracker.TrackedObject obj : trackedObjects) {
                if (!"person".equals(obj.className())) {
                    continue;
                }
                if (!zone.containsPoint(obj.bottomCenterX(), obj.bottomCenterY(), frameWidth, frameHeight)) {
                    continue;
                }
                String key = obj.trackId() + "::" + zone.name();
                activeKeys.add(key);
                double enteredAt = loiterEntrySec.computeIfAbsent(key, k -> timestampSec);
                double dwellSec = timestampSec - enteredAt;
                if (dwellSec >= config.loiteringThresholdSeconds()
                        && canFire("loitering", zone.name(), timestampSec)) {
                    double[] bbox = {round1(obj.x1()), round1(obj.y1()), round1(obj.x2()), round1(obj.y2())};
                    Map<String, Object> meta = new LinkedHashMap<>();
                    meta.put("zone_name", zone.name());
                    meta.put("track_id", obj.trackId());
                    meta.put("object_class", obj.className());
                    meta.put("dwell_seconds", round2(dwellSec));
                    meta.put("threshold_seconds", config.loiteringThresholdSeconds());
                    meta.put("video_timestamp_sec", round2(timestampSec));
                    meta.put("bbox", bbox);
                    events.add(
                            new RuleEvent(
                                    cameraId,
                                    eventWallTime,
                                    EventType.LOITERING.getValue(),
                                    "loitering",
                                    round4(obj.confidence()),
                                    bbox,
                                    zone.name(),
                                    meta));
                }
            }
        }
        loiterEntrySec.keySet().removeIf(k -> !activeKeys.contains(k));
    }

    private void checkObjectRemoval(
            List<SimpleTracker.TrackedObject> trackedObjects,
            double timestampSec,
            Instant eventWallTime,
            int frameWidth,
            int frameHeight,
            List<RuleEvent> events) {
        Set<String> seenKeys = new HashSet<>();
        for (Zone zone : config.monitoredObjectZones()) {
            for (SimpleTracker.TrackedObject obj : trackedObjects) {
                if (!config.watchedClasses().contains(obj.className())) {
                    continue;
                }
                if (!zone.containsPoint(obj.centerX(), obj.centerY(), frameWidth, frameHeight)) {
                    continue;
                }
                String key = zone.name() + "::" + obj.className();
                seenKeys.add(key);
                double[] bbox = {round1(obj.x1()), round1(obj.y1()), round1(obj.x2()), round1(obj.y2())};
                ObjectZoneState state = objectPresence.get(key);
                if (state == null) {
                    objectPresence.put(
                            key, new ObjectZoneState(obj.className(), zone.name(), timestampSec, obj.confidence(), bbox));
                } else {
                    state.lastSeenSec = timestampSec;
                    state.lastConfidence = obj.confidence();
                    state.lastBbox = bbox;
                    state.removalReported = false;
                }
            }
        }

        for (Map.Entry<String, ObjectZoneState> entry : objectPresence.entrySet()) {
            ObjectZoneState state = entry.getValue();
            if (seenKeys.contains(entry.getKey()) || state.removalReported) {
                continue;
            }
            double absenceSec = timestampSec - state.lastSeenSec;
            if (absenceSec >= config.objectRemovalAbsenceSeconds()
                    && canFire("object_removed", state.zoneName, timestampSec)) {
                state.removalReported = true;
                Map<String, Object> meta = new LinkedHashMap<>();
                meta.put("zone_name", state.zoneName);
                meta.put("object_class", state.className);
                meta.put("absence_seconds", round2(absenceSec));
                meta.put("threshold_seconds", config.objectRemovalAbsenceSeconds());
                meta.put("last_seen_sec", round2(state.lastSeenSec));
                meta.put("video_timestamp_sec", round2(timestampSec));
                meta.put("last_known_bbox", state.lastBbox);
                events.add(
                        new RuleEvent(
                                cameraId,
                                eventWallTime,
                                EventType.OBJECT_REMOVED.getValue(),
                                "object_removed",
                                round4(state.lastConfidence),
                                state.lastBbox,
                                state.zoneName,
                                meta));
            }
        }
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static double round4(double v) {
        return Math.round(v * 10000.0) / 10000.0;
    }
}
