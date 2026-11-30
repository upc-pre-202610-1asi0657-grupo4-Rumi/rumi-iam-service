package com.rumi.iam.domain.repository;

import com.rumi.iam.domain.model.EmailAddress;
import com.rumi.iam.domain.model.User;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository {

    Optional<User> findById(UUID id);

    Optional<User> findByEmail(EmailAddress email);

    boolean existsByEmail(EmailAddress email);

    User save(User user);

    /** The slots (1, 2) already taken by platform administrators. */
    Set<Integer> usedPlatformAdminSlots();

    /** ACTIVE support accounts whose access ended at {@code now} or before. */
    List<User> findSupportAccountsToExpire(Instant now);

    /** Users whose token version is above 0: the ones the gateway must know about. */
    List<User> findWithRevokedTokens();
}
