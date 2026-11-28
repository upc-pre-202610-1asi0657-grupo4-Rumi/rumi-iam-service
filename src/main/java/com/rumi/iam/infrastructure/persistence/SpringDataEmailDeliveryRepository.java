package com.rumi.iam.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

public interface SpringDataEmailDeliveryRepository extends JpaRepository<EmailDeliveryJpaEntity, String> {
}
