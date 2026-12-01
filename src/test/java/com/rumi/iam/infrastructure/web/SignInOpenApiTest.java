package com.rumi.iam.infrastructure.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rumi.iam.application.AccountUnavailableException;
import com.rumi.iam.domain.model.UserStatus;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The exported contract (docs/openapi.json, which the frontend reads) tells how the sign-in answers an account that
 * cannot sign in, with the same texts the service sends, and lists the platform roles.
 */
class SignInOpenApiTest {

    private static final JsonNode OPENAPI = read();

    @Test
    void theSignInDocumentsThe403OfEachAccountStatusWithTheRealTexts() {
        JsonNode forbidden = OPENAPI.at("/paths/~1api~1v1~1authentication~1sign-in/post/responses/403");
        assertThat(forbidden.isMissingNode()).as("403 of the sign-in in docs/openapi.json").isFalse();

        List<String> details = new ArrayList<>();
        forbidden.at("/content/application~1problem+json/examples")
                .forEach(example -> details.add(example.at("/value/detail").asText()));
        assertThat(details).containsExactlyInAnyOrder(
                new AccountUnavailableException(UserStatus.SUSPENDED).getMessage(),
                new AccountUnavailableException(UserStatus.EXPIRED).getMessage(),
                new AccountUnavailableException(UserStatus.PENDING_ACTIVATION).getMessage());
    }

    @Test
    void theRoleOfTheSignedInUserIncludesThePlatformRoles() {
        assertThat(OPENAPI.at("/components/schemas/AuthenticationResponse/properties/role/enum"))
                .extracting(JsonNode::asText)
                .containsExactlyInAnyOrder("ADMINISTRATOR", "RESIDENT", "PLATFORM_ADMIN", "PLATFORM_SUPPORT");
    }

    private static JsonNode read() {
        try {
            return new ObjectMapper().readTree(new File("docs/openapi.json"));
        } catch (IOException exception) {
            throw new IllegalStateException("docs/openapi.json cannot be read", exception);
        }
    }
}
