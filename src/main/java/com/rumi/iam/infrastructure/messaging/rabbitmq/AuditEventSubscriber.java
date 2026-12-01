package com.rumi.iam.infrastructure.messaging.rabbitmq;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.rumi.iam.application.AuditTrailApplicationService;
import com.rumi.iam.domain.model.AuditEntry;
import com.rumi.iam.domain.model.Role;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Writes in the audit timeline the events of other services that are about a user (T10b): InvitationCreated
 * (Building), PaymentRecorded (Billing), AlertAcknowledged and AlertResolved (Notification). PlatformSmsSent
 * (Notification, T10e) is an action of the staff: it goes to the audit log of the platform with its actor and reason,
 * with no subject user. The routing key tells
 * which event it is. Only ids, states and amounts are copied to the details, never personal data. Idempotent by the
 * eventId of the event; a malformed or incomplete message, or an unknown routing key, goes to the dead letter queue.
 */
@Component
public class AuditEventSubscriber {

    static final String PLATFORM_SMS_SENT = "PLATFORM_SMS_SENT";
    private static final Logger LOGGER = LoggerFactory.getLogger(AuditEventSubscriber.class);

    private final AuditTrailApplicationService auditTrail;
    private final ObjectMapper objectMapper;

    public AuditEventSubscriber(AuditTrailApplicationService auditTrail, ObjectMapper objectMapper) {
        this.auditTrail = auditTrail;
        // Amounts keep their exact value (199.00, not the double 199.0).
        this.objectMapper = objectMapper.copy().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
                .configure(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES, false);
    }

    @RabbitListener(queues = PlatformEventsMessagingConfiguration.AUDIT_QUEUE)
    public void onEvent(Message message) {
        String routingKey = message.getMessageProperties().getReceivedRoutingKey();
        AuditEntry entry = toEntry(routingKey, read(message));
        try {
            auditTrail.record(entry);
        } catch (DataIntegrityViolationException concurrentDuplicate) {
            LOGGER.info("Audit event {} was recorded by a concurrent delivery; discarded", entry.eventId());
        }
    }

    private AuditEntry toEntry(String routingKey, JsonNode event) {
        if (routingKey == null) {
            throw new AmqpRejectAndDontRequeueException("Audit message without routing key");
        }
        return switch (routingKey) {
            case PlatformEventsMessagingConfiguration.INVITATION_CREATED_ROUTING_KEY -> {
                UUID administrator = uuid(event, "invitedBy");
                yield AuditEntry.fromEvent(uuid(event, "eventId"), "building", AuditEntry.INVITATION_CREATED,
                        administrator, uuid(event, "buildingId"), administrator, instant(event, "occurredAt"),
                        details(event, "invitationId", "occupancy", "expiresAt"));
            }
            case PlatformEventsMessagingConfiguration.PAYMENT_RECORDED_ROUTING_KEY -> {
                UUID owner = uuid(event, "ownerId");
                yield AuditEntry.fromEvent(uuid(event, "eventId"), "billing", AuditEntry.PAYMENT_RECORDED, owner,
                        uuid(event, "buildingId"), owner, instant(event, "occurredAt"),
                        details(event, "paymentId", "subscriptionId", "amount", "currency", "status", "provider",
                                "method"));
            }
            case PlatformEventsMessagingConfiguration.ALERT_ACKNOWLEDGED_ROUTING_KEY,
                 PlatformEventsMessagingConfiguration.ALERT_RESOLVED_ROUTING_KEY -> {
                UUID user = uuid(event, "userId");
                String type = routingKey.equals(PlatformEventsMessagingConfiguration.ALERT_ACKNOWLEDGED_ROUTING_KEY)
                        ? AuditEntry.ALERT_ACKNOWLEDGED : AuditEntry.ALERT_RESOLVED;
                yield AuditEntry.fromEvent(uuid(event, "eventId"), "notification", type, user,
                        uuid(event, "buildingId"), user, instant(event, "occurredAt"), details(event, "alertId"));
            }
            case PlatformEventsMessagingConfiguration.PLATFORM_SMS_SENT_ROUTING_KEY -> platformSmsSent(event);
            default -> throw new AmqpRejectAndDontRequeueException("No audit entry for routing key " + routingKey);
        };
    }

    /** A platform SMS sent by a PLATFORM_ADMIN: actor, role and reason are kept; no phone or text ever arrives. */
    private static AuditEntry platformSmsSent(JsonNode event) {
        Role role;
        try {
            role = Role.valueOf(required(event, "actorRole"));
        } catch (IllegalArgumentException unknown) {
            throw new AmqpRejectAndDontRequeueException("Audit message has an invalid actorRole", unknown);
        }
        if (!role.isPlatform()) {
            throw new AmqpRejectAndDontRequeueException("A platform SMS must come from the staff of Rumi");
        }
        try {
            return new AuditEntry(UUID.randomUUID(), uuid(event, "eventId"), null, null, uuid(event, "actorId"), role,
                    PLATFORM_SMS_SENT, "notification", instant(event, "occurredAt"), required(event, "reason"),
                    details(event, "campaignId", "template", "recipients"));
        } catch (IllegalArgumentException invalid) {
            throw new AmqpRejectAndDontRequeueException("Audit message is not a valid platform SMS", invalid);
        }
    }

    private JsonNode read(Message message) {
        try {
            JsonNode event = objectMapper.readTree(message.getBody());
            if (event == null || !event.isObject()) {
                throw new AmqpRejectAndDontRequeueException("Audit message is not a JSON object");
            }
            return event;
        } catch (IOException malformed) {
            throw new AmqpRejectAndDontRequeueException("Audit message is not valid JSON", malformed);
        }
    }

    private static UUID uuid(JsonNode event, String field) {
        try {
            return UUID.fromString(required(event, field));
        } catch (IllegalArgumentException invalid) {
            throw new AmqpRejectAndDontRequeueException("Audit message has an invalid " + field, invalid);
        }
    }

    private static Instant instant(JsonNode event, String field) {
        try {
            return Instant.parse(required(event, field));
        } catch (DateTimeParseException invalid) {
            throw new AmqpRejectAndDontRequeueException("Audit message has an invalid " + field, invalid);
        }
    }

    private static String required(JsonNode event, String field) {
        JsonNode value = event.get(field);
        if (value == null || value.isNull() || value.asText().isBlank()) {
            throw new AmqpRejectAndDontRequeueException("Audit message is missing " + field);
        }
        return value.asText();
    }

    /** Copies only the named fields that are present, as text or number. */
    private static Map<String, Object> details(JsonNode event, String... fields) {
        Map<String, Object> details = new LinkedHashMap<>();
        for (String field : List.of(fields)) {
            JsonNode value = event.get(field);
            if (value != null && !value.isNull()) {
                details.put(field, value.isNumber() ? value.decimalValue() : value.asText());
            }
        }
        return details;
    }
}
