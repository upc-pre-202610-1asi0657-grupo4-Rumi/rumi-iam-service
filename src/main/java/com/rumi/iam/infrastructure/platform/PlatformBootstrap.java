package com.rumi.iam.infrastructure.platform;

import com.rumi.iam.application.UserProfilePublisher;
import com.rumi.iam.domain.model.AuditEntry;
import com.rumi.iam.domain.model.EmailAddress;
import com.rumi.iam.domain.model.PasswordPolicy;
import com.rumi.iam.domain.model.User;
import com.rumi.iam.domain.repository.AuditEntryRepository;
import com.rumi.iam.domain.repository.UserRepository;
import com.rumi.iam.domain.service.EmailMessage;
import com.rumi.iam.domain.service.PasswordHasher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

/**
 * Creates the platform accounts at startup, never through sign-up (T10a). Only when rumi.platform.bootstrap.enabled
 * (PLATFORM_BOOTSTRAP_ENABLED=true, always on in the dev profile) and only with credentials from the environment:
 * <ul>
 *   <li>a PLATFORM_ADMIN with PLATFORM_ADMIN_EMAIL/PASSWORD, in the first free slot of the two. Idempotent: an email
 *       already registered, or both slots taken, creates nothing;</li>
 *   <li>in the dev profile only, a PLATFORM_SUPPORT with PLATFORM_SUPPORT_EMAIL/PASSWORD, whose access ends after
 *       rumi.platform.support-max-access (90 days). Elsewhere support accounts are created by a PLATFORM_ADMIN.</li>
 * </ul>
 * The password is checked against the policy and hashed; it never reaches a log (only the masked email does). The
 * README says to turn the bootstrap off once the accounts exist.
 */
@Component
@EnableConfigurationProperties(PlatformBootstrapProperties.class)
public class PlatformBootstrap implements ApplicationRunner {

    private static final Logger LOGGER = LoggerFactory.getLogger(PlatformBootstrap.class);

    private final PlatformBootstrapProperties properties;
    private final UserRepository users;
    private final AuditEntryRepository audit;
    private final UserProfilePublisher profiles;
    private final PasswordHasher passwordHasher;
    private final Duration supportMaxAccess;
    private final Clock clock;

    @SuppressWarnings("java:S107")
    public PlatformBootstrap(PlatformBootstrapProperties properties, UserRepository users, AuditEntryRepository audit,
                             UserProfilePublisher profiles, PasswordHasher passwordHasher,
                             @Value("${rumi.platform.support-max-access:P90D}") Duration supportMaxAccess,
                             Clock clock) {
        this.properties = properties;
        this.users = users;
        this.audit = audit;
        this.profiles = profiles;
        this.passwordHasher = passwordHasher;
        this.supportMaxAccess = supportMaxAccess;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments arguments) {
        if (!properties.enabled()) {
            return;
        }
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        if (!PlatformBootstrapProperties.blank(properties.adminEmail())) {
            createAdmin(now);
        }
        if (!PlatformBootstrapProperties.blank(properties.supportEmail())) {
            createSupport(now);
        }
    }

    private void createAdmin(Instant now) {
        EmailAddress email = new EmailAddress(properties.adminEmail());
        if (users.existsByEmail(email)) {
            LOGGER.info("Platform bootstrap: {} is already registered; nothing created", EmailMessage.mask(email.value()));
            return;
        }
        var used = users.usedPlatformAdminSlots();
        int slot = !used.contains(1) ? 1 : !used.contains(2) ? 2 : 0;
        if (slot == 0) {
            LOGGER.warn("Platform bootstrap: both platform administrator slots are taken; nothing created");
            return;
        }
        User admin = users.save(User.registerPlatformAdmin(UUID.randomUUID(), email, properties.adminName(),
                hash(properties.adminPassword(), "PLATFORM_ADMIN_PASSWORD"), slot, now));
        profiles.publish(admin, now);
        audit.add(AuditEntry.iamAction(null, null, admin.getId(), "PLATFORM_ADMIN_BOOTSTRAPPED", null,
                Map.of("slot", slot), now));
        LOGGER.info("Platform bootstrap: PLATFORM_ADMIN {} created in slot {}", EmailMessage.mask(email.value()), slot);
    }

    private void createSupport(Instant now) {
        EmailAddress email = new EmailAddress(properties.supportEmail());
        if (users.existsByEmail(email)) {
            return;
        }
        Instant expiresAt = now.plus(supportMaxAccess);
        User support = users.save(User.registerPlatformSupport(UUID.randomUUID(), email, properties.supportName(),
                hash(properties.supportPassword(), "PLATFORM_SUPPORT_PASSWORD"), expiresAt, now));
        profiles.publish(support, now);
        audit.add(AuditEntry.iamAction(null, null, support.getId(), "PLATFORM_SUPPORT_BOOTSTRAPPED", null,
                Map.of("accessExpiresAt", expiresAt.toString()), now));
        LOGGER.info("Platform bootstrap: PLATFORM_SUPPORT {} created until {}", EmailMessage.mask(email.value()),
                expiresAt);
    }

    private String hash(String password, String variable) {
        if (!PasswordPolicy.isValid(password)) {
            throw new IllegalStateException(variable + " does not meet the password policy: " + PasswordPolicy.MESSAGE);
        }
        return passwordHasher.hash(password);
    }
}
