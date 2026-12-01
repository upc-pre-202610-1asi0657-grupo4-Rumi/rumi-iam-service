package com.rumi.iam.infrastructure.persistence;

import java.util.List;
import java.time.Instant;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface SpringDataUserRepository extends JpaRepository<UserJpaEntity, UUID> {

    Optional<UserJpaEntity> findByEmail(String email);

    boolean existsByEmail(String email);

    @Query("SELECT u.platformAdminSlot FROM UserJpaEntity u WHERE u.platformAdminSlot IS NOT NULL")
    List<Integer> findUsedPlatformAdminSlots();

    @Query("SELECT u FROM UserJpaEntity u WHERE u.role = com.rumi.iam.domain.model.Role.PLATFORM_SUPPORT "
            + "AND u.status = com.rumi.iam.domain.model.UserStatus.ACTIVE AND u.accessExpiresAt <= :now")
    List<UserJpaEntity> findSupportAccountsToExpire(@Param("now") Instant now);

    List<UserJpaEntity> findByTokenVersionGreaterThan(int tokenVersion);
}
