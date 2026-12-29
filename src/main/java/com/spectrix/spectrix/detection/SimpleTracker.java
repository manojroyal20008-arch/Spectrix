package com.spectrix.spectrix.detection;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Lightweight IoU + centroid multi-object tracker.
 *
 * <p>Associates frame-to-frame detections of the same class so {@link RuleEngine}
 * can measure loitering dwell duration and object absence reliably.
 */
public class SimpleTracker {

    public static final class TrackedObject {
        private final int trackId;
        private final String className;
        private double x1;
        private double y1;
        private double x2;
        private double y2;
        private double confidence;
        private final double firstSeenSec;
        private double lastSeenSec;

        public TrackedObject(int trackId, Detection det, double timestampSec) {
            this.trackId = trackId;
            this.className = det.className();
            this.x1 = det.x1();
            this.y1 = det.y1();
            this.x2 = det.x2();
            this.y2 = det.y2();
            this.confidence = det.confidence();
            this.firstSeenSec = timestampSec;
            this.lastSeenSec = timestampSec;
        }

        public int trackId() {
            return trackId;
        }

        public String className() {
            return className;
        }

        public double x1() {
            return x1;
        }

        public double y1() {
            return y1;
        }

        public double x2() {
            return x2;
        }

        public double y2() {
            return y2;
        }

        public double confidence() {
            return confidence;
        }

        public double firstSeenSec() {
            return firstSeenSec;
        }

        public double lastSeenSec() {
            return lastSeenSec;
        }

        public double centerX() {
            return (x1 + x2) / 2.0;
        }

        public double centerY() {
            return (y1 + y2) / 2.0;
        }

        public double bottomCenterX() {
            return (x1 + x2) / 2.0;
        }

        public double bottomCenterY() {
            return y2;
        }

        void update(Detection det, double timestampSec) {
            this.x1 = det.x1();
            this.y1 = det.y1();
            this.x2 = det.x2();
            this.y2 = det.y2();
            this.confidence = det.confidence();
            this.lastSeenSec = timestampSec;
        }
    }

    private final double iouThreshold;
    private final double maxCentroidDistance;
    private final double maxMissingSeconds;
    private int nextId = 1;
    private final Map<Integer, TrackedObject> tracks = new HashMap<>();

    public SimpleTracker() {
        this(0.25, 95.0, 2.0);
    }

    public SimpleTracker(
            double iouThreshold, double maxCentroidDistance, double maxMissingSeconds) {
        this.iouThreshold = iouThreshold;
        this.maxCentroidDistance = maxCentroidDistance;
        this.maxMissingSeconds = maxMissingSeconds;
    }

    public List<TrackedObject> update(List<Detection> detections, double timestampSec) {
        Set<Integer> unmatchedIds = new HashSet<>(tracks.keySet());
        List<TrackedObject> matched = new ArrayList<>();

        for (Detection det : detections) {
            Integer bestId = null;
            double bestScore = -1.0;

            for (Integer trackId : unmatchedIds) {
                TrackedObject track = tracks.get(trackId);
                if (!track.className().equals(det.className())) {
                    continue;
                }
                double iou = computeIoU(track, det);
                double dist = centroidDistance(track, det);
                double score;
                if (iou >= iouThreshold) {
                    score = 100.0 + iou;
                } else if (dist <= maxCentroidDistance) {
                    score = Math.max(0.0, 1.0 - dist / maxCentroidDistance);
                } else {
                    continue;
                }
                if (score > bestScore) {
                    bestScore = score;
                    bestId = trackId;
                }
            }

            if (bestId != null) {
                unmatchedIds.remove(bestId);
                TrackedObject track = tracks.get(bestId);
                track.update(det, timestampSec);
                matched.add(track);
            } else {
                TrackedObject created = new TrackedObject(nextId++, det, timestampSec);
                tracks.put(created.trackId(), created);
                matched.add(created);
            }
        }

        tracks.entrySet().removeIf(e -> (timestampSec - e.getValue().lastSeenSec()) > maxMissingSeconds);
        return matched;
    }

    private static double computeIoU(TrackedObject a, Detection b) {
        double ix1 = Math.max(a.x1(), b.x1());
        double iy1 = Math.max(a.y1(), b.y1());
        double ix2 = Math.min(a.x2(), b.x2());
        double iy2 = Math.min(a.y2(), b.y2());
        double iw = Math.max(0.0, ix2 - ix1);
        double ih = Math.max(0.0, iy2 - iy1);
        double inter = iw * ih;
        if (inter == 0.0) {
            return 0.0;
        }
        double areaA = Math.max(0.0, a.x2() - a.x1()) * Math.max(0.0, a.y2() - a.y1());
        double areaB = Math.max(0.0, b.x2() - b.x1()) * Math.max(0.0, b.y2() - b.y1());
        double union = areaA + areaB - inter;
        return union > 0.0 ? inter / union : 0.0;
    }

    private static double centroidDistance(TrackedObject a, Detection b) {
        return Math.hypot(a.centerX() - b.centerX(), a.centerY() - b.centerY());
    }
}
