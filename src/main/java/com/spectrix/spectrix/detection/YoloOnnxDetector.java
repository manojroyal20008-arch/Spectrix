package com.spectrix.spectrix.detection;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import org.opencv.core.Mat;
import org.opencv.core.MatOfFloat;
import org.opencv.core.MatOfInt;
import org.opencv.core.MatOfRect2d;
import org.opencv.core.Rect2d;
import org.opencv.core.Scalar;
import org.opencv.core.Size;
import org.opencv.dnn.Dnn;
import org.opencv.dnn.Net;

/**
 * Pure-Java YOLOv8 ONNX object detector powered by OpenCV DNN
 * ({@code org.opencv.dnn.Dnn.readNetFromONNX}).
 *
 * <p>Requires an exported YOLOv8 ONNX model file (e.g. {@code models/yolov8n.onnx})
 * with standard output shape {@code [1, 84, N]} (4 box values + 80 COCO classes).
 */
public class YoloOnnxDetector implements ObjectDetector {

    private static final ConcurrentHashMap<String, Net> MODEL_CACHE = new ConcurrentHashMap<>();

    private final String modelPath;
    private final double confidenceThreshold;
    private final double nmsThreshold;
    private final int inputSize;
    private final Net net;

    public YoloOnnxDetector(
            String modelPath, double confidenceThreshold, double nmsThreshold, int inputSize) {
        this.modelPath = modelPath;
        this.confidenceThreshold = confidenceThreshold;
        this.nmsThreshold = nmsThreshold;
        this.inputSize = inputSize;
        this.net = loadModel(modelPath);
    }

    private static Net loadModel(String modelPath) {
        Path path = Path.of(modelPath).toAbsolutePath().normalize();
        if (!Files.exists(path)) {
            throw new IllegalStateException(
                    "YOLOv8 ONNX model not found at '" + path + "'. Export yolov8n.onnx into "
                            + "models/yolov8n.onnx (see README.md), or pass use_mock_detector=true "
                            + "for an offline synthetic demo.");
        }
        return MODEL_CACHE.computeIfAbsent(path.toString(), Dnn::readNetFromONNX);
    }

    @Override
    public String name() {
        return "opencv-dnn-yolo:" + modelPath;
    }

    @Override
    public List<Detection> detect(Mat frame) {
        int frameWidth = frame.cols();
        int frameHeight = frame.rows();
        double xScale = (double) frameWidth / inputSize;
        double yScale = (double) frameHeight / inputSize;

        Mat blob = Dnn.blobFromImage(
                frame,
                1.0 / 255.0,
                new Size(inputSize, inputSize),
                new Scalar(0, 0, 0),
                true,
                false);

        Mat output = null;
        Mat reshaped = null;
        Mat rows = null;
        MatOfRect2d boxesMat = null;
        MatOfFloat scoresMat = null;
        MatOfInt indicesMat = null;

        try {
            synchronized (net) {
                net.setInput(blob);
                output = net.forward();
            }

            // Expected YOLOv8 ONNX layout: [1, 84, N] -> transpose to [N, 84].
            int attributes = output.size(1);
            int numCandidates = output.size(2);
            reshaped = output.reshape(1, attributes);
            rows = reshaped.t();

            int totalElements = rows.rows() * rows.cols();
            float[] buffer = new float[totalElements];
            rows.get(0, 0, buffer);

            List<Rect2d> boxes = new ArrayList<>();
            List<Float> scores = new ArrayList<>();
            List<Integer> classIds = new ArrayList<>();

            for (int i = 0; i < numCandidates; i++) {
                int offset = i * attributes;
                int bestClassId = -1;
                float bestScore = 0.0f;
                for (int c = 4; c < attributes; c++) {
                    float score = buffer[offset + c];
                    if (score > bestScore) {
                        bestScore = score;
                        bestClassId = c - 4;
                    }
                }
                if (bestScore < confidenceThreshold) {
                    continue;
                }

                double cx = buffer[offset] * xScale;
                double cy = buffer[offset + 1] * yScale;
                double w = buffer[offset + 2] * xScale;
                double h = buffer[offset + 3] * yScale;
                double left = Math.max(0.0, cx - w / 2.0);
                double top = Math.max(0.0, cy - h / 2.0);
                double clampedW = Math.min(frameWidth - left, w);
                double clampedH = Math.min(frameHeight - top, h);

                boxes.add(new Rect2d(left, top, clampedW, clampedH));
                scores.add(bestScore);
                classIds.add(bestClassId);
            }

            if (boxes.isEmpty()) {
                return List.of();
            }

            boxesMat = new MatOfRect2d();
            boxesMat.fromList(boxes);
            scoresMat = new MatOfFloat();
            scoresMat.fromList(scores);
            indicesMat = new MatOfInt();

            Dnn.NMSBoxes(
                    boxesMat,
                    scoresMat,
                    (float) confidenceThreshold,
                    (float) nmsThreshold,
                    indicesMat);

            List<Detection> detections = new ArrayList<>();
            for (int idx : indicesMat.toArray()) {
                Rect2d box = boxes.get(idx);
                double conf = Math.round(scores.get(idx) * 10000.0) / 10000.0;
                detections.add(
                        new Detection(
                                CocoClasses.getName(classIds.get(idx)),
                                conf,
                                box.x,
                                box.y,
                                box.x + box.width,
                                box.y + box.height));
            }
            return detections;
        } finally {
            blob.release();
            if (output != null) output.release();
            if (reshaped != null) reshaped.release();
            if (rows != null) rows.release();
            if (boxesMat != null) boxesMat.release();
            if (scoresMat != null) scoresMat.release();
            if (indicesMat != null) indicesMat.release();
        }
    }
}
