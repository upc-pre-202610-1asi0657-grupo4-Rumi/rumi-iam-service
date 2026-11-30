package com.rumi.iam.application;

import java.util.Map;
import com.rumi.iam.domain.repository.AuditEntryRepository;
import com.rumi.iam.domain.model.AuditEntry;
import com.rumi.iam.domain.model.EmailAddress;
import com.rumi.iam.domain.model.PasswordPolicy;
import com.rumi.iam.domain.model.PasswordResetToken;
import com.rumi.iam.domain.model.User;
import com.rumi.iam.domain.model.UserStatus;
import com.rumi.iam.domain.repository.PasswordResetTokenRepository;
import com.rumi.iam.domain.repository.UserRepository;
import com.rumi.iam.domain.service.GeneratedResetToken;
import com.rumi.iam.domain.service.PasswordHasher;
import com.rumi.iam.domain.service.PasswordResetNotifier;
import com.rumi.iam.domain.service.ResetTokenGenerator;
import com.rumi.iam.domain.service.TokenIssuer;
import com.rumi.iam.domain.service.TokenVersionStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

/**
 * Sign-up (US01), sign-in (US02) and password recovery (US03).
 */
@Service
@Transactional(readOnly = true)
public class AuthenticationApplicationService {

    private static final String DUMMY_PASSWORD = "dummy-password-used-only-to-spend-time";
    private static final Logger log = LoggerFactory.getLogger(AuthenticationApplicationService.class);

    private final UserRepository userRepository;
    private final PasswordHasher passwordHasher;
    private final TokenIssuer tokenIssuer;
    private final PasswordResetTokenRepository resetTokenRepository;
    private final ResetTokenGenerator resetTokenGenerator;
    private final PasswordResetNotifier passwordResetNotifier;
    private final PasswordResetPolicy passwordResetPolicy;
    private final TokenVersionStore tokenVersions;
    private final UserProfilePublisher profiles;
    private final AuditEntryRepository audit;
    private final Clock clock;

    private volatile String dummyHash;

    public AuthenticationApplicationService(
            UserRepository userRepository,
            PasswordHasher passwordHasher,
            TokenIssuer tokenIssuer,
            PasswordResetTokenRepository resetTokenRepository,
            ResetTokenGenerator resetTokenGenerator,
            PasswordResetNotifier passwordResetNotifier,
            PasswordResetPolicy passwordResetPolicy,
            TokenVersionStore tokenVersions,
            UserProfilePublisher profiles,
            AuditEntryRepository audit,
            Clock clock
    ) {
        this.userRepository = userRepository;
        this.passwordHasher = passwordHasher;
        this.tokenIssuer = tokenIssuer;
        this.resetTokenRepository = resetTokenRepository;
        this.resetTokenGenerator = resetTokenGenerator;
        this.passwordResetNotifier = passwordResetNotifier;
        this.passwordResetPolicy = passwordResetPolicy;
        this.tokenVersions = tokenVersions;
        this.profiles = profiles;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * Registers a new administrator. The password is checked against the policy before it is hashed.
     */
    @Transactional
    public User signUp(String email, String fullName, String password) {
        EmailAddress emailAddress = newAccountEmail(email, password);
        return registered(userRepository.save(User.registerAdministrator(
                UUID.randomUUID(), emailAddress, fullName, passwordHasher.hash(password), clock.instant())));
    }

    /**
     * Registers a new resident, with no buildings until it accepts an invitation. Same rules as signUp.
     */
    @Transactional
    public User signUpResident(String email, String fullName, String password) {
        EmailAddress emailAddress = newAccountEmail(email, password);
        return registered(userRepository.save(User.registerResident(
                UUID.randomUUID(), emailAddress, fullName, passwordHasher.hash(password), clock.instant())));
    }

    /** Announces the new user (UserProfileChanged) and records its registration in its timeline (T10b). */
    private User registered(User user) {
        profiles.publish(user, user.getCreatedAt());
        audit.add(AuditEntry.userAction(user.getId(), user.getRole(), AuditEntry.USER_REGISTERED, Map.of(),
                user.getCreatedAt()));
        return user;
    }

    private EmailAddress newAccountEmail(String email, String password) {
        EmailAddress emailAddress = new EmailAddress(email);
        PasswordPolicy.requireValid(password);
        if (userRepository.existsByEmail(emailAddress)) {
            throw new EmailAlreadyRegisteredException();
        }
        return emailAddress;
    }

    /**
     * Checks the credentials and issues a token. An unknown email and a wrong password fail the same way,
     * and both run one hash comparison so that the response time does not tell them apart.
     */
    @Transactional
    public AuthenticatedUser signIn(String email, String password) {
        Optional<User> user = findByEmail(email);
        String hash = user.map(User::getPasswordHash).orElseGet(this::dummyHash);
        boolean matches = password != null && passwordHasher.matches(password, hash);
        if (user.isEmpty() || !matches) {
            throw new InvalidCredentialsException();
        }
        // Only after the right password, so the answer never tells whether an email is registered.
        Instant now = clock.instant().truncatedTo(ChronoUnit.SECONDS);
        UserStatus status = user.get().statusAt(now);
        if (status != UserStatus.ACTIVE) {
            throw new AccountUnavailableException(status);
        }
        User signedIn = userRepository.save(user.get().signedInAt(now));
        // Keeps the gateway in step with the database, also after Redis lost its data.
        tokenVersions.publish(signedIn.getId(), signedIn.getAccount().tokenVersion());
        audit.add(AuditEntry.userAction(signedIn.getId(), signedIn.getRole(), AuditEntry.USER_SIGNED_IN, Map.of(),
                now));
        return new AuthenticatedUser(signedIn, tokenIssuer.issue(signedIn, now));
    }

    /**
     * Sends a single-use reset link to the user of {@code email} (US03). Earlier unused links of that user stop
     * working. An unknown or malformed email does nothing and does not fail, so the caller cannot tell which
     * emails are registered. A user who already got {@link PasswordResetPolicy#maxRequestsPerHour()} links in
     * the last hour gets no new one, also silently (the earlier links keep working).
     */
    @Transactional
    public void requestPasswordReset(String email) {
        findByEmail(email).ifPresent(user -> {
            Instant now = clock.instant();
            long issuedLastHour = resetTokenRepository.countIssuedSince(
                    user.getId(), now.minus(PasswordResetPolicy.RATE_WINDOW));
            if (issuedLastHour >= passwordResetPolicy.maxRequestsPerHour()) {
                log.info("Password reset limit reached for user {}; no new link sent", user.getId());
                return;
            }
            resetTokenRepository.invalidateUnusedByUserId(user.getId(), now);
            GeneratedResetToken generated = resetTokenGenerator.generate();
            PasswordResetToken token = resetTokenRepository.save(PasswordResetToken.issue(
                    UUID.randomUUID(), user.getId(), generated.hash(), now, passwordResetPolicy.tokenLifetime()));
            passwordResetNotifier.notify(user, token, generated.raw());
        });
    }

    /**
     * Sets a new password with a reset link (US03). The password follows the same policy as sign-up. The link
     * then stops working, and so does every other unused link of the user. Access tokens already issued stay
     * valid until they expire.
     */
    @Transactional
    public void resetPassword(String rawToken, String newPassword) {
        PasswordPolicy.requireValid(newPassword);
        Instant now = clock.instant();
        PasswordResetToken token = findUsableToken(rawToken, now);
        User user = userRepository.findById(token.getUserId()).orElseThrow(InvalidResetTokenException::new);
        userRepository.save(user.withPasswordHash(passwordHasher.hash(newPassword)));
        resetTokenRepository.save(token.markUsed(now));
        resetTokenRepository.invalidateUnusedByUserId(user.getId(), now);
    }

    private PasswordResetToken findUsableToken(String rawToken, Instant now) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new InvalidResetTokenException();
        }
        return resetTokenRepository.findByTokenHash(resetTokenGenerator.hash(rawToken))
                .filter(token -> token.isUsable(now))
                .orElseThrow(InvalidResetTokenException::new);
    }

    private Optional<User> findByEmail(String email) {
        try {
            return userRepository.findByEmail(new EmailAddress(email));
        } catch (IllegalArgumentException malformed) {
            return Optional.empty();
        }
    }

    private String dummyHash() {
        if (dummyHash == null) {
            dummyHash = passwordHasher.hash(DUMMY_PASSWORD);
        }
        return dummyHash;
    }
}
