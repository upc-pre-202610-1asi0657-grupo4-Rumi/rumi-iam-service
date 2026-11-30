package com.rumi.iam.application;

import com.rumi.iam.domain.model.AuditEntry;
import com.rumi.iam.domain.model.User;
import com.rumi.iam.domain.model.UserStatus;
import com.rumi.iam.domain.repository.AuditEntryRepository;
import com.rumi.iam.domain.repository.UserRepository;
import com.rumi.iam.domain.service.TokenVersionStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * The account actions of the platform (T10a): revoking the sessions of a user, suspending it and reactivating it, all
 * for a PLATFORM_ADMIN only, and the expiry of the support accounts. Each one, in one transaction:
 * <ul>
 *   <li>changes the user and, when its tokens must stop working, raises its token version;</li>
 *   <li>writes the new version where the gateway reads it (Redis): if that fails, everything rolls back, so the old
 *       tokens are never left valid by mistake;</li>
 *   <li>records an audit entry with the actor, the reason and the states (never personal data).</li>
 * </ul>
 * A PLATFORM_ADMIN cannot act on its own account (409): the other administrator does, which is what the second slot
 * is for.
 */
@Service
public class PlatformAccountService {

    public static final int MIN_REASON_LENGTH = 10;

    private static final Logger LOGGER = LoggerFactory.getLogger(PlatformAccountService.class);

    private final UserRepository users;
    private final AuditEntryRepository audit;
    private final TokenVersionStore tokenVersions;
    private final UserProfilePublisher profiles;
    private final Clock clock;

    public PlatformAccountService(UserRepository users, AuditEntryRepository audit, TokenVersionStore tokenVersions,
                                  UserProfilePublisher profiles, Clock clock) {
        this.users = users;
        this.audit = audit;
        this.tokenVersions = tokenVersions;
        this.profiles = profiles;
        this.clock = clock;
    }

    /** Every token already issued to the user stops working; it signs in again. */
    @Transactional
    public void revokeSessions(PlatformActor actor, UUID userId, String reason) {
        apply(actor, userId, reason, "PLATFORM_SESSIONS_REVOKED", user -> {
            if (user.getAccount().status() == UserStatus.DELETED) {
                throw new PlatformActionConflictException("The user was deleted");
            }
            return user.revokeSessions();
        });
    }

    /** The user cannot sign in and its tokens stop working, until it is reactivated. */
    @Transactional
    public void suspend(PlatformActor actor, UUID userId, String reason) {
        apply(actor, userId, reason, "PLATFORM_USER_SUSPENDED", user -> stateChange(user::suspend));
    }

    /** A suspended user may sign in again. */
    @Transactional
    public void reactivate(PlatformActor actor, UUID userId, String reason) {
        apply(actor, userId, reason, "PLATFORM_USER_REACTIVATED", user -> stateChange(user::reactivate));
    }

    /**
     * Marks EXPIRED the support accounts whose access ended, so their tokens stop working at once instead of at the
     * end of their 15 minutes.
     *
     * @return how many accounts expired
     */
    @Transactional
    public int expireSupportAccounts() {
        Instant now = now();
        List<User> due = users.findSupportAccountsToExpire(now);
        for (User account : due) {
            User expired = users.save(account.expire());
            tokenVersions.publish(expired.getId(), expired.getAccount().tokenVersion());
            profiles.publish(expired, now);
            audit.add(AuditEntry.iamAction(null, null, expired.getId(), "PLATFORM_SUPPORT_ACCESS_EXPIRED", null,
                    Map.of("tokenVersion", expired.getAccount().tokenVersion()), now));
            LOGGER.info("Support account {} expired; its tokens were revoked", expired.getId());
        }
        return due.size();
    }

    private void apply(PlatformActor actor, UUID userId, String reason, String type, UnaryOperator<User> change) {
        actor.requireAdmin();
        String checkedReason = requireReason(reason);
        if (actor.userId().equals(userId)) {
            throw new PlatformActionConflictException("A platform administrator cannot act on its own account");
        }
        User before = users.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
        User after = users.save(change.apply(before));
        Instant now = now();
        if (after.getAccount().tokenVersion() != before.getAccount().tokenVersion()) {
            tokenVersions.publish(after.getId(), after.getAccount().tokenVersion());
        }
        if (after.getAccount().status() != before.getAccount().status()) {
            profiles.publish(after, now);
        }
        audit.add(AuditEntry.iamAction(actor.userId(), actor.role(), userId, type, checkedReason, Map.of(
                "statusBefore", before.getAccount().status().name(),
                "statusAfter", after.getAccount().status().name(),
                "tokenVersion", after.getAccount().tokenVersion()), now));
        LOGGER.info("{} on user {} by {} {}", type, userId, actor.role(), actor.userId());
    }

    private static User stateChange(Supplier<User> change) {
        try {
            return change.get();
        } catch (IllegalStateException conflict) {
            throw new PlatformActionConflictException(conflict.getMessage());
        }
    }

    /** Every platform write needs a reason of 10 to 500 characters (it goes to the audit log). */
    static String requireReason(String reason) {
        String trimmed = reason == null ? "" : reason.trim();
        if (trimmed.length() < MIN_REASON_LENGTH || trimmed.length() > AuditEntry.MAX_REASON_LENGTH) {
            throw new IllegalArgumentException("A reason of " + MIN_REASON_LENGTH + " to "
                    + AuditEntry.MAX_REASON_LENGTH + " characters is required");
        }
        return trimmed;
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.SECONDS);
    }
}
