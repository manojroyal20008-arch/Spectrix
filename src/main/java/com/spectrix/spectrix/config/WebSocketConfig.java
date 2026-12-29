package com.spectrix.spectrix.config;

import com.spectrix.spectrix.service.AlertWebSocketHandler;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * Registers the real-time WebSocket endpoint ({@code /ws/alerts}) so future
 * dashboards receive alert creation and human-review updates immediately.
 */
@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {

    private final AlertWebSocketHandler alertWebSocketHandler;
    private final VisionNProperties properties;

    public WebSocketConfig(
            AlertWebSocketHandler alertWebSocketHandler,
            VisionNProperties properties) {
        this.alertWebSocketHandler = alertWebSocketHandler;
        this.properties = properties;
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(alertWebSocketHandler, "/ws/alerts")
                .setAllowedOrigins(properties.getCorsOrigins().toArray(String[]::new));
    }
}
