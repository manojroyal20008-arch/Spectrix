package com.spectrix.spectrix.service;

import com.spectrix.spectrix.detection.DetectionPipeline;
import com.spectrix.spectrix.dto.AlertDtos;
import com.spectrix.spectrix.dto.CameraDtos;
import com.spectrix.spectrix.dto.DetectDtos;
import com.spectrix.spectrix.model.Alert;
import com.spectrix.spectrix.model.Camera;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;

/** Connects the OpenCV (Java) + YOLO ONNX detection pipeline to persisted alerts and WebSockets. */
@Service
public class DetectionService {

    private final CameraService cameraService;
    private final DetectionPipeline detectionPipeline;
    private final AlertService alertService;
    private final AlertWebSocketHandler webSocketHandler;

    public DetectionService(
            CameraService cameraService,
            DetectionPipeline detectionPipeline,
            AlertService alertService,
            AlertWebSocketHandler webSocketHandler) {
        this.cameraService = cameraService;
        this.detectionPipeline = detectionPipeline;
        this.alertService = alertService;
        this.webSocketHandler = webSocketHandler;
    }

    public DetectDtos.DetectResponse triggerDetection(DetectDtos.DetectRequest request) {
        Camera camera = cameraService.getEntity(request.cameraId());
        CameraDtos.CameraRuleConfig cameraRuleConfig =
                cameraService.deserializeRuleConfig(camera.getRuleConfigJson());
        String source = (request.videoPath() != null && !request.videoPath().isBlank())
                ? request.videoPath().trim()
                : camera.getSourceUrl();
        boolean saveClip = request.saveClip() == null || request.saveClip();

        DetectionPipeline.PipelineResult result = detectionPipeline.run(
                camera.getId(),
                source,
                cameraRuleConfig,
                request.ruleOverride(),
                request.frameStride(),
                request.maxFrames(),
                saveClip,
                request.useMockDetector());

        List<AlertDtos.AlertSummaryResponse> created = new ArrayList<>();
        for (DetectionPipeline.SavedEvent savedEvent : result.events()) {
            Alert alert = alertService.createAlertFromEvent(camera, savedEvent);
            AlertDtos.AlertSummaryResponse summary = alertService.toSummary(alert);
            created.add(summary);
            webSocketHandler.broadcast("alert_created", summary);
        }

        return new DetectDtos.DetectResponse(
                camera.getId(),
                result.sourceUsed(),
                result.detectorBackend(),
                result.framesRead(),
                result.framesAnalyzed(),
                result.rawDetectionsCount(),
                result.events().size(),
                created,
                "Object detection alone does not prove theft. Every alert passed through the "
                        + "activity rule layer and was saved as 'Potential Event' awaiting human review.");
    }
}
