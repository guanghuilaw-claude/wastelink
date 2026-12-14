package com.wastelink.pricing;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PriceTemplateRepository extends JpaRepository<PriceTemplate, Long> {

    Optional<PriceTemplate> findByDefaultTemplateTrue();
}
