package com.rumi.iam.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.UUID;

public interface SpringDataAuditEntryRepository
        extends JpaRepository<AuditEntryJpaEntity, UUID>, JpaSpecificationExecutor<AuditEntryJpaEntity> {

    boolean existsByEventId(UUID eventId);

    @Modifying
    @Query("DELETE FROM AuditEntryJpaEntity e WHERE e.occurredAt < :before")
    int deleteOccurredBefore(@Param("before") Instant before);
}
