package com.platform.billing.repository;

import com.platform.billing.domain.Plan;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PlanRepository extends JpaRepository<Plan, UUID> {
    List<Plan> findAllByActiveTrue();
    Optional<Plan> findByName(String name);
    Optional <Plan> findByNameAndActiveTrue(String name);
}
