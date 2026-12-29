package com.spectrix.spectrix.detection;

/** Immutable raw object detection emitted by a detector for one video frame. */
public record Detection(
        String className,
        double confidence,
        double x1,
        double y1,
        double x2,
        double y2) {

    public double centerX() {
        return (x1 + x2) / 2.0;
    }

    public double centerY() {
        return (y1 + y2) / 2.0;
    }

    /** Foot-point anchor used for restricted-zone entry and loitering rules. */
    public double bottomCenterX() {
        return (x1 + x2) / 2.0;
    }

    public double bottomCenterY() {
        return y2;
    }
}
