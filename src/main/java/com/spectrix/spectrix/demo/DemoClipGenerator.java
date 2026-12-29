package com.spectrix.spectrix.demo;

import com.spectrix.spectrix.config.VisionNProperties;
import com.spectrix.spectrix.detection.DetectionPipeline;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.opencv.core.CvType;
import org.opencv.core.Mat;
import org.opencv.core.Point;
import org.opencv.core.Scalar;
import org.opencv.core.Size;
import org.opencv.imgproc.Imgproc;
import org.opencv.videoio.VideoWriter;
import org.springframework.stereotype.Component;

/**
 * Generates three short synthetic CCTV-style MP4 clips using OpenCV (Java)
 * for offline hackathon demos covering restricted-zone intrusion, loitering,
 * and object removal.
 */
@Component
public class DemoClipGenerator {

    private final VisionNProperties properties;

    public DemoClipGenerator(VisionNProperties properties) {
        this.properties = properties;
    }

    public Map<String, String> generateSampleClips() {
        DetectionPipeline.ensureOpenCvLoaded();
        Path clipsDir = Path.of(properties.getStorage().getClipsDir()).toAbsolutePath().normalize();
        try {
            Files.createDirectories(clipsDir);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to create clips directory: " + clipsDir, e);
        }

        int width = 640;
        int height = 360;
        int fps = 15;
        int fourcc = VideoWriter.fourcc('m', 'p', '4', 'v');

        Path restricted = clipsDir.resolve("demo_restricted_zone.mp4");
        Path loitering = clipsDir.resolve("demo_loitering.mp4");
        Path objectRemoved = clipsDir.resolve("demo_object_removed.mp4");

        // 1) Restricted zone intrusion: red silhouette walks into right-side vault zone.
        VideoWriter w1 = new VideoWriter(restricted.toString(), fourcc, fps, new Size(width, height));
        try {
            for (int i = 0; i < fps * 5; i++) {
                Mat frame = new Mat(height, width, CvType.CV_8UC3, new Scalar(30, 30, 30));
                Imgproc.rectangle(frame, new Point(360, 110), new Point(610, 320), new Scalar(0, 0, 110), 2);
                int px = (int) (80 + ((double) i / (fps * 5)) * 410);
                Imgproc.rectangle(frame, new Point(px, 145), new Point(px + 48, 295), new Scalar(0, 0, 245), -1);
                drawChrome(frame, "CAM-DEMO-01 VAULT", i, fps, height, width);
                w1.write(frame);
                frame.release();
            }
        } finally {
            w1.release();
        }

        // 2) Loitering: green silhouette remains inside center lobby zone for 6 seconds.
        VideoWriter w2 = new VideoWriter(loitering.toString(), fourcc, fps, new Size(width, height));
        try {
            for (int i = 0; i < fps * 6; i++) {
                Mat frame = new Mat(height, width, CvType.CV_8UC3, new Scalar(34, 34, 34));
                Imgproc.rectangle(frame, new Point(210, 100), new Point(450, 320), new Scalar(0, 120, 180), 2);
                int sway = (int) (10 * Math.sin(i / 6.0));
                Imgproc.rectangle(frame, new Point(300 + sway, 140), new Point(350 + sway, 295), new Scalar(0, 230, 40), -1);
                drawChrome(frame, "CAM-DEMO-02 LOBBY", i, fps, height, width);
                w2.write(frame);
                frame.release();
            }
        } finally {
            w2.release();
        }

        // 3) Object removed: blue backpack sits inside locker zone for 2s, then disappears for 4s.
        VideoWriter w3 = new VideoWriter(objectRemoved.toString(), fourcc, fps, new Size(width, height));
        try {
            for (int i = 0; i < fps * 6; i++) {
                Mat frame = new Mat(height, width, CvType.CV_8UC3, new Scalar(28, 28, 28));
                Imgproc.rectangle(frame, new Point(220, 160), new Point(420, 300), new Scalar(180, 140, 0), 2);
                if (i < fps * 2) {
                    Imgproc.rectangle(frame, new Point(285, 195), new Point(355, 270), new Scalar(245, 70, 0), -1);
                }
                drawChrome(frame, "CAM-DEMO-03 LOCKERS", i, fps, height, width);
                w3.write(frame);
                frame.release();
            }
        } finally {
            w3.release();
        }

        Path cwd = Path.of("").toAbsolutePath().normalize();
        Map<String, String> out = new LinkedHashMap<>();
        out.put("restricted_zone", relativize(cwd, restricted));
        out.put("loitering", relativize(cwd, loitering));
        out.put("object_removed", relativize(cwd, objectRemoved));
        return out;
    }

    private static void drawChrome(
            Mat frame, String label, int frameIdx, int fps, int height, int width) {
        double elapsed = (double) frameIdx / fps;
        Imgproc.line(
                frame,
                new Point(0, height * 0.78),
                new Point(width, height * 0.78),
                new Scalar(55, 55, 55),
                1);
        Imgproc.putText(
                frame,
                String.format(Locale.ROOT, "%s  |  SYNTHETIC DEMO FEED  |  t=%04.1fs", label, elapsed),
                new Point(14, 24),
                Imgproc.FONT_HERSHEY_SIMPLEX,
                0.50,
                new Scalar(210, 210, 210),
                1,
                Imgproc.LINE_AA);
    }

    private static String relativize(Path cwd, Path target) {
        Path abs = target.toAbsolutePath().normalize();
        if (abs.startsWith(cwd)) {
            return cwd.relativize(abs).toString().replace('\\', '/');
        }
        return abs.toString().replace('\\', '/');
    }
}
