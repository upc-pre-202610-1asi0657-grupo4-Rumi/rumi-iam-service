package com.rumi.iam.domain.event;

/**
 * Transactional outbox of the IAM events. {@link #add} must run in the same transaction that changes the user:
 * either both are stored or neither is. A relay publishes the stored events afterwards.
 */
public interface IamEventOutbox {

    void add(AlertContactChanged event);

    void add(UserProfileChanged event);
}
