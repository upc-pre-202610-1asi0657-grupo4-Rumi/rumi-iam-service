package com.rumi.iam.domain.service;

import com.rumi.iam.domain.model.PasswordResetToken;
import com.rumi.iam.domain.model.User;

/**
 * Anti-Corruption Layer towards whatever delivers the password reset link to the user (US03), so that the
 * domain does not depend on a mail provider. Implementations build the link from the raw token and must never
 * write the token anywhere else (no log, no database, no message broker).
 */
public interface PasswordResetNotifier {

    /**
     * @param token    the stored token (its id identifies the email, so it is never sent twice)
     * @param rawToken the token that goes in the link; only its hash is stored
     */
    void notify(User user, PasswordResetToken token, String rawToken);

    /**
     * Sends the activation link of an account created by the staff of Rumi (T10c): the same kind of token, opened on
     * the same page, with its own text.
     */
    void notifyActivation(User user, PasswordResetToken token, String rawToken);
}
