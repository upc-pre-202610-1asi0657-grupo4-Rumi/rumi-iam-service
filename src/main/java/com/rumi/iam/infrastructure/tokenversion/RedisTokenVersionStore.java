package com.rumi.iam.infrastructure.tokenversion;

import com.rumi.iam.domain.service.TokenVersionStore;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.UUID;

/**
 * Writes {@code rumi:tv:<userId>} = token version in the Redis of the internal network, which rumi-api-gateway reads
 * on every request. No expiry: the key must outlive any token. A failure to write throws, so the change that raised
 * the version rolls back and the old tokens are never left valid by mistake.
 */
public class RedisTokenVersionStore implements TokenVersionStore {

    static final String KEY_PREFIX = "rumi:tv:";

    private final StringRedisTemplate redis;

    public RedisTokenVersionStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public void publish(UUID userId, int tokenVersion) {
        redis.opsForValue().set(KEY_PREFIX + userId, Integer.toString(tokenVersion));
    }
}
