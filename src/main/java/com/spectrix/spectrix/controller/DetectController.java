package com.spectrix.spectrix.controller;

import com.spectrix.spectrix.demo.DemoClipGenerator;
import com.spectrix.spectrix.dto.ApiResponse;
import com.spectrix.spectrix.dto.DetectDtos;
import com.spectrix.spectrix.service.AuthService;
import com.spectrix.spectrix.service.DetectionService;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoints to trigger AI detection and generate optional synthetic demo clips. */
@RestController
@RequestMapping("/api/detect")
public class DetectController {

    private final DetectionService detectionService;
    private final DemoClipGenerator demoClipGenerator;
    private final AuthService authService;

    public DetectController(
            DetectionService detectionService,
            DemoClipGenerator demoClipGenerator,
            AuthService authService) {
        this.detectionService = detectionService;
        this.demoClipGenerator = demoClipGenerator;
        this.authService = authService;
    }

    @PostMapping
    public ApiResponse<DetectDtos.DetectResponse> triggerDetection(
            @Valid @RequestBody DetectDtos.DetectRequest request,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authHeader) {
        authService.resolveOptional(authHeader);
        return ApiResponse.ok(
                "Detection analysis completed.", detectionService.triggerDetection(request));
    }

    /** Generates 3 synthetic CCTV MP4 clips inside {@code uploads/clips/} for offline demos. */
    @PostMapping("/demo-clips")
    public ApiResponse<Map<String, String>> generateDemoClips(
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authHeader) {
        authService.resolveOptional(authHeader);
        return ApiResponse.ok(
                "Synthetic demo clips generated successfully.",
                demoClipGenerator.generateSampleClips());
    }
}
