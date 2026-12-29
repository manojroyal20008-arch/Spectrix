package com.spectrix.spectrix.repository;

import com.spectrix.spectrix.model.Camera;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CameraRepository extends JpaRepository<Camera, String> {
    Page<Camera> findByStatus(String status, Pageable pageable);
}
