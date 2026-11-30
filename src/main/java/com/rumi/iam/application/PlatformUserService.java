package com.rumi.iam.application;

import com.rumi.iam.domain.model.AlertPhone;
import com.rumi.iam.domain.model.AuditEntry;
import com.rumi.iam.domain.model.EmailAddress;
import com.rumi.iam.domain.model.Role;
import com.rumi.iam.domain.model.User;
import com.rumi.iam.domain.model.UserStatus;
import com.rumi.iam.domain.model.UserSubscription;
import com.rumi.iam.domain.repository.AlertPhoneRepository;
import com.rumi.iam.domain.repository.AuditEntryRepository;
import com.rumi.iam.domain.repository.DeviceTokenRepository;
import com.rumi.iam.domain.repository.PasswordResetTokenRepository;
import com.rumi.iam.domain.repository.PlatformUserDirectory;
import com.rumi.iam.domain.repository.UserRepository;
import com.rumi.iam.domain.repository.UserSubscriptionRepository;
import com.rumi.iam.domain.service.PasswordHasher;
import com.rumi.iam.domain.service.TokenVersionStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The management of users by the staff of Rumi (T10c). Reads and the non critical actions are for both platform
 * roles; creating users and support accounts, changing a role and anonymizing are for a PLATFORM_ADMIN only. Every
 * write needs a reason and leaves an audit entry with the fields it changed (never their values: no personal data in
 * the log). The staff never sees or sets a password: a new account gets an activation link, and the staff may only
 * send a reset link. It may remove the alert phone of a user (on its request), never set one: a number needs the
 * consent of its owner.
 */
@Service
public class PlatformUserService {

    public static final int SIGNUP_MONTHS = 12;
    public static final int MAX_PAGE_SIZE = 100;
    private static final ZoneId LIMA = ZoneId.of("America/Lima");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Logger LOGGER = LoggerFactory.getLogger(PlatformUserService.class);

    private final UserRepository users;
    private final PlatformUserDirectory directory;
    private final UserSubscriptionRepository subscriptions;
    private final AlertPhoneRepository alertPhones;
    private final DeviceTokenRepository devices;
    private final PasswordResetTokenRepository resetTokens;
    private final ResetLinkIssuer resetLinks;
    private final PasswordHasher passwordHasher;
    private final TokenVersionStore tokenVersions;
    private final UserProfilePublisher profiles;
    private final AlertContactPublisher alertContacts;
    private final AuditEntryRepository audit;
    private final Duration supportMaxAccess;
    private final Clock clock;

    @SuppressWarnings("java:S107")
    public PlatformUserService(UserRepository users, PlatformUserDirectory directory,
                               UserSubscriptionRepository subscriptions, AlertPhoneRepository alertPhones,
                               DeviceTokenRepository devices, PasswordResetTokenRepository resetTokens,
                               ResetLinkIssuer resetLinks, PasswordHasher passwordHasher,
                               TokenVersionStore tokenVersions, UserProfilePublisher profiles,
                               AlertContactPublisher alertContacts, AuditEntryRepository audit,
                               @Value("${rumi.platform.support-max-access:P90D}") Duration supportMaxAccess,
                               Clock clock) {
        this.users = users;
        this.directory = directory;
        this.subscriptions = subscriptions;
        this.alertPhones = alertPhones;
        this.devices = devices;
        this.resetTokens = resetTokens;
        this.resetLinks = resetLinks;
        this.passwordHasher = passwordHasher;
        this.tokenVersions = tokenVersions;
        this.profiles = profiles;
        this.alertContacts = alertContacts;
        this.audit = audit;
        this.supportMaxAccess = supportMaxAccess;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ reads (both platform roles)

    @Transactional(readOnly = true)
    public PlatformUserDirectory.UserPage list(PlatformActor actor, PlatformUserDirectory.UserQuery query) {
        Objects.requireNonNull(actor);
        if (query.page() < 0 || query.size() < 1 || query.size() > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("page must be 0 or more and size between 1 and " + MAX_PAGE_SIZE);
        }
        if (query.text() != null && query.text().length() > 100) {
            throw new IllegalArgumentException("The search text has at most 100 characters");
        }
        return directory.search(query, now());
    }

    /** A user, its buildings, its subscriptions and its masked alert phone. No operational data of any building. */
    @Transactional(readOnly = true)
    public UserDetail detail(PlatformActor actor, UUID userId) {
        Objects.requireNonNull(actor);
        User user = find(userId);
        return new UserDetail(user, user.statusAt(now()), subscriptions.findByUserId(userId),
                alertPhones.findByUserId(userId).map(phone -> AlertPhone.mask(phone.getPhone())));
    }

    @Transactional(readOnly = true)
    public PlatformUserDirectory.Summary summary(PlatformActor actor) {
        Objects.requireNonNull(actor);
        return directory.summary(now(), LIMA, SIGNUP_MONTHS);
    }

    @Transactional(readOnly = true)
    public List<PlatformUserDirectory.SupportAccount> supportAccounts(PlatformActor actor) {
        actor.requireAdmin();
        return directory.supportAccounts(now());
    }

    // ------------------------------------------------------------------ both platform roles

    /**
     * Corrects the name and/or removes the alert phone of a user of a building. Removing the phone deletes the number
     * and its consent and tells Notification at once (AlertContactChanged).
     */
    @Transactional
    public void update(PlatformActor actor, UUID userId, String fullName, boolean removeAlertPhone, String reason) {
        String checkedReason = PlatformAccountService.requireReason(reason);
        if (fullName == null && !removeAlertPhone) {
            throw new IllegalArgumentException("Nothing to change: give fullName or removeAlertPhone");
        }
        User user = buildingUser(userId);
        Instant now = now();
        List<String> changed = new ArrayList<>();
        if (fullName != null) {
            User renamed = conflictIfIllegal(() -> user.rename(fullName));
            if (!renamed.getFullName().equals(user.getFullName())) {
                users.save(renamed);
                profiles.publish(renamed, now);
                changed.add("fullName");
            }
        }
        if (removeAlertPhone) {
            if (alertPhones.findByUserId(userId).isEmpty()) {
                throw new PlatformActionConflictException("The user has no alert phone");
            }
            alertPhones.deleteByUserId(userId);
            alertContacts.publish(find(userId), now);
            changed.add("alertPhone");
        }
        if (changed.isEmpty()) {
            throw new PlatformActionConflictException("The user already has that name");
        }
        record(actor, userId, "PLATFORM_USER_UPDATED", checkedReason, Map.of("fields", changed), now);
    }

    /** Sends the user the reset link of US03 (the staff never sets the password). */
    @Transactional
    public void sendPasswordReset(PlatformActor actor, UUID userId, String reason) {
        String checkedReason = PlatformAccountService.requireReason(reason);
        User user = find(userId);
        Instant now = now();
        if (user.statusAt(now) != UserStatus.ACTIVE) {
            throw new PlatformActionConflictException("Only an active account gets a reset link; the user is "
                    + user.statusAt(now));
        }
        issue(user, ResetLinkIssuer.Purpose.PASSWORD_RESET, now);
        record(actor, userId, "PLATFORM_PASSWORD_RESET_SENT", checkedReason, Map.of(), now);
    }

    /** Sends a new activation link to an account that was created and is still pending activation. */
    @Transactional
    public void resendActivation(PlatformActor actor, UUID userId, String reason) {
        String checkedReason = PlatformAccountService.requireReason(reason);
        User user = find(userId);
        if (user.getAccount().status() != UserStatus.PENDING_ACTIVATION) {
            throw new PlatformActionConflictException("The account is not pending activation");
        }
        Instant now = now();
        issue(user, ResetLinkIssuer.Purpose.ACCOUNT_ACTIVATION, now);
        record(actor, userId, "PLATFORM_ACTIVATION_SENT", checkedReason, Map.of(), now);
    }

    // ------------------------------------------------------------------ PLATFORM_ADMIN only

    /** An ADMINISTRATOR or RESIDENT, pending activation: it gets a link to choose its password (72 hours). */
    @Transactional
    public User createUser(PlatformActor actor, String email, String fullName, Role role, String reason) {
        actor.requireAdmin();
        String checkedReason = PlatformAccountService.requireReason(reason);
        if (role != Role.ADMINISTRATOR && role != Role.RESIDENT) {
            throw new IllegalArgumentException("role must be ADMINISTRATOR or RESIDENT");
        }
        Instant now = now();
        User created = users.save(User.invite(UUID.randomUUID(), newEmail(email), fullName, role, unusableHash(),
                now));
        announceNew(actor, created, "PLATFORM_USER_CREATED", checkedReason, Map.of("role", role.name()), now);
        return created;
    }

    /** A PLATFORM_SUPPORT account, pending activation, usable until {@code accessExpiresAt} (at most 90 days). */
    @Transactional
    public User createSupportAccount(PlatformActor actor, String email, String fullName, Instant accessExpiresAt,
                                     String reason) {
        actor.requireAdmin();
        String checkedReason = PlatformAccountService.requireReason(reason);
        Instant now = now();
        if (accessExpiresAt == null || !accessExpiresAt.isAfter(now)
                || accessExpiresAt.isAfter(now.plus(supportMaxAccess))) {
            throw new IllegalArgumentException("accessExpiresAt must be in the future and at most "
                    + supportMaxAccess.toDays() + " days away");
        }
        User created = users.save(User.inviteSupport(UUID.randomUUID(), newEmail(email), fullName, unusableHash(),
                accessExpiresAt, now));
        announceNew(actor, created, "PLATFORM_SUPPORT_ACCOUNT_CREATED", checkedReason,
                Map.of("accessExpiresAt", accessExpiresAt.toString()), now);
        return created;
    }

    /** ADMINISTRATOR to RESIDENT or back, for a user without buildings; its tokens stop working. */
    @Transactional
    public void changeRole(PlatformActor actor, UUID userId, Role role, String reason) {
        actor.requireAdmin();
        String checkedReason = PlatformAccountService.requireReason(reason);
        User before = find(userId);
        User after = users.save(conflictIfIllegal(() -> before.changeRole(role)));
        Instant now = now();
        tokenVersions.publish(after.getId(), after.getAccount().tokenVersion());
        profiles.publish(after, now);
        record(actor, userId, "PLATFORM_ROLE_CHANGED", checkedReason, Map.of("roleBefore", before.getRole().name(),
                "roleAfter", after.getRole().name(), "tokenVersion", after.getAccount().tokenVersion()), now);
    }

    /**
     * Deletes the personal data of a user (Ley 29733), keeping its UUID as the anonymous id: email, name, password,
     * alert phone, devices and pending links go; its buildings in IAM too, and Notification forgets its contact.
     * An administrator of a building cannot be anonymized until the building has another administrator (409).
     */
    @Transactional
    public void anonymize(PlatformActor actor, UUID userId, String reason) {
        actor.requireAdmin();
        String checkedReason = PlatformAccountService.requireReason(reason);
        if (actor.userId().equals(userId)) {
            throw new PlatformActionConflictException("A platform administrator cannot act on its own account");
        }
        User before = find(userId);
        if (before.getRole() == Role.ADMINISTRATOR && !before.getBuildingIds().isEmpty()) {
            throw new PlatformActionConflictException(
                    "The user administers a building: change its administrator first");
        }
        Instant now = now();
        User after = users.save(conflictIfIllegal(() -> before.anonymize(unusableHash())));
        alertPhones.deleteByUserId(userId);
        devices.deleteByUserId(userId);
        resetTokens.invalidateUnusedByUserId(userId, now);
        tokenVersions.publish(after.getId(), after.getAccount().tokenVersion());
        profiles.publish(after, now);
        alertContacts.forget(userId, now);
        record(actor, userId, "PLATFORM_USER_ANONYMIZED", checkedReason, Map.of(
                "buildingsLeft", before.getBuildingIds().size(), "tokenVersion", after.getAccount().tokenVersion()),
                now);
        LOGGER.info("User {} anonymized by {}", userId, actor.userId());
    }

    // ------------------------------------------------------------------ helpers

    private void announceNew(PlatformActor actor, User created, String type, String reason,
                             Map<String, Object> details, Instant now) {
        profiles.publish(created, now);
        issue(created, ResetLinkIssuer.Purpose.ACCOUNT_ACTIVATION, now);
        record(actor, created.getId(), type, reason, details, now);
    }

    private void issue(User user, ResetLinkIssuer.Purpose purpose, Instant now) {
        if (!resetLinks.issue(user, purpose, now)) {
            throw new PlatformActionConflictException("Too many links sent to this user in the last hour");
        }
    }

    private void record(PlatformActor actor, UUID userId, String type, String reason, Map<String, Object> details,
                        Instant now) {
        audit.add(AuditEntry.iamAction(actor.userId(), actor.role(), userId, type, reason, new HashMap<>(details),
                now));
        LOGGER.info("{} on user {} by {} {}", type, userId, actor.role(), actor.userId());
    }

    private EmailAddress newEmail(String email) {
        EmailAddress address = new EmailAddress(email);
        if (users.existsByEmail(address)) {
            throw new EmailAlreadyRegisteredException();
        }
        return address;
    }

    private String unusableHash() {
        byte[] secret = new byte[32];
        RANDOM.nextBytes(secret);
        return passwordHasher.hash(Base64.getUrlEncoder().withoutPadding().encodeToString(secret));
    }

    private User buildingUser(UUID userId) {
        User user = find(userId);
        if (user.getRole().isPlatform()) {
            throw new PlatformActionConflictException("The accounts of the staff of Rumi are not edited here");
        }
        return user;
    }

    private User find(UUID userId) {
        return users.findById(userId).orElseThrow(() -> new UserNotFoundException(userId));
    }

    private static User conflictIfIllegal(Supplier<User> change) {
        try {
            return change.get();
        } catch (IllegalStateException conflict) {
            throw new PlatformActionConflictException(conflict.getMessage());
        }
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.SECONDS);
    }

    /**
     * @param status      the status that applies now (an active support account past its date is EXPIRED)
     * @param maskedPhone the alert phone with most digits hidden, if the user gave one
     */
    public record UserDetail(User user, UserStatus status, List<UserSubscription> subscriptions,
                             Optional<String> maskedPhone) {
    }
}
