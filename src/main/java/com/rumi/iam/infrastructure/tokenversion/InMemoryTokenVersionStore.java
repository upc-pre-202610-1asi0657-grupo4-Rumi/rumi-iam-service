package com.rumi.iam.infrastructure.tokenversion;

import com.rumi.iam.domain.service.TokenVersionStore;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Keeps the token versions in memory (rumi.token-version.store=memory): for the dev profile and the tests, where no
 * gateway reads them.
 */
public class InMemoryTokenVersionStore implements TokenVersionStore {

    private final Map<UUID, Integer> versions = new ConcurrentHashMap<>();

    @Override
    public void publish(UUID userId, int tokenVersion) {
        versions.put(userId, tokenVersion);
    }

    public Optional<Integer> versionOf(UUID userId) {
        return Optional.ofNullable(versions.get(userId));
    }
}
