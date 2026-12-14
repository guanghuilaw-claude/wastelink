package com.wastelink.pricing;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface PriceTemplateRepository extends JpaRepository<PriceTemplate, Long> {
    Optional<PriceTemplate> findByDefaultTemplateTrue();
}
