package com.rumi.iam.infrastructure.messaging.outbox;

import com.rumi.iam.domain.event.UserProfileChanged;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rumi.iam.domain.event.AlertContactChanged;
import com.rumi.iam.domain.event.IamEventOutbox;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stores the events as JSON in outbox_events. MANDATORY: it refuses to run outside the transaction that changes
 * the user, which is what makes the outbox atomic.
 */
@Component
public class JpaIamEventOutbox implements IamEventOutbox {

    private final SpringDataOutboxEventRepository repository;
    private final ObjectMapper objectMapper;

    public JpaIamEventOutbox(SpringDataOutboxEventRepository repository, ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void add(AlertContactChanged event) {
        repository.save(new OutboxEventJpaEntity(
                event.eventId(), event.userId(), AlertContactChanged.EVENT_TYPE, toJson(event), event.occurredAt()));
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void add(UserProfileChanged event) {
        repository.save(new OutboxEventJpaEntity(
                event.eventId(), event.userId(), UserProfileChanged.EVENT_TYPE, toJson(event), event.occurredAt()));
    }

    private String toJson(Object event) {
        try {
            return objectMapper.writeValueAsString(event);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Cannot serialize event " + event.getClass().getSimpleName(), exception);
        }
    }
}
