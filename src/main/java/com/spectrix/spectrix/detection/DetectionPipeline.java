package com.spectrix.spectrix.detection;

import com.spectrix.spectrix.config.VisionNProperties;
import com.spectrix.spectrix.dto.CameraDtos;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import nu.pattern.OpenCV;
import org.opencv.core.Mat;
import org.opencv.core.MatOfPoint;
import org.opencv.core.Point;
import org.opencv.core.Scalar;
import org.opencv.core.Size;
import org.opencv.imgcodecs.Imgcodecs;
import org.opencv.imgproc.Imgproc;
import org.opencv.videoio.VideoCapture;
import org.opencv.videoio.VideoWriter;
import org.opencv.videoio.Videoio;
import org.springframework.stereotype.Component;

/**
 * End-to-end OpenCV (Java) detection pipeline:
 * {@code VideoCapture -> ObjectDetector -> SimpleTracker -> RuleEngine -> saved JPG & MP4 evidence}.
 */
@Component
public class DetectionPipeline {

    private static final DateTimeFormatter FILE_STAMP =
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss_SSS").withZone(ZoneOffset.UTC);

    private static volatile boolean openCvLoaded = false;

    private final VisionNProperties properties;

    public DetectionPipeline(VisionNProperties properties) {
        this.properties = properties;
    }

    public static synchronized void ensureOpenCvLoaded() {
        if (!openCvLoaded) {
            OpenCV.loadLocally();
            openCvLoaded = true;
        }
    }

    public static final class SavedEvent {
        private final RuleEngine.RuleEvent event;
        private final String framePath;
        private String clipPath;

        public SavedEvent(RuleEngine.RuleEvent event, String framePath, String clipPath) {
            this.event = event;
            this.framePath = framePath;
            this.clipPath = clipPath;
        }

        public RuleEngine.RuleEvent event() {
            return event;
        }

        public String framePath() {
            return framePath;
        }

        public String clipPath() {
            return clipPath;
        }

        void setClipPath(String clipPath) {
            this.clipPath = clipPath;
        }
    }

    public record PipelineResult(
            String sourceUsed,
            String detectorBackend,
            int framesRead,
            int framesAnalyzed,
            int rawDetectionsCount,
            List<SavedEvent> events) {}

    private static final class PendingClip {
        final SavedEvent savedEvent;
        final Path outputPath;
        final List<Mat> frames;

        PendingClip(SavedEvent savedEvent, Path outputPath, List<Mat> frames) {
            this.savedEvent = savedEvent;
            this.outputPath = outputPath;
            this.frames = frames;
        }
    }

    public PipelineResult run(
            String cameraId,
            String source,
            CameraDtos.CameraRuleConfig cameraRuleConfig,
            CameraDtos.CameraRuleConfig ruleOverride,
            Integer frameStrideOverride,
            Integer maxFramesOverride,
            boolean saveClip,
            Boolean useMockOverride) {
        ensureOpenCvLoaded();

        Path eventsDir = Path.of(properties.getStorage().getEventsDir()).toAbsolutePath().normalize();
        try {
            Files.createDirectories(eventsDir);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to create events directory: " + eventsDir, e);
        }

        String resolvedSource = resolveSource(source);
        RuleEngine.RuleConfig ruleConfig =
                RuleEngine.RuleConfig.merge(cameraRuleConfig, ruleOverride, properties);

        int stride = frameStrideOverride != null
                ? frameStrideOverride
                : properties.getDetection().getFrameSampleStride();
        int maxFrames = maxFramesOverride != null
                ? maxFramesOverride
                : properties.getDetection().getMaxFramesPerRun();
        boolean useMock = useMockOverride != null
                ? useMockOverride
                : properties.getDetection().isMockDefault();

        ObjectDetector detector = useMock
                ? new MockColorBlobDetector()
                : new YoloOnnxDetector(
                        properties.getDetection().getYoloModelPath(),
                        ruleConfig.confidenceThreshold(),
                        properties.getDetection().getNmsThreshold(),
                        properties.getDetection().getInputSize());

        SimpleTracker tracker = new SimpleTracker();
        RuleEngine ruleEngine = new RuleEngine(cameraId, ruleConfig);

        VideoCapture capture = new VideoCapture(resolvedSource);
        if (!capture.isOpened()) {
            throw new IllegalStateException("OpenCV failed to open video source: " + resolvedSource);
        }

        double fps = capture.get(Videoio.CAP_PROP_FPS);
        if (fps <= 0.0 || fps > 120.0) {
            fps = 25.0;
        }

        int clipTotalFrames = Math.max(10, (int) (properties.getDetection().getEventClipSeconds() * fps));
        int preEventMax = Math.max(5, clipTotalFrames / 2);
        Deque<Mat> preBuffer = new ArrayDeque<>(preEventMax);
        List<PendingClip> pendingClips = new ArrayList<>();
        List<SavedEvent> savedEvents = new ArrayList<>();

        int framesRead = 0;
        int framesAnalyzed = 0;
        int rawDetections = 0;
        int width = 0;
        int height = 0;
        Instant baseTime = Instant.now();

        Mat frame = new Mat();
        try {
            while (framesRead < maxFrames && capture.read(frame) && !frame.empty()) {
                if (width == 0 || height == 0) {
                    width = frame.cols();
                    height = frame.rows();
                }

                if (saveClip) {
                    if (preBuffer.size() >= preEventMax) {
                        preBuffer.removeFirst().release();
                    }
                    preBuffer.addLast(frame.clone());

                    List<PendingClip> completed = new ArrayList<>();
                    for (PendingClip pending : pendingClips) {
                        pending.frames.add(frame.clone());
                        if (pending.frames.size() >= clipTotalFrames) {
                            String clipPath = writeClip(pending.frames, pending.outputPath, fps, width, height);
                            pending.savedEvent.setClipPath(clipPath);
                            releaseFrames(pending.frames);
                            completed.add(pending);
                        }
                    }
                    pendingClips.removeAll(completed);
                }

                double videoTimestampSec = framesRead / fps;
                framesRead++;

                if ((framesRead - 1) % stride != 0) {
                    continue;
                }

                framesAnalyzed++;
                List<Detection> detections = detector.detect(frame);
                rawDetections += detections.size();

                List<SimpleTracker.TrackedObject> tracked = tracker.update(detections, videoTimestampSec);
                Instant wallTime = baseTime.plusMillis((long) (videoTimestampSec * 1000.0));

                // Alerts are emitted ONLY when RuleEngine conditions are satisfied.
                List<RuleEngine.RuleEvent> events =
                        ruleEngine.evaluate(tracked, videoTimestampSec, wallTime, width, height);

                for (int i = 0; i < events.size(); i++) {
                    RuleEngine.RuleEvent event = events.get(i);
                    String stem = cameraId + "_" + event.ruleName() + "_" + FILE_STAMP.format(wallTime) + "_" + i;
                    Path frameFile = eventsDir.resolve(stem + ".jpg");

                    Mat annotated = annotateFrame(frame, event, detections, ruleConfig);
                    Imgcodecs.imwrite(frameFile.toString(), annotated);
                    annotated.release();

                    SavedEvent saved = new SavedEvent(event, toRelativePath(frameFile), null);
                    savedEvents.add(saved);

                    if (saveClip) {
                        List<Mat> clipFrames = new ArrayList<>(preBuffer.size() + 16);
                        for (Mat buffered : preBuffer) {
                            clipFrames.add(buffered.clone());
                        }
                        pendingClips.add(new PendingClip(saved, eventsDir.resolve(stem + ".mp4"), clipFrames));
                    }
                }
            }
        } finally {
            frame.release();
            capture.release();
            for (PendingClip pending : pendingClips) {
                String clipPath = writeClip(pending.frames, pending.outputPath, fps, width, height);
                pending.savedEvent.setClipPath(clipPath);
                releaseFrames(pending.frames);
            }
            for (Mat buffered : preBuffer) {
                buffered.release();
            }
        }

        String displaySource = isStreamUrl(resolvedSource)
                ? resolvedSource
                : toRelativePath(Path.of(resolvedSource));

        return new PipelineResult(
                displaySource, detector.name(), framesRead, framesAnalyzed, rawDetections, savedEvents);
    }

    private static Mat annotateFrame(
            Mat frame,
            RuleEngine.RuleEvent event,
            List<Detection> detections,
            RuleEngine.RuleConfig ruleConfig) {
        Mat annotated = frame.clone();
        int width = annotated.cols();
        int height = annotated.rows();

        drawZones(annotated, ruleConfig.restrictedZones(), new Scalar(0, 0, 255), "RESTRICTED", width, height);
        drawZones(annotated, ruleConfig.loiteringZones(), new Scalar(0, 165, 255), "LOITERING", width, height);
        drawZones(annotated, ruleConfig.monitoredObjectZones(), new Scalar(255, 200, 0), "OBJECT ZONE", width, height);

        for (Detection det : detections) {
            Point p1 = new Point(det.x1(), det.y1());
            Point p2 = new Point(det.x2(), det.y2());
            Imgproc.rectangle(annotated, p1, p2, new Scalar(0, 255, 0), 2);
            String label = String.format(Locale.ROOT, "%s %.2f", det.className(), det.confidence());
            Imgproc.putText(
                    annotated,
                    label,
                    new Point(det.x1(), Math.max(16, det.y1() - 5)),
                    Imgproc.FONT_HERSHEY_SIMPLEX,
                    0.48,
                    new Scalar(0, 255, 0),
                    1,
                    Imgproc.LINE_AA);
        }

        if (event.bbox() != null && event.bbox().length == 4) {
            Imgproc.rectangle(
                    annotated,
                    new Point(event.bbox()[0], event.bbox()[1]),
                    new Point(event.bbox()[2], event.bbox()[3]),
                    new Scalar(0, 0, 255),
                    3);
        }

        // Top banner emphasizing that AI alerts are NOT auto-confirmed.
        Imgproc.rectangle(annotated, new Point(0, 0), new Point(width, 54), new Scalar(20, 20, 20), -1);
        String header = String.format(
                Locale.ROOT,
                "VisionN | %s | %s (%.2f)",
                event.cameraId(),
                event.eventType(),
                event.confidenceScore());
        Imgproc.putText(
                annotated, header, new Point(12, 22), Imgproc.FONT_HERSHEY_SIMPLEX, 0.56,
                new Scalar(255, 255, 255), 1, Imgproc.LINE_AA);
        Imgproc.putText(
                annotated,
                "STATUS: Potential Event - Awaiting Human Verification",
                new Point(12, 44),
                Imgproc.FONT_HERSHEY_SIMPLEX,
                0.50,
                new Scalar(0, 215, 255),
                1,
                Imgproc.LINE_AA);

        return annotated;
    }

    private static void drawZones(
            Mat canvas, List<Zone> zones, Scalar color, String prefix, int width, int height) {
        for (Zone zone : zones) {
            List<double[]> pts = zone.toPixelPoints(width, height);
            Point[] polyPts = new Point[pts.size()];
            for (int i = 0; i < pts.size(); i++) {
                polyPts[i] = new Point(pts.get(i)[0], pts.get(i)[1]);
            }
            MatOfPoint mop = new MatOfPoint(polyPts);
            Imgproc.polylines(canvas, List.of(mop), true, color, 2);
            Imgproc.putText(
                    canvas,
                    prefix + ": " + zone.name(),
                    new Point(polyPts[0].x, Math.max(18, polyPts[0].y - 6)),
                    Imgproc.FONT_HERSHEY_SIMPLEX,
                    0.48,
                    color,
                    1,
                    Imgproc.LINE_AA);
            mop.release();
        }
    }

    private static String writeClip(
            List<Mat> frames, Path outputPath, double fps, int width, int height) {
        if (frames.isEmpty() || width <= 0 || height <= 0) {
            return null;
        }
        int fourcc = VideoWriter.fourcc('m', 'p', '4', 'v');
        VideoWriter writer = new VideoWriter(outputPath.toString(), fourcc, Math.max(fps, 1.0), new Size(width, height));
        if (!writer.isOpened()) {
            return null;
        }
        try {
            for (Mat f : frames) {
                writer.write(f);
            }
        } finally {
            writer.release();
        }
        return toRelativePath(outputPath);
    }

    private static void releaseFrames(List<Mat> frames) {
        for (Mat f : frames) {
            f.release();
        }
        frames.clear();
    }

    private static boolean isStreamUrl(String source) {
        String lower = source.toLowerCase(Locale.ROOT);
        return lower.startsWith("rtsp://")
                || lower.startsWith("rtsps://")
                || lower.startsWith("http://")
                || lower.startsWith("https://");
    }

    private static String resolveSource(String source) {
        if (isStreamUrl(source)) {
            return source;
        }
        Path path = Path.of(source);
        if (!path.isAbsolute()) {
            path = path.toAbsolutePath().normalize();
        }
        if (!Files.exists(path)) {
            throw new IllegalArgumentException("Video source file not found: " + path);
        }
        return path.toString();
    }

    private static String toRelativePath(Path path) {
        Path cwd = Path.of("").toAbsolutePath().normalize();
        Path abs = path.toAbsolutePath().normalize();
        if (abs.startsWith(cwd)) {
            return cwd.relativize(abs).toString().replace('\\', '/');
        }
        return abs.toString().replace('\\', '/');
    }
}
