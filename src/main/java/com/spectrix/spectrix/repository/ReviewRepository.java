package com.spectrix.spectrix.repository;

import com.spectrix.spectrix.model.Review;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ReviewRepository extends JpaRepository<Review, Long> {
    List<Review> findByAlertIdOrderByReviewedAtAsc(Long alertId);
}
