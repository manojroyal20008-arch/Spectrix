package com.spectrix.spectrix.repository;

import com.spectrix.spectrix.model.Operator;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OperatorRepository extends JpaRepository<Operator, Long> {
    Optional<Operator> findByUsername(String username);

    boolean existsByUsernameOrEmail(String username, String email);
}
