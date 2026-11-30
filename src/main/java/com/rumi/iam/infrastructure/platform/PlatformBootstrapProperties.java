package com.rumi.iam.infrastructure.platform;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * rumi.platform.bootstrap.*: the platform accounts created at startup. The passwords come only from the environment
 * and never reach a log or {@link #toString()}.
 *
 * @param enabled         creates the accounts below when their credentials are set (always on in the dev profile)
 * @param adminEmail      a PLATFORM_ADMIN, in the first free slot (PLATFORM_ADMIN_EMAIL)
 * @param adminPassword   its password (PLATFORM_ADMIN_PASSWORD)
 * @param adminName       its name
 * @param supportEmail    a PLATFORM_SUPPORT, dev profile only (PLATFORM_SUPPORT_EMAIL)
 * @param supportPassword its password (PLATFORM_SUPPORT_PASSWORD)
 * @param supportName     its name
 */
@ConfigurationProperties(prefix = "rumi.platform.bootstrap")
public record PlatformBootstrapProperties(boolean enabled, String adminEmail, String adminPassword, String adminName,
                                          String supportEmail, String supportPassword, String supportName) {

    @Override
    public String toString() {
        return "PlatformBootstrapProperties[enabled=" + enabled + ", admin=" + (blank(adminEmail) ? "<none>" : "<set>")
                + ", support=" + (blank(supportEmail) ? "<none>" : "<set>") + "]";
    }

    static boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
