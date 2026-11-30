package com.rumi.iam.application;

import java.util.UUID;

/**
 * No user has that id (404).
 */
public class UserNotFoundException extends RuntimeException {

    public UserNotFoundException(UUID userId) {
        super("User " + userId + " was not found");
    }
}
