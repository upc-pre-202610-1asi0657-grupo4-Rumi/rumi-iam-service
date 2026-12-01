package com.rumi.iam.application;

import com.rumi.iam.domain.model.PasswordResetToken;
import com.rumi.iam.domain.model.User;
import com.rumi.iam.domain.repository.PasswordResetTokenRepository;
import com.rumi.iam.domain.service.GeneratedResetToken;
import com.rumi.iam.domain.service.PasswordResetNotifier;
import com.rumi.iam.domain.service.ResetTokenGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Issues the single-use links that let a user choose its password: the reset link (US03, 30 minutes) and the
 * activation link of an account created by the staff of Rumi (T10c, 72 hours). Both are the same kind of token, so
 * the same page and endpoint (reset-password) use them; earlier unused links of the user stop working, and at most
 * PASSWORD_RESET_MAX_PER_HOUR are issued per hour. Must run in the transaction of the caller: the email leaves after
 * it commits.
 */
@Component
public class ResetLinkIssuer {

    public enum Purpose { PASSWORD_RESET, ACCOUNT_ACTIVATION }

    private static final Logger LOGGER = LoggerFactory.getLogger(ResetLinkIssuer.class);

    private final PasswordResetTokenRepository tokens;
    private final ResetTokenGenerator generator;
    private final PasswordResetNotifier notifier;
    private final PasswordResetPolicy policy;
    private final Duration activationLifetime;

    public ResetLinkIssuer(PasswordResetTokenRepository tokens, ResetTokenGenerator generator,
                           PasswordResetNotifier notifier, PasswordResetPolicy policy,
                           @Value("${rumi.platform.activation-ttl:PT72H}") Duration activationLifetime) {
        this.tokens = tokens;
        this.generator = generator;
        this.notifier = notifier;
        this.policy = policy;
        this.activationLifetime = activationLifetime;
    }

    /**
     * @return false when the hourly limit of links of the user was reached (nothing is sent)
     */
    public boolean issue(User user, Purpose purpose, Instant now) {
        long issuedLastHour = tokens.countIssuedSince(user.getId(), now.minus(PasswordResetPolicy.RATE_WINDOW));
        if (issuedLastHour >= policy.maxRequestsPerHour()) {
            LOGGER.info("Link limit reached for user {}; no new link sent", user.getId());
            return false;
        }
        tokens.invalidateUnusedByUserId(user.getId(), now);
        GeneratedResetToken generated = generator.generate();
        Duration lifetime = purpose == Purpose.ACCOUNT_ACTIVATION ? activationLifetime : policy.tokenLifetime();
        PasswordResetToken token = tokens.save(PasswordResetToken.issue(
                UUID.randomUUID(), user.getId(), generated.hash(), now, lifetime));
        if (purpose == Purpose.ACCOUNT_ACTIVATION) {
            notifier.notifyActivation(user, token, generated.raw());
        } else {
            notifier.notify(user, token, generated.raw());
        }
        return true;
    }
}
