package com.rumi.iam.infrastructure.security;

/**
 * Custom claims of the issued tokens, with the names rumi-api-gateway reads. {@code sub} holds the user id.
 */
public final class JwtClaimNames {

    public static final String ROLE = "role";
    public static final String BUILDING_IDS = "buildingIds";
    /** When the user signed in with a password (epoch seconds, as in OpenID Connect). Kept by a reissue. */
    public static final String AUTH_TIME = "auth_time";
    /**
     * Version of the tokens of the user (T10a). The gateway rejects a token whose version is not the current one
     * (read from Redis), so revoking the sessions or suspending the user ends its tokens at once.
     */
    public static final String TOKEN_VERSION = "tv";

    private JwtClaimNames() {
    }
}
