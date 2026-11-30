package com.rumi.iam.infrastructure.security;

import com.rumi.iam.UserFixtures;
import com.rumi.iam.domain.model.EmailAddress;
import com.rumi.iam.domain.model.Role;
import com.rumi.iam.domain.model.User;
import com.rumi.iam.domain.service.IssuedToken;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidationException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Contract test with rumi-api-gateway: issued tokens are decoded by {@link GatewayJwtDecoder}, built exactly
 * as the gateway's {@code JwtDecoderConfiguration}.
 */
class GatewayTokenCompatibilityTest {

    private static final String SECRET = "test-only-secret-not-for-production-32b!";
    private static final String OTHER_SECRET = "another-test-only-secret-the-gateway-does-not-know";

    private final Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);

    @Test
    void theGatewayAcceptsTheTokenOfANewAdministrator() {
        User administrator = UserFixtures.administrator();

        IssuedToken token = issuer(SECRET, now).issue(administrator, now);
        Jwt jwt = GatewayJwtDecoder.create(SECRET).decode(token.value());

        assertThat(jwt.getHeaders()).containsEntry("alg", "HS256");
        assertThat(jwt.getSubject()).isEqualTo(UserFixtures.USER_ID.toString());
        assertThat(jwt.getClaimAsString("role")).isEqualTo("ADMINISTRATOR");
        assertThat(jwt.hasClaim("buildingIds")).as("buildingIds must be present, even when empty").isTrue();
        assertThat(jwt.getClaimAsStringList("buildingIds")).isEmpty();
        assertThat(jwt.getIssuedAt()).isEqualTo(now);
        assertThat(jwt.getExpiresAt()).isEqualTo(now.plus(Duration.ofMinutes(15)));
        assertThat(token.expiresAt()).isEqualTo(jwt.getExpiresAt());
    }

    @Test
    void theGatewayAcceptsTheBuildingIdsOfAResident() {
        UUID building = UUID.fromString("3f2c8a10-6b7d-4e9f-a1b2-c3d4e5f60718");
        User resident = new User(UUID.randomUUID(), new EmailAddress("luis@rumi.pe"), "Luis Quispe",
                UserFixtures.PASSWORD_HASH, Role.RESIDENT, Set.of(building), UserFixtures.CREATED_AT);

        Jwt jwt = GatewayJwtDecoder.create(SECRET).decode(issuer(SECRET, now).issue(resident, now).value());

        assertThat(jwt.getClaimAsString("role")).isEqualTo("RESIDENT");
        assertThat(jwt.getClaimAsStringList("buildingIds")).containsExactly(building.toString());
    }

    @Test
    void theTokenCarriesNoPersonalDataBeyondTheContract() {
        Jwt jwt = GatewayJwtDecoder.create(SECRET).decode(issuer(SECRET, now).issue(UserFixtures.administrator(), now).value());

        assertThat(jwt.getClaims().keySet())
                .containsExactlyInAnyOrder("sub", "role", "buildingIds", "auth_time", "tv", "iat", "exp");
    }

    @Test
    void aPlatformTokenCarriesItsRoleNoBuildingsAndTheTokenVersion() {
        User admin = User.registerPlatformAdmin(UUID.randomUUID(), new EmailAddress("admin@rumi.pe"), "Admin Rumi",
                UserFixtures.PASSWORD_HASH, 1, UserFixtures.CREATED_AT).revokeSessions();

        Jwt jwt = GatewayJwtDecoder.create(SECRET).decode(issuer(SECRET, now).issue(admin, now).value());

        assertThat(jwt.getClaimAsString("role")).isEqualTo("PLATFORM_ADMIN");
        assertThat(jwt.getClaimAsStringList("buildingIds")).isEmpty();
        assertThat(((Number) jwt.getClaim("tv")).intValue()).isEqualTo(1);
    }

    @Test
    void aReissuedTokenKeepsTheAuthTimeOfThePasswordSignInAndTheGatewayAcceptsIt() {
        Instant signedInAt = now.minus(Duration.ofHours(3));

        Jwt jwt = GatewayJwtDecoder.create(SECRET).decode(
                issuer(SECRET, now).issue(UserFixtures.administrator(), signedInAt).value());

        assertThat(((Number) jwt.getClaim("auth_time")).longValue()).isEqualTo(signedInAt.getEpochSecond());
        assertThat(jwt.getIssuedAt()).isEqualTo(now);
    }

    @Test
    void theGatewayRejectsATokenSignedWithAnotherSecret() {
        String token = issuer(OTHER_SECRET, now).issue(UserFixtures.administrator(), now).value();

        assertThatThrownBy(() -> GatewayJwtDecoder.create(SECRET).decode(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void theGatewayRejectsAnExpiredToken() {
        String token = issuer(SECRET, now.minus(Duration.ofHours(2))).issue(UserFixtures.administrator(), now.minus(Duration.ofHours(2))).value();

        assertThatThrownBy(() -> GatewayJwtDecoder.create(SECRET).decode(token)).isInstanceOf(JwtValidationException.class);
    }

    @Test
    void usesTheConfiguredExpiration() {
        JwtSecurityProperties properties = new JwtSecurityProperties(SECRET, Duration.ofMinutes(30));
        NimbusJwtTokenIssuer issuer = new NimbusJwtTokenIssuer(properties, Clock.fixed(now, ZoneOffset.UTC));

        assertThat(issuer.issue(UserFixtures.administrator(), now).expiresAt()).isEqualTo(now.plus(Duration.ofMinutes(30)));
    }

    private static NimbusJwtTokenIssuer issuer(String secret, Instant instant) {
        return new NimbusJwtTokenIssuer(new JwtSecurityProperties(secret, null), Clock.fixed(instant, ZoneOffset.UTC));
    }
}
