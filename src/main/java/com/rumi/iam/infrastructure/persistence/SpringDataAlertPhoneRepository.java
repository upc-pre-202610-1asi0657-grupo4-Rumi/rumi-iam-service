package com.rumi.iam.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface SpringDataAlertPhoneRepository extends JpaRepository<AlertPhoneJpaEntity, UUID> {
}
