package com.rumi.iam.infrastructure.security;

import com.rumi.iam.application.PasswordResetPolicy;
import com.rumi.iam.application.TokenReissuePolicy;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;

@Configuration
@EnableConfigurationProperties({JwtSecurityProperties.class, PasswordResetProperties.class,
        TokenReissueProperties.class})
public class SecurityConfiguration {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public TokenReissuePolicy tokenReissuePolicy(TokenReissueProperties properties) {
        return new TokenReissuePolicy(properties.maxSessionAge());
    }

    @Bean
    public PasswordResetPolicy passwordResetPolicy(PasswordResetProperties properties) {
        return new PasswordResetPolicy(properties.ttl(), properties.maxRequestsPerHour());
    }
}
