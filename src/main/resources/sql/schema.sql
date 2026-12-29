-- ============================================================================
-- VisionN MySQL Schema Reference (matches JPA entities in com.spectrix.spectrix.model)
-- Hibernate ddl-auto=update creates these automatically on startup.
-- ============================================================================

CREATE DATABASE IF NOT EXISTS visionn
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE visionn;

CREATE TABLE IF NOT EXISTS cameras (
    id              VARCHAR(64)  NOT NULL,
    name            VARCHAR(120) NOT NULL,
    location        VARCHAR(255) NOT NULL,
    source_url      VARCHAR(512) NOT NULL,
    status          VARCHAR(32)  NOT NULL DEFAULT 'Active',
    rule_config     JSON         NULL,
    created_at      TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at      TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    INDEX idx_cameras_status (status)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS operators (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    username        VARCHAR(64)  NOT NULL,
    full_name       VARCHAR(120) NOT NULL,
    email           VARCHAR(255) NOT NULL,
    password_hash   VARCHAR(255) NOT NULL,
    role            VARCHAR(32)  NOT NULL DEFAULT 'operator',
    is_active       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    UNIQUE KEY uq_operators_username (username),
    UNIQUE KEY uq_operators_email (email)
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS alerts (
    id                BIGINT       NOT NULL AUTO_INCREMENT,
    camera_id         VARCHAR(64)  NOT NULL,
    event_timestamp   TIMESTAMP(6) NOT NULL,
    event_type        VARCHAR(64)  NOT NULL,
    rule_name         VARCHAR(64)  NOT NULL,
    confidence_score  DOUBLE       NOT NULL,
    frame_path        VARCHAR(512) NULL,
    clip_path         VARCHAR(512) NULL,
    status            VARCHAR(64)  NOT NULL DEFAULT 'Potential Event',
    event_metadata    JSON         NULL,
    created_at        TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at        TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    INDEX idx_alerts_camera_id (camera_id),
    INDEX idx_alerts_status (status),
    INDEX idx_alerts_event_type (event_type),
    INDEX idx_alerts_updated_at (updated_at),
    CONSTRAINT fk_alerts_camera FOREIGN KEY (camera_id) REFERENCES cameras (id) ON DELETE CASCADE
) ENGINE=InnoDB;

CREATE TABLE IF NOT EXISTS reviews (
    id               BIGINT       NOT NULL AUTO_INCREMENT,
    alert_id         BIGINT       NOT NULL,
    operator_id      BIGINT       NULL,
    operator_name    VARCHAR(120) NULL,
    previous_status  VARCHAR(64)  NOT NULL,
    new_status       VARCHAR(64)  NOT NULL,
    notes            TEXT         NULL,
    reviewed_at      TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    INDEX idx_reviews_alert_id (alert_id),
    INDEX idx_reviews_reviewed_at (reviewed_at),
    CONSTRAINT fk_reviews_alert FOREIGN KEY (alert_id) REFERENCES alerts (id) ON DELETE CASCADE,
    CONSTRAINT fk_reviews_operator FOREIGN KEY (operator_id) REFERENCES operators (id) ON DELETE SET NULL
) ENGINE=InnoDB;
