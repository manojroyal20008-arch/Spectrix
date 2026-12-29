package com.spectrix.spectrix.repository;

import com.spectrix.spectrix.model.Alert;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AlertRepository
        extends JpaRepository<Alert, Long>, JpaSpecificationExecutor<Alert> {

    @EntityGraph(attributePaths = {"camera", "reviews"})
    @Query("SELECT a FROM Alert a WHERE a.id = :id")
    Optional<Alert> findDetailedById(@Param("id") Long id);

    @EntityGraph(attributePaths = {"camera"})
    Page<Alert> findByStatusIn(Collection<String> statuses, Pageable pageable);

    @EntityGraph(attributePaths = {"camera"})
    List<Alert> findByUpdatedAtAfterOrderByUpdatedAtAsc(Instant since, Pageable pageable);

    @EntityGraph(attributePaths = {"camera"})
    List<Alert> findAllByOrderByUpdatedAtAsc(Pageable pageable);
}
