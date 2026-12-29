package com.spectrix.spectrix.controller;

import com.spectrix.spectrix.config.VisionNProperties;
import com.spectrix.spectrix.dto.ApiResponse;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Lightweight JSON liveness and stack metadata endpoint. */
@RestController
@RequestMapping("/api/health")
public class HealthController {

    private final VisionNProperties properties;
    private final DataSource dataSource;

    public HealthController(VisionNProperties properties, DataSource dataSource) {
        this.properties = properties;
        this.dataSource = dataSource;
    }

    @GetMapping
    public ApiResponse<Map<String, Object>> health() {
        String dbProduct = "unknown";
        try (var conn = dataSource.getConnection()) {
            dbProduct = conn.getMetaData().getDatabaseProductName();
        } catch (Exception ignored) {
            dbProduct = "unavailable";
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("service", properties.getAppName());
        data.put("version", properties.getVersion());
        data.put("stack", "Java 21 + Spring Boot + OpenCV + YOLOv8 ONNX");
        data.put("database", dbProduct);
        data.put("auth_required", properties.getAuth().isRequired());
        data.put("human_in_the_loop_enforced", true);
        data.put("server_time", Instant.now().toString());
        return ApiResponse.ok("VisionN backend is running.", data);
    }
}
