package com.rumi.iam.infrastructure.tokenversion;

import com.rumi.iam.domain.repository.UserRepository;
import com.rumi.iam.domain.service.TokenVersionStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.util.Locale;

/**
 * Wires the TokenVersionStore of rumi.token-version.store: redis (the default, what the gateway reads) or memory (dev
 * profile and tests). An unknown value does not start. With redis, the versions above 0 are written again at startup,
 * so a Redis that lost its data does not let revoked tokens back in.
 */
@Configuration
public class TokenVersionConfiguration {

    private static final Logger LOGGER = LoggerFactory.getLogger(TokenVersionConfiguration.class);

    @Bean
    public TokenVersionStore tokenVersionStore(@Value("${rumi.token-version.store:redis}") String store,
                                               ObjectProvider<StringRedisTemplate> redis) {
        return switch (store.trim().toLowerCase(Locale.ROOT)) {
            case "redis" -> new RedisTokenVersionStore(redis.getObject());
            case "memory" -> new InMemoryTokenVersionStore();
            default -> throw new IllegalStateException(
                    "Unknown rumi.token-version.store '" + store + "'; expected redis or memory");
        };
    }

    @Bean
    public ApplicationRunner tokenVersionResync(TokenVersionStore store, UserRepository users) {
        return arguments -> {
            var revoked = users.findWithRevokedTokens();
            revoked.forEach(user -> store.publish(user.getId(), user.getAccount().tokenVersion()));
            LOGGER.info("Token versions written for {} user(s) with revoked tokens", revoked.size());
        };
    }
}
