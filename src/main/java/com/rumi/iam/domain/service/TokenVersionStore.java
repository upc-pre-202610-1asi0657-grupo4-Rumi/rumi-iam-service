package com.rumi.iam.domain.service;

import java.util.UUID;

/**
 * Where rumi-api-gateway reads the current token version of each user (T10a). IAM writes it whenever the version
 * changes and on every sign-in; the gateway rejects a token whose {@code tv} claim is not that version. With the redis
 * adapter a failure to write throws, so the change that raised the version rolls back instead of leaving the old
 * tokens valid.
 */
public interface TokenVersionStore {

    void publish(UUID userId, int tokenVersion);
}
