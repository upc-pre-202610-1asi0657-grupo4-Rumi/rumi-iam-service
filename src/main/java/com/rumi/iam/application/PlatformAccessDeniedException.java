package com.rumi.iam.application;

/**
 * The caller may not use this part of the platform (403): it is not staff of Rumi, or the action is for a
 * PLATFORM_ADMIN only.
 */
public class PlatformAccessDeniedException extends RuntimeException {

    public PlatformAccessDeniedException(String message) {
        super(message);
    }
}
