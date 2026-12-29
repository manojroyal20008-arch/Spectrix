package com.spectrix.spectrix.detection;

import java.util.List;
import org.opencv.core.Mat;

/**
 * Interface implemented by YOLO ONNX and optional offline demo detectors.
 *
 * <p>Detectors emit raw bounding boxes only; they must NEVER raise alerts
 * directly. Every detection passes through {@link SimpleTracker} and
 * {@link RuleEngine}.
 */
public interface ObjectDetector {
    String name();

    List<Detection> detect(Mat frame);
}
