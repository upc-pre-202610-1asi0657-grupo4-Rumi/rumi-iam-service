package com.rumi.iam.infrastructure.platform;

import com.rumi.iam.application.PlatformAccountService;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Every rumi.platform.support-expiry-check (1 minute) marks EXPIRED the support accounts whose access ended and
 * revokes their tokens, so an expired account stops working within a minute instead of at the end of its token.
 */
@Configuration
@EnableScheduling
public class SupportExpiryScheduler {

    private final PlatformAccountService platformAccounts;

    public SupportExpiryScheduler(PlatformAccountService platformAccounts) {
        this.platformAccounts = platformAccounts;
    }

    @Scheduled(fixedDelayString = "${rumi.platform.support-expiry-check:PT1M}",
            initialDelayString = "${rumi.platform.support-expiry-check:PT1M}")
    public void expireSupportAccounts() {
        platformAccounts.expireSupportAccounts();
    }
}
