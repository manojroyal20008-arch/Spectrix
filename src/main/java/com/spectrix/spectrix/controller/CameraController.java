package com.spectrix.spectrix.controller;

import com.spectrix.spectrix.dto.ApiResponse;
import com.spectrix.spectrix.dto.CameraDtos;
import com.spectrix.spectrix.service.AuthService;
import com.spectrix.spectrix.service.CameraService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoints for registering and managing CCTV camera feeds. */
@RestController
@RequestMapping("/api/cameras")
public class CameraController {

    private final CameraService cameraService;
    private final AuthService authService;

    public CameraController(CameraService cameraService, AuthService authService) {
        this.cameraService = cameraService;
        this.authService = authService;
    }

    @GetMapping
    public ApiResponse<CameraDtos.CameraListResponse> listCameras(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "100") int limit,
            @RequestParam(defaultValue = "0") int offset,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authHeader) {
        authService.resolveOptional(authHeader);
        int safeLimit = Math.max(1, Math.min(limit, 500));
        int safeOffset = Math.max(0, offset);
        return ApiResponse.ok(
                "Cameras retrieved successfully.",
                cameraService.listCameras(status, safeLimit, safeOffset));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<CameraDtos.CameraResponse>> registerCamera(
            @Valid @RequestBody CameraDtos.CameraCreateRequest request,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authHeader) {
        authService.resolveOptional(authHeader);
        CameraDtos.CameraResponse created = cameraService.createCamera(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Camera registered successfully.", created));
    }

    @GetMapping("/{cameraId}")
    public ApiResponse<CameraDtos.CameraResponse> getCamera(
            @PathVariable String cameraId,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authHeader) {
        authService.resolveOptional(authHeader);
        return ApiResponse.ok("Camera retrieved successfully.", cameraService.getCamera(cameraId));
    }

    @PatchMapping("/{cameraId}")
    public ApiResponse<CameraDtos.CameraResponse> updateCamera(
            @PathVariable String cameraId,
            @Valid @RequestBody CameraDtos.CameraUpdateRequest request,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authHeader) {
        authService.resolveOptional(authHeader);
        return ApiResponse.ok(
                "Camera updated successfully.", cameraService.updateCamera(cameraId, request));
    }
}
