package com.rumi.iam.application;

import com.rumi.iam.domain.event.IamEventOutbox;
import com.rumi.iam.domain.event.UserProfileChanged;
import com.rumi.iam.domain.model.User;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Stores UserProfileChanged in the outbox with the current name, role and status of a user (T10b). It must run
 * inside the transaction of the change.
 */
@Component
public class UserProfilePublisher {

    private final IamEventOutbox outbox;

    public UserProfilePublisher(IamEventOutbox outbox) {
        this.outbox = outbox;
    }

    public void publish(User user, Instant now) {
        outbox.add(UserProfileChanged.of(user, now));
    }
}
