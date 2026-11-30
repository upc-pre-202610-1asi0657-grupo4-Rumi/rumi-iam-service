package com.rumi.iam.application;

import com.rumi.iam.domain.model.UserStatus;

/**
 * The password is right but the account may not sign in (403): suspended, expired, not activated yet, or deleted.
 * Raised only after the password matched, so it never tells whether an email is registered.
 */
public class AccountUnavailableException extends RuntimeException {

    private final UserStatus status;

    public AccountUnavailableException(UserStatus status) {
        super(switch (status) {
            case SUSPENDED -> "This account is suspended. Contact the support of Rumi.";
            case EXPIRED -> "The access of this account has ended.";
            case PENDING_ACTIVATION -> "This account is not activated yet: use the link of the invitation email.";
            default -> "This account cannot sign in.";
        });
        this.status = status;
    }

    public UserStatus status() {
        return status;
    }
}
