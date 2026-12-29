package com.spectrix.spectrix.service;

import com.spectrix.spectrix.dto.CameraDtos;
import com.spectrix.spectrix.model.Camera;
import com.spectrix.spectrix.model.CameraStatus;
import com.spectrix.spectrix.repository.CameraRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/** Business logic for registering, querying, and updating CCTV camera feeds. */
@Service
public class CameraService {

    private final CameraRepository cameraRepository;
    private final ObjectMapper objectMapper;

    public CameraService(CameraRepository cameraRepository, ObjectMapper objectMapper) {
        this.cameraRepository = cameraRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public CameraDtos.CameraListResponse listCameras(String status, int limit, int offset) {
        int pageIndex = offset / Math.max(limit, 1);
        PageRequest pageable = PageRequest.of(pageIndex, limit, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Camera> page = (status != null && !status.isBlank())
                ? cameraRepository.findByStatus(status.trim(), pageable)
                : cameraRepository.findAll(pageable);

        return new CameraDtos.CameraListResponse(
                page.getContent().stream().map(this::toResponse).toList(),
                page.getTotalElements());
    }

    @Transactional(readOnly = true)
    public Camera getEntity(String cameraId) {
        return cameraRepository
                .findById(cameraId)
                .orElseThrow(() -> new ApiExceptions.NotFoundException("Camera '" + cameraId + "' was not found."));
    }

    @Transactional(readOnly = true)
    public CameraDtos.CameraResponse getCamera(String cameraId) {
        return toResponse(getEntity(cameraId));
    }

    @Transactional
    public CameraDtos.CameraResponse createCamera(CameraDtos.CameraCreateRequest request) {
        if (cameraRepository.existsById(request.id())) {
            throw new ApiExceptions.ConflictException("Camera with ID '" + request.id() + "' already exists.");
        }
        Camera camera = new Camera();
        camera.setId(request.id());
        camera.setName(request.name());
        camera.setLocation(request.location());
        camera.setSourceUrl(request.sourceUrl());
        camera.setStatus(request.status() != null ? request.status().getLabel() : CameraStatus.ACTIVE.getLabel());
        camera.setRuleConfigJson(serializeRuleConfig(request.ruleConfig()));
        return toResponse(cameraRepository.save(camera));
    }

    @Transactional
    public CameraDtos.CameraResponse updateCamera(
            String cameraId, CameraDtos.CameraUpdateRequest request) {
        Camera camera = getEntity(cameraId);
        if (request.name() != null && !request.name().isBlank()) {
            camera.setName(request.name());
        }
        if (request.location() != null && !request.location().isBlank()) {
            camera.setLocation(request.location());
        }
        if (request.sourceUrl() != null && !request.sourceUrl().isBlank()) {
            camera.setSourceUrl(request.sourceUrl());
        }
        if (request.status() != null) {
            camera.setStatus(request.status().getLabel());
        }
        if (request.ruleConfig() != null) {
            camera.setRuleConfigJson(serializeRuleConfig(request.ruleConfig()));
        }
        return toResponse(cameraRepository.save(camera));
    }

    public CameraDtos.CameraRuleConfig deserializeRuleConfig(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        return objectMapper.readValue(json, CameraDtos.CameraRuleConfig.class);
    }

    private String serializeRuleConfig(CameraDtos.CameraRuleConfig cfg) {
        if (cfg == null) {
            return null;
        }
        return objectMapper.writeValueAsString(cfg);
    }

    public CameraDtos.CameraResponse toResponse(Camera camera) {
        return new CameraDtos.CameraResponse(
                camera.getId(),
                camera.getName(),
                camera.getLocation(),
                camera.getSourceUrl(),
                camera.getStatus(),
                deserializeRuleConfig(camera.getRuleConfigJson()),
                camera.getCreatedAt(),
                camera.getUpdatedAt());
    }
}
