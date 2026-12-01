package com.rumi.iam.infrastructure.web;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Injects the {@link com.rumi.iam.application.PlatformActor} from X-User-Id and X-Role, set by the API gateway after
 * validating the JWT. A missing or malformed X-User-Id gives 401; a role that is not PLATFORM_ADMIN or
 * PLATFORM_SUPPORT gives 403 (defence in depth: the gateway already restricts /api/v1/platform/** to them).
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface CurrentPlatformActor {
}
