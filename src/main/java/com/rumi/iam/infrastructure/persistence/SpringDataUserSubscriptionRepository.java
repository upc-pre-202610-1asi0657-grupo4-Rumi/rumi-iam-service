package com.rumi.iam.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface SpringDataUserSubscriptionRepository extends JpaRepository<UserSubscriptionJpaEntity, UUID> {

    List<UserSubscriptionJpaEntity> findByUserIdOrderByUpdatedAtDesc(UUID userId);
}
