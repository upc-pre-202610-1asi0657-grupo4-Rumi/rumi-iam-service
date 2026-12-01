package com.rumi.iam.infrastructure.messaging.rabbitmq;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rumi.iam.application.AuditTrailApplicationService;
import com.rumi.iam.domain.model.Role;
import com.rumi.iam.domain.model.UserSubscription;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Instant;
import java.util.UUID;

/**
 * Keeps the subscriptions of the users from SubscriptionChanged of Billing and records it in the timeline of the
 * owner. The body is read here, so the contract is only the JSON (unknown fields are ignored). A malformed or
 * incomplete message goes to the dead letter queue; the same event delivered twice is applied once.
 */
@Component
public class SubscriptionChangedSubscriber {

    private static final Logger LOGGER = LoggerFactory.getLogger(SubscriptionChangedSubscriber.class);

    private final AuditTrailApplicationService auditTrail;
    private final ObjectMapper objectMapper;

    public SubscriptionChangedSubscriber(AuditTrailApplicationService auditTrail, ObjectMapper objectMapper) {
        this.auditTrail = auditTrail;
        this.objectMapper = objectMapper.copy().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    @RabbitListener(queues = PlatformEventsMessagingConfiguration.SUBSCRIPTION_CHANGED_QUEUE)
    public void onSubscriptionChanged(Message message) {
        SubscriptionChangedMessage event = read(message);
        try {
            UserSubscription subscription = new UserSubscription(event.subscriptionId(), event.ownerId(),
                    event.buildingId(), event.planCode(), event.status(), event.startsAt(), event.expiresAt(),
                    event.occurredAt());
            boolean applied;
            if (event.correction() == null) {
                applied = auditTrail.applySubscriptionChanged(event.eventId(), subscription);
            } else {
                applied = auditTrail.applySubscriptionCorrection(event.eventId(), subscription, event.actorId(),
                        Role.valueOf(event.actorRole()), event.correction(), event.previousExpiresAt(), event.reason());
            }
            if (!applied) {
                LOGGER.info("SubscriptionChanged {} was already applied; discarded", event.eventId());
            }
        } catch (DataIntegrityViolationException concurrentDuplicate) {
            LOGGER.info("SubscriptionChanged {} was applied by a concurrent delivery; discarded", event.eventId());
        }
    }

    private SubscriptionChangedMessage read(Message message) {
        try {
            SubscriptionChangedMessage event = objectMapper.readValue(message.getBody(),
                    SubscriptionChangedMessage.class);
            if (event == null || !event.isComplete()) {
                throw new AmqpRejectAndDontRequeueException("SubscriptionChanged message is missing fields");
            }
            return event;
        } catch (IOException malformed) {
            throw new AmqpRejectAndDontRequeueException("SubscriptionChanged message is not valid JSON", malformed);
        }
    }

    /** JSON of rumi-billing-service on rumi.billing.events, routing key billing.subscription.changed. */
    record SubscriptionChangedMessage(UUID eventId, UUID subscriptionId, UUID buildingId, UUID ownerId,
                                      String planCode, String status, Instant startsAt, Instant expiresAt,
                                      Instant occurredAt, UUID actorId, String actorRole, String correction,
                                      Instant previousExpiresAt, String reason) {

        boolean isComplete() {
            boolean baseFieldsPresent = eventId != null && subscriptionId != null && buildingId != null
                    && ownerId != null && planCode != null && status != null && occurredAt != null;
            if (!baseFieldsPresent) {
                return false;
            }
            if (correction == null) {
                return actorId == null && actorRole == null && reason == null && previousExpiresAt == null;
            }
            return actorId != null && Role.PLATFORM_ADMIN.name().equals(actorRole)
                    && ("EXPIRY_EXTENDED".equals(correction) || "CANCELLED".equals(correction))
                    && reason != null && !reason.isBlank() && reason.length() <= 500;
        }
    }
}
