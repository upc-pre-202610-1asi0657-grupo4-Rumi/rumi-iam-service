package com.rumi.iam.application;

import com.rumi.iam.domain.model.UserStatus;
import java.util.List;
import java.util.ArrayList;
import com.rumi.iam.domain.model.AuditEntry;
import com.rumi.iam.infrastructure.tokenversion.InMemoryTokenVersionStore;
import com.rumi.iam.MutableClock;
import com.rumi.iam.UserFixtures;
import com.rumi.iam.domain.model.EmailAddress;
import com.rumi.iam.domain.model.PasswordPolicy;
import com.rumi.iam.domain.model.PasswordResetToken;
import com.rumi.iam.domain.model.Role;
import com.rumi.iam.domain.model.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.Duration;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuthenticationApplicationServiceTest {

    private static final Duration RESET_TOKEN_LIFETIME = Duration.ofMinutes(30);
    private static final String NEW_PASSWORD = "Nueva-Clave-Sismo-2026";

    private InMemoryUserRepository userRepository;
    private FakePasswordHasher passwordHasher;
    private InMemoryPasswordResetTokenRepository resetTokenRepository;
    private FakeResetTokenGenerator resetTokenGenerator;
    private CapturingPasswordResetNotifier notifier;
    private MutableClock clock;
    private final InMemoryTokenVersionStore tokenVersions = new InMemoryTokenVersionStore();
    private final RecordingIamEventOutbox outbox = new RecordingIamEventOutbox();
    private final List<AuditEntry> audit = new ArrayList<>();
    private ResetLinkIssuer resetLinks;
    private AuthenticationApplicationService service;

    @BeforeEach
    void createService() {
        userRepository = new InMemoryUserRepository();
        passwordHasher = new FakePasswordHasher();
        resetTokenRepository = new InMemoryPasswordResetTokenRepository();
        resetTokenGenerator = new FakeResetTokenGenerator();
        notifier = new CapturingPasswordResetNotifier();
        clock = new MutableClock(UserFixtures.CREATED_AT);
        resetLinks = new ResetLinkIssuer(resetTokenRepository, resetTokenGenerator, notifier,
                new PasswordResetPolicy(RESET_TOKEN_LIFETIME, 3), Duration.ofHours(72));
        service = new AuthenticationApplicationService(userRepository, passwordHasher, new FakeTokenIssuer(),
                resetTokenRepository, resetTokenGenerator, resetLinks, tokenVersions, new UserProfilePublisher(outbox),
                audit::add, clock);
    }

    @Test
    void theStoredInstantsHaveNoFractionOfASecond() {
        clock.setInstant(UserFixtures.CREATED_AT.plusNanos(122_094_500));

        User user = service.signUp(" Ana.Torres@Rumi.pe ", UserFixtures.FULL_NAME, UserFixtures.PASSWORD);

        assertThat(user.getCreatedAt()).isEqualTo(UserFixtures.CREATED_AT);
    }

    @Test
    void signsUpAnAdministratorAndStoresOnlyTheHashOfThePassword() {
        User user = service.signUp(" Ana.Torres@Rumi.pe ", UserFixtures.FULL_NAME, UserFixtures.PASSWORD);

        assertThat(user.getId()).isNotNull();
        assertThat(user.getEmail().value()).isEqualTo(UserFixtures.EMAIL);
        assertThat(user.getFullName()).isEqualTo(UserFixtures.FULL_NAME);
        assertThat(user.getRole()).isEqualTo(Role.ADMINISTRATOR);
        assertThat(user.getBuildingIds()).isEmpty();
        assertThat(user.getCreatedAt()).isEqualTo(UserFixtures.CREATED_AT);
        assertThat(user.getPasswordHash()).isEqualTo(FakePasswordHasher.PREFIX + UserFixtures.PASSWORD);
        assertThat(userRepository.all()).containsExactly(user);
    }

    @Test
    void aNewUserIsAnnouncedWithItsNameOnlyAndItsRegistrationIsAudited() {
        User user = service.signUp(UserFixtures.EMAIL, UserFixtures.FULL_NAME, UserFixtures.PASSWORD);

        assertThat(outbox.profiles).singleElement().satisfies(event -> {
            assertThat(event.userId()).isEqualTo(user.getId());
            assertThat(event.fullName()).isEqualTo(UserFixtures.FULL_NAME);
            assertThat(event.role()).isEqualTo("ADMINISTRATOR");
            assertThat(event.status()).isEqualTo("ACTIVE");
            assertThat(event.occurredAt()).isEqualTo(UserFixtures.CREATED_AT);
            assertThat(event.toString()).doesNotContain(UserFixtures.EMAIL);
        });
        assertThat(audit).singleElement().satisfies(entry -> {
            assertThat(entry.type()).isEqualTo("USER_REGISTERED");
            assertThat(entry.subjectUserId()).isEqualTo(user.getId());
            assertThat(entry.actorId()).isEqualTo(user.getId());
            assertThat(entry.actorRole()).isEqualTo(Role.ADMINISTRATOR);
        });
    }

    @Test
    void signsUpAResidentWithoutBuildings() {
        User user = service.signUpResident(" Luis.Quispe@Rumi.pe ", "Luis Quispe", UserFixtures.PASSWORD);

        assertThat(user.getEmail().value()).isEqualTo("luis.quispe@rumi.pe");
        assertThat(user.getRole()).isEqualTo(Role.RESIDENT);
        assertThat(user.getBuildingIds()).isEmpty();
        assertThat(user.getPasswordHash()).isEqualTo(FakePasswordHasher.PREFIX + UserFixtures.PASSWORD);
        assertThat(userRepository.all()).containsExactly(user);
    }

    @Test
    void aResidentCannotTakeAnEmailThatIsAlreadyRegistered() {
        service.signUp(UserFixtures.EMAIL, UserFixtures.FULL_NAME, UserFixtures.PASSWORD);

        assertThatThrownBy(() -> service.signUpResident("ANA.TORRES@rumi.pe", "Ana", "another-password"))
                .isInstanceOf(EmailAlreadyRegisteredException.class);
        assertThat(userRepository.all()).hasSize(1);
    }

    @Test
    void aResidentPasswordFollowsTheSamePolicy() {
        assertThatThrownBy(() -> service.signUpResident(UserFixtures.EMAIL, UserFixtures.FULL_NAME, "short"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(PasswordPolicy.MESSAGE);
        assertThat(passwordHasher.hashCalls).isZero();
    }

    @Test
    void rejectsAnEmailThatIsAlreadyRegisteredWhateverItsCase() {
        service.signUp(UserFixtures.EMAIL, UserFixtures.FULL_NAME, UserFixtures.PASSWORD);

        assertThatThrownBy(() -> service.signUp("ANA.TORRES@rumi.pe", "Another Name", "another-password"))
                .isInstanceOf(EmailAlreadyRegisteredException.class)
                .hasMessage("An account with this email already exists.");
        assertThat(userRepository.all()).hasSize(1);
    }

    static Stream<String> passwordsThatBreakThePolicy() {
        return Stream.of(null, "short", "ñ".repeat(7), "a".repeat(73), "ñ".repeat(37));
    }

    @ParameterizedTest
    @MethodSource("passwordsThatBreakThePolicy")
    void rejectsAPasswordThatBreaksThePolicyBeforeHashingIt(String password) {
        assertThatThrownBy(() -> service.signUp(UserFixtures.EMAIL, UserFixtures.FULL_NAME, password))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(PasswordPolicy.MESSAGE);
        assertThat(passwordHasher.hashCalls).isZero();
        assertThat(userRepository.all()).isEmpty();
    }

    @Test
    void rejectsAMalformedEmailOnSignUp() {
        assertThatThrownBy(() -> service.signUp("not-an-email", UserFixtures.FULL_NAME, UserFixtures.PASSWORD))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Email is not a valid address");
        assertThat(userRepository.all()).isEmpty();
    }

    @Test
    void aSignInRecordsWhenAndPublishesTheTokenVersionForTheGateway() {
        userRepository.save(UserFixtures.administrator().withPasswordHash(passwordHasher.hash(UserFixtures.PASSWORD))
                .revokeSessions());
        clock.setInstant(UserFixtures.CREATED_AT.plusSeconds(3600).plusNanos(5));

        service.signIn(UserFixtures.EMAIL, UserFixtures.PASSWORD);

        assertThat(userRepository.findById(UserFixtures.USER_ID).orElseThrow().getAccount().lastLoginAt())
                .isEqualTo(UserFixtures.CREATED_AT.plusSeconds(3600));
        assertThat(tokenVersions.versionOf(UserFixtures.USER_ID)).contains(1);
    }

    @Test
    void aSuspendedOrExpiredAccountCannotSignInButAWrongPasswordStillLooksTheSame() {
        userRepository.save(UserFixtures.administrator().withPasswordHash(passwordHasher.hash(UserFixtures.PASSWORD))
                .suspend());

        assertThatThrownBy(() -> service.signIn(UserFixtures.EMAIL, UserFixtures.PASSWORD))
                .isInstanceOf(AccountUnavailableException.class)
                .hasMessageContaining("suspended");
        assertThatThrownBy(() -> service.signIn(UserFixtures.EMAIL, "wrong-password"))
                .isInstanceOf(InvalidCredentialsException.class);

        User support = userRepository.save(User.registerPlatformSupport(UUID.randomUUID(),
                new EmailAddress("soporte@rumi.pe"), "Soporte Rumi", passwordHasher.hash(UserFixtures.PASSWORD),
                UserFixtures.CREATED_AT.plusSeconds(60), UserFixtures.CREATED_AT));
        clock.setInstant(UserFixtures.CREATED_AT.plusSeconds(60));
        assertThatThrownBy(() -> service.signIn("soporte@rumi.pe", UserFixtures.PASSWORD))
                .isInstanceOf(AccountUnavailableException.class)
                .hasMessageContaining("ended");
        assertThat(userRepository.findById(support.getId()).orElseThrow().getAccount().lastLoginAt()).isNull();
    }

    @Test
    void signsInWithTheRightPasswordAndIssuesAToken() {
        User registered = service.signUp(UserFixtures.EMAIL, UserFixtures.FULL_NAME, UserFixtures.PASSWORD);

        AuthenticatedUser authenticated = service.signIn("Ana.Torres@rumi.pe", UserFixtures.PASSWORD);

        assertThat(authenticated.user().getId()).isEqualTo(registered.getId());
        assertThat(authenticated.token().value()).isEqualTo("token-for-" + registered.getId());
        assertThat(authenticated.token().expiresAt()).isEqualTo(FakeTokenIssuer.EXPIRES_AT);
        assertThat(audit).extracting(AuditEntry::type).containsExactly("USER_REGISTERED", "USER_SIGNED_IN");
        assertThat(audit.get(1).subjectUserId()).isEqualTo(registered.getId());
    }

    @Test
    void rejectsAWrongPassword() {
        service.signUp(UserFixtures.EMAIL, UserFixtures.FULL_NAME, UserFixtures.PASSWORD);

        assertThatThrownBy(() -> service.signIn(UserFixtures.EMAIL, "wrong-password"))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Invalid email or password.");
    }

    @Test
    void rejectsAnUnknownEmailWithTheSameErrorAndStillComparesAPassword() {
        assertThatThrownBy(() -> service.signIn("nobody@rumi.pe", UserFixtures.PASSWORD))
                .isInstanceOf(InvalidCredentialsException.class)
                .hasMessage("Invalid email or password.");
        // A hash comparison still runs, so the response time does not reveal that the email is unknown.
        assertThat(passwordHasher.comparedHashes).hasSize(1);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "not-an-email"})
    void rejectsAMissingOrMalformedEmailOnSignInAsInvalidCredentials(String email) {
        assertThatThrownBy(() -> service.signIn(email, UserFixtures.PASSWORD))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    void rejectsAMissingPasswordOnSignIn() {
        service.signUp(UserFixtures.EMAIL, UserFixtures.FULL_NAME, UserFixtures.PASSWORD);

        assertThatThrownBy(() -> service.signIn(UserFixtures.EMAIL, null))
                .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    void signInDoesNotChangeTheStoredUser() {
        User registered = service.signUp(UserFixtures.EMAIL, UserFixtures.FULL_NAME, UserFixtures.PASSWORD);

        service.signIn(UserFixtures.EMAIL, UserFixtures.PASSWORD);

        assertThat(userRepository.findByEmail(new EmailAddress(UserFixtures.EMAIL)))
                .hasValueSatisfying(stored -> assertThat(stored.getPasswordHash()).isEqualTo(registered.getPasswordHash()));
    }

    @Test
    void aPasswordResetRequestForAKnownEmailStoresOnlyTheHashAndSendsTheLinkOnce() {
        User registered = service.signUp(UserFixtures.EMAIL, UserFixtures.FULL_NAME, UserFixtures.PASSWORD);

        service.requestPasswordReset(" ANA.Torres@rumi.pe ");

        assertThat(notifier.sent()).singleElement().satisfies(link -> {
            assertThat(link.userId()).isEqualTo(registered.getId());
            assertThat(link.expiresAt()).isEqualTo(UserFixtures.CREATED_AT.plus(RESET_TOKEN_LIFETIME));
            assertThat(resetTokenRepository.all()).singleElement().satisfies(stored -> {
                assertThat(stored.getId()).isEqualTo(link.tokenId());
                assertThat(stored.getUserId()).isEqualTo(registered.getId());
                assertThat(stored.getTokenHash()).isEqualTo(resetTokenGenerator.hash(link.rawToken()));
                assertThat(stored.getTokenHash()).isNotEqualTo(link.rawToken());
                assertThat(stored.getExpiresAt()).isEqualTo(link.expiresAt());
                assertThat(stored.isUsable(clock.instant())).isTrue();
            });
        });
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "not-an-email", "nobody@rumi.pe"})
    void aPasswordResetRequestForAnUnknownOrMalformedEmailDoesNothingAndDoesNotFail(String email) {
        service.signUp(UserFixtures.EMAIL, UserFixtures.FULL_NAME, UserFixtures.PASSWORD);

        service.requestPasswordReset(email);

        assertThat(notifier.sent()).isEmpty();
        assertThat(resetTokenRepository.all()).isEmpty();
    }

    @Test
    void aUserGetsAtMostThreeResetLinksPerHour() {
        service.signUp(UserFixtures.EMAIL, UserFixtures.FULL_NAME, UserFixtures.PASSWORD);
        for (int request = 0; request < 3; request++) {
            service.requestPasswordReset(UserFixtures.EMAIL);
            clock.advance(Duration.ofMinutes(10));
        }

        service.requestPasswordReset(UserFixtures.EMAIL);

        assertThat(notifier.sent()).hasSize(3);
        assertThat(resetTokenRepository.all()).hasSize(3);
        PasswordResetToken lastSent = storedTokenOf(notifier.last().orElseThrow().rawToken());
        assertThat(lastSent.isUsable(clock.instant())).as("the last link keeps working").isTrue();
    }

    @Test
    void anHourAfterTheFirstLinkTheUserCanGetANewOne() {
        service.signUp(UserFixtures.EMAIL, UserFixtures.FULL_NAME, UserFixtures.PASSWORD);
        for (int request = 0; request < 3; request++) {
            service.requestPasswordReset(UserFixtures.EMAIL);
        }
        clock.advance(Duration.ofMinutes(60).plusSeconds(1));

        service.requestPasswordReset(UserFixtures.EMAIL);

        assertThat(notifier.sent()).hasSize(4);
    }

    @Test
    void theLimitIsPerUser() {
        service.signUp(UserFixtures.EMAIL, UserFixtures.FULL_NAME, UserFixtures.PASSWORD);
        service.signUp("otro.usuario@rumi.pe", UserFixtures.FULL_NAME, UserFixtures.PASSWORD);
        for (int request = 0; request < 3; request++) {
            service.requestPasswordReset(UserFixtures.EMAIL);
        }

        service.requestPasswordReset("otro.usuario@rumi.pe");

        assertThat(notifier.sent()).hasSize(4);
    }

    @Test
    void aSecondPasswordResetRequestInvalidatesTheFirstLink() {
        service.signUp(UserFixtures.EMAIL, UserFixtures.FULL_NAME, UserFixtures.PASSWORD);
        service.requestPasswordReset(UserFixtures.EMAIL);
        clock.advance(Duration.ofMinutes(5));

        service.requestPasswordReset(UserFixtures.EMAIL);

        assertThat(notifier.sent()).hasSize(2);
        PasswordResetToken first = storedTokenOf(notifier.sent().get(0).rawToken());
        PasswordResetToken second = storedTokenOf(notifier.sent().get(1).rawToken());
        assertThat(first.isUsable(clock.instant())).isFalse();
        assertThat(second.isUsable(clock.instant())).isTrue();
    }

    @Test
    void resettingThePasswordWithAValidLinkChangesTheHashAndUsesUpTheLink() {
        User registered = service.signUp(UserFixtures.EMAIL, UserFixtures.FULL_NAME, UserFixtures.PASSWORD);
        service.requestPasswordReset(UserFixtures.EMAIL);
        String rawToken = notifier.last().orElseThrow().rawToken();
        clock.advance(Duration.ofMinutes(10));

        service.resetPassword(rawToken, NEW_PASSWORD);

        assertThat(userRepository.findById(registered.getId())).hasValueSatisfying(user -> {
            assertThat(user.getPasswordHash()).isEqualTo(FakePasswordHasher.PREFIX + NEW_PASSWORD);
            assertThat(user.getEmail()).isEqualTo(registered.getEmail());
            assertThat(user.getRole()).isEqualTo(registered.getRole());
        });
        assertThat(storedTokenOf(rawToken).getUsedAt()).isEqualTo(clock.instant());
    }

    @Test
    void choosingThePasswordWithTheActivationLinkActivatesAnAccountCreatedByTheStaff() {
        User invited = userRepository.save(User.invite(UUID.randomUUID(), new EmailAddress("carla.rojas@rumi.pe"),
                "Carla Rojas", Role.RESIDENT, passwordHasher.hash("unknown-secret"), clock.instant()));
        resetLinks.issue(invited, ResetLinkIssuer.Purpose.ACCOUNT_ACTIVATION, clock.instant());
        CapturingPasswordResetNotifier.SentLink link = notifier.last().orElseThrow();
        assertThat(link.activation()).isTrue();
        assertThat(link.expiresAt()).isEqualTo(clock.instant().plus(Duration.ofHours(72)));
        assertThatThrownBy(() -> service.signIn("carla.rojas@rumi.pe", NEW_PASSWORD))
                .isInstanceOf(InvalidCredentialsException.class);

        clock.advance(Duration.ofHours(70));
        service.resetPassword(link.rawToken(), NEW_PASSWORD);

        assertThat(userRepository.findById(invited.getId()).orElseThrow().getAccount().status())
                .isEqualTo(UserStatus.ACTIVE);
        assertThat(outbox.profiles).extracting(event -> event.status()).containsExactly("ACTIVE");
        assertThat(audit).extracting(AuditEntry::type).containsExactly("USER_ACTIVATED");
        assertThat(service.signIn("carla.rojas@rumi.pe", NEW_PASSWORD).user().getId()).isEqualTo(invited.getId());
    }

    @Test
    void afterAResetTheOldPasswordNoLongerSignsInAndTheNewOneDoes() {
        service.signUp(UserFixtures.EMAIL, UserFixtures.FULL_NAME, UserFixtures.PASSWORD);
        service.requestPasswordReset(UserFixtures.EMAIL);

        service.resetPassword(notifier.last().orElseThrow().rawToken(), NEW_PASSWORD);

        assertThatThrownBy(() -> service.signIn(UserFixtures.EMAIL, UserFixtures.PASSWORD))
                .isInstanceOf(InvalidCredentialsException.class);
        assertThat(service.signIn(UserFixtures.EMAIL, NEW_PASSWORD).user().getEmail().value())
                .isEqualTo(UserFixtures.EMAIL);
    }

    @Test
    void aResetInvalidatesEveryOtherUnusedLinkOfTheUser() {
        User registered = service.signUp(UserFixtures.EMAIL, UserFixtures.FULL_NAME, UserFixtures.PASSWORD);
        service.requestPasswordReset(UserFixtures.EMAIL);
        String rawToken = notifier.last().orElseThrow().rawToken();
        PasswordResetToken other = resetTokenRepository.save(PasswordResetToken.issue(UUID.randomUUID(),
                registered.getId(), "f".repeat(64), clock.instant(), RESET_TOKEN_LIFETIME));

        service.resetPassword(rawToken, NEW_PASSWORD);

        assertThat(resetTokenRepository.findByTokenHash(other.getTokenHash()))
                .hasValueSatisfying(token -> assertThat(token.isUsable(clock.instant())).isFalse());
    }

    @Test
    void aLinkCannotBeUsedTwice() {
        service.signUp(UserFixtures.EMAIL, UserFixtures.FULL_NAME, UserFixtures.PASSWORD);
        service.requestPasswordReset(UserFixtures.EMAIL);
        String rawToken = notifier.last().orElseThrow().rawToken();
        service.resetPassword(rawToken, NEW_PASSWORD);

        assertThatThrownBy(() -> service.resetPassword(rawToken, "Yet-Another-Password-1"))
                .isInstanceOf(InvalidResetTokenException.class)
                .hasMessage("Invalid or expired token.");
        assertThat(service.signIn(UserFixtures.EMAIL, NEW_PASSWORD)).isNotNull();
    }

    @Test
    void aLinkExpiresAfterThirtyMinutes() {
        User registered = service.signUp(UserFixtures.EMAIL, UserFixtures.FULL_NAME, UserFixtures.PASSWORD);
        service.requestPasswordReset(UserFixtures.EMAIL);
        String rawToken = notifier.last().orElseThrow().rawToken();
        clock.advance(Duration.ofMinutes(31));

        assertThatThrownBy(() -> service.resetPassword(rawToken, NEW_PASSWORD))
                .isInstanceOf(InvalidResetTokenException.class)
                .hasMessage("Invalid or expired token.");
        assertThat(userRepository.findById(registered.getId()))
                .hasValueSatisfying(user -> assertThat(user.getPasswordHash()).isEqualTo(registered.getPasswordHash()));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   ", "unknown-token"})
    void aMissingOrUnknownLinkIsRejectedWithTheSameMessage(String rawToken) {
        service.signUp(UserFixtures.EMAIL, UserFixtures.FULL_NAME, UserFixtures.PASSWORD);

        assertThatThrownBy(() -> service.resetPassword(rawToken, NEW_PASSWORD))
                .isInstanceOf(InvalidResetTokenException.class)
                .hasMessage("Invalid or expired token.");
    }

    @Test
    void aWeakNewPasswordIsRejectedAndTheLinkStillWorksAfterwards() {
        service.signUp(UserFixtures.EMAIL, UserFixtures.FULL_NAME, UserFixtures.PASSWORD);
        service.requestPasswordReset(UserFixtures.EMAIL);
        String rawToken = notifier.last().orElseThrow().rawToken();
        int hashCallsBefore = passwordHasher.hashCalls;

        assertThatThrownBy(() -> service.resetPassword(rawToken, "short"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(PasswordPolicy.MESSAGE);
        assertThat(passwordHasher.hashCalls).isEqualTo(hashCallsBefore);
        assertThat(storedTokenOf(rawToken).isUsable(clock.instant())).isTrue();

        service.resetPassword(rawToken, NEW_PASSWORD);
        assertThat(service.signIn(UserFixtures.EMAIL, NEW_PASSWORD)).isNotNull();
    }

    @Test
    void theExceptionOfAnInvalidLinkDoesNotContainTheToken() {
        assertThatThrownBy(() -> service.resetPassword("secret-raw-token", NEW_PASSWORD))
                .hasMessageNotContaining("secret-raw-token");
    }

    private PasswordResetToken storedTokenOf(String rawToken) {
        return resetTokenRepository.findByTokenHash(resetTokenGenerator.hash(rawToken)).orElseThrow();
    }
}
