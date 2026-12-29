package com.spectrix.spectrix.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Strongly-typed configuration bound from {@code visionn.*} properties and
 * environment variables.
 */
@Configuration
@ConfigurationProperties(prefix = "visionn")
public class VisionNProperties {

    private String appName = "VisionN Surveillance Backend API";
    private String version = "1.0.0";
    private List<String> corsOrigins = List.of(
            "http://localhost:3000",
            "http://127.0.0.1:3000",
            "http://localhost:5173",
            "http://127.0.0.1:5173",
            "http://localhost:5500",
            "http://127.0.0.1:5500");
    private Storage storage = new Storage();
    private Detection detection = new Detection();
    private Rules rules = new Rules();
    private Auth auth = new Auth();

    public String getAppName() {
        return appName;
    }

    public void setAppName(String appName) {
        this.appName = appName;
    }

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    public List<String> getCorsOrigins() {
        return corsOrigins;
    }

    public void setCorsOrigins(List<String> corsOrigins) {
        this.corsOrigins = corsOrigins;
    }

    public Storage getStorage() {
        return storage;
    }

    public void setStorage(Storage storage) {
        this.storage = storage;
    }

    public Detection getDetection() {
        return detection;
    }

    public void setDetection(Detection detection) {
        this.detection = detection;
    }

    public Rules getRules() {
        return rules;
    }

    public void setRules(Rules rules) {
        this.rules = rules;
    }

    public Auth getAuth() {
        return auth;
    }

    public void setAuth(Auth auth) {
        this.auth = auth;
    }

    public static class Storage {
        private String uploadsDir = "uploads";
        private String clipsDir = "uploads/clips";
        private String eventsDir = "uploads/events";

        public String getUploadsDir() {
            return uploadsDir;
        }

        public void setUploadsDir(String uploadsDir) {
            this.uploadsDir = uploadsDir;
        }

        public String getClipsDir() {
            return clipsDir;
        }

        public void setClipsDir(String clipsDir) {
            this.clipsDir = clipsDir;
        }

        public String getEventsDir() {
            return eventsDir;
        }

        public void setEventsDir(String eventsDir) {
            this.eventsDir = eventsDir;
        }
    }

    public static class Detection {
        private String yoloModelPath = "models/yolov8n.onnx";
        private double confidenceThreshold = 0.35;
        private double nmsThreshold = 0.45;
        private int inputSize = 640;
        private int frameSampleStride = 5;
        private int maxFramesPerRun = 600;
        private double eventClipSeconds = 4.0;
        private boolean mockDefault = false;

        public String getYoloModelPath() {
            return yoloModelPath;
        }

        public void setYoloModelPath(String yoloModelPath) {
            this.yoloModelPath = yoloModelPath;
        }

        public double getConfidenceThreshold() {
            return confidenceThreshold;
        }

        public void setConfidenceThreshold(double confidenceThreshold) {
            this.confidenceThreshold = confidenceThreshold;
        }

        public double getNmsThreshold() {
            return nmsThreshold;
        }

        public void setNmsThreshold(double nmsThreshold) {
            this.nmsThreshold = nmsThreshold;
        }

        public int getInputSize() {
            return inputSize;
        }

        public void setInputSize(int inputSize) {
            this.inputSize = inputSize;
        }

        public int getFrameSampleStride() {
            return frameSampleStride;
        }

        public void setFrameSampleStride(int frameSampleStride) {
            this.frameSampleStride = frameSampleStride;
        }

        public int getMaxFramesPerRun() {
            return maxFramesPerRun;
        }

        public void setMaxFramesPerRun(int maxFramesPerRun) {
            this.maxFramesPerRun = maxFramesPerRun;
        }

        public double getEventClipSeconds() {
            return eventClipSeconds;
        }

        public void setEventClipSeconds(double eventClipSeconds) {
            this.eventClipSeconds = eventClipSeconds;
        }

        public boolean isMockDefault() {
            return mockDefault;
        }

        public void setMockDefault(boolean mockDefault) {
            this.mockDefault = mockDefault;
        }
    }

    public static class Rules {
        private double loiteringThresholdSeconds = 8.0;
        private double objectRemovalAbsenceSeconds = 3.0;
        private double alertCooldownSeconds = 10.0;
        private List<String> watchedObjectClasses =
                List.of("backpack", "handbag", "suitcase", "laptop", "cell phone");

        public double getLoiteringThresholdSeconds() {
            return loiteringThresholdSeconds;
        }

        public void setLoiteringThresholdSeconds(double loiteringThresholdSeconds) {
            this.loiteringThresholdSeconds = loiteringThresholdSeconds;
        }

        public double getObjectRemovalAbsenceSeconds() {
            return objectRemovalAbsenceSeconds;
        }

        public void setObjectRemovalAbsenceSeconds(double objectRemovalAbsenceSeconds) {
            this.objectRemovalAbsenceSeconds = objectRemovalAbsenceSeconds;
        }

        public double getAlertCooldownSeconds() {
            return alertCooldownSeconds;
        }

        public void setAlertCooldownSeconds(double alertCooldownSeconds) {
            this.alertCooldownSeconds = alertCooldownSeconds;
        }

        public List<String> getWatchedObjectClasses() {
            return watchedObjectClasses;
        }

        public void setWatchedObjectClasses(List<String> watchedObjectClasses) {
            this.watchedObjectClasses = watchedObjectClasses;
        }
    }

    public static class Auth {
        private boolean required = false;
        private String jwtSecret = "change-me-in-production-visionn-256bit-secret-key-2026";
        private int jwtExpireMinutes = 480;

        public boolean isRequired() {
            return required;
        }

        public void setRequired(boolean required) {
            this.required = required;
        }

        public String getJwtSecret() {
            return jwtSecret;
        }

        public void setJwtSecret(String jwtSecret) {
            this.jwtSecret = jwtSecret;
        }

        public int getJwtExpireMinutes() {
            return jwtExpireMinutes;
        }

        public void setJwtExpireMinutes(int jwtExpireMinutes) {
            this.jwtExpireMinutes = jwtExpireMinutes;
        }
    }
}
