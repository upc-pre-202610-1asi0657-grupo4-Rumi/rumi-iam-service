package com.rumi.iam.application;

/**
 * The platform action does not fit the current state of the user (409): for example, suspending a user that is
 * already suspended, or acting on one's own account.
 */
public class PlatformActionConflictException extends RuntimeException {

    public PlatformActionConflictException(String message) {
        super(message);
    }
}
