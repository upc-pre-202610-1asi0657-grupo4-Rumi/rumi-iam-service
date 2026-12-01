package com.rumi.iam.infrastructure.messaging.rabbitmq;

import com.rumi.iam.PostgresTestContainer;
import com.rumi.iam.domain.model.AuditEntry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.RabbitMQContainer;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The platform queues of IAM (T10b) on a real RabbitMQ and PostgreSQL. Messages are published as raw JSON, exactly as
 * Billing, Building and Notification do.
 */
@SpringBootTest(properties = {
        "spring.rabbitmq.listener.simple.auto-startup=true",
        "spring.rabbitmq.listener.simple.retry.initial-interval=100ms"
})
@ActiveProfiles("test")
@Import(PostgresTestContainer.class)
class PlatformEventsSubscriberIntegrationTest {

    private static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3.13-management");
    private static final UUID OWNER = UUID.fromString("c1d2e3f4-a5b6-4c7d-8e9f-0a1b2c3d4e5f");
    private static final UUID BUILDING = UUID.fromString("7a9b3c1d-2e4f-4b6a-8c0d-1e2f3a4b5c6d");
    private static final Instant T0 = Instant.parse("2026-11-29T10:00:00Z");

    static {
        RABBIT.start();
    }

    @DynamicPropertySource
    static void rabbitProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.rabbitmq.host", RABBIT::getHost);
        registry.add("spring.rabbitmq.port", RABBIT::getAmqpPort);
        registry.add("spring.rabbitmq.username", RABBIT::getAdminUsername);
        registry.add("spring.rabbitmq.password", RABBIT::getAdminPassword);
    }

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void startClean() {
        jdbcTemplate.update("DELETE FROM processed_events");
        jdbcTemplate.update("DELETE FROM user_subscriptions");
        jdbcTemplate.update("DELETE FROM audit_entries");
        for (String dlq : List.of(PlatformEventsMessagingConfiguration.SUBSCRIPTION_CHANGED_DLQ,
                PlatformEventsMessagingConfiguration.AUDIT_DLQ)) {
            while (rabbitTemplate.receive(dlq) != null) {
                // drain the dead letters of earlier tests
            }
        }
    }

    @Test
    void aSubscriptionIsKeptOnceAndGoesToTheTimelineOfItsOwner() {
        UUID eventId = UUID.randomUUID();
        String event = "{\"eventId\":\"" + eventId + "\",\"subscriptionId\":\"" + UUID.randomUUID()
                + "\",\"buildingId\":\"" + BUILDING + "\",\"ownerId\":\"" + OWNER + "\",\"planCode\":\"MONTHLY\","
                + "\"status\":\"ACTIVE\",\"startsAt\":\"" + T0 + "\",\"expiresAt\":\"" + T0.plus(Duration.ofDays(30))
                + "\",\"occurredAt\":\"" + T0 + "\"}";

        publish(PlatformEventsMessagingConfiguration.BILLING_EXCHANGE,
                PlatformEventsMessagingConfiguration.SUBSCRIPTION_CHANGED_ROUTING_KEY, event);
        publish(PlatformEventsMessagingConfiguration.BILLING_EXCHANGE,
                PlatformEventsMessagingConfiguration.SUBSCRIPTION_CHANGED_ROUTING_KEY, event);

        awaitUntil(() -> count("SELECT count(*) FROM processed_events WHERE event_id = '" + eventId + "'") == 1);
        sleep(Duration.ofSeconds(1));
        assertThat(jdbcTemplate.queryForList("SELECT plan_code || ' ' || status FROM user_subscriptions"
                + " WHERE user_id = ?", String.class, OWNER)).containsExactly("MONTHLY ACTIVE");
        assertThat(types()).containsExactly("SUBSCRIPTION_CHANGED");
    }

    @Test
    void theEventsOfTheOtherServicesGoToTheTimelineOnceWithoutPersonalData() {
        UUID payment = UUID.randomUUID();
        String paymentRecorded = "{\"eventId\":\"" + payment + "\",\"paymentId\":\"" + UUID.randomUUID()
                + "\",\"subscriptionId\":\"" + UUID.randomUUID() + "\",\"buildingId\":\"" + BUILDING
                + "\",\"ownerId\":\"" + OWNER + "\",\"amount\":199.00,\"currency\":\"PEN\",\"status\":\"APPROVED\","
                + "\"provider\":\"FAKE\",\"method\":\"visa\",\"occurredAt\":\"" + T0 + "\"}";
        publish(PlatformEventsMessagingConfiguration.BILLING_EXCHANGE,
                PlatformEventsMessagingConfiguration.PAYMENT_RECORDED_ROUTING_KEY, paymentRecorded);
        publish(PlatformEventsMessagingConfiguration.BILLING_EXCHANGE,
                PlatformEventsMessagingConfiguration.PAYMENT_RECORDED_ROUTING_KEY, paymentRecorded);
        publish(IamMessagingConfiguration.BUILDING_MANAGEMENT_EXCHANGE,
                PlatformEventsMessagingConfiguration.INVITATION_CREATED_ROUTING_KEY,
                "{\"eventId\":\"" + UUID.randomUUID() + "\",\"invitationId\":\"" + UUID.randomUUID()
                        + "\",\"buildingId\":\"" + BUILDING + "\",\"invitedBy\":\"" + OWNER
                        + "\",\"occupancy\":\"OWNER\",\"expiresAt\":\"" + T0.plus(Duration.ofDays(7))
                        + "\",\"occurredAt\":\"" + T0.plusSeconds(1) + "\"}");
        publish(PlatformEventsMessagingConfiguration.NOTIFICATION_EXCHANGE,
                PlatformEventsMessagingConfiguration.ALERT_ACKNOWLEDGED_ROUTING_KEY, alert(T0.plusSeconds(2)));
        publish(PlatformEventsMessagingConfiguration.NOTIFICATION_EXCHANGE,
                PlatformEventsMessagingConfiguration.ALERT_RESOLVED_ROUTING_KEY, alert(T0.plusSeconds(3)));

        awaitUntil(() -> types().size() == 4);
        sleep(Duration.ofSeconds(1));
        assertThat(types()).containsExactly("PAYMENT_RECORDED", "INVITATION_CREATED", "ALERT_ACKNOWLEDGED",
                "ALERT_RESOLVED");
        assertThat(jdbcTemplate.queryForObject("SELECT details ->> 'amount' FROM audit_entries WHERE event_id = ?",
                String.class, payment)).isEqualTo("199.00");
        assertThat(jdbcTemplate.queryForList("SELECT DISTINCT source FROM audit_entries ORDER BY source",
                String.class)).containsExactly("billing", "building", "notification");
    }

    @Test
    void aPlatformSubscriptionCorrectionUpdatesTheProjectionAndAuditOnce() {
        UUID eventId = UUID.randomUUID();
        UUID subscriptionId = UUID.randomUUID();
        UUID actor = UUID.randomUUID();
        Instant expiresAt = T0.plus(Duration.ofDays(60));
        String event = "{\"eventId\":\"" + eventId + "\",\"subscriptionId\":\"" + subscriptionId
                + "\",\"buildingId\":\"" + BUILDING + "\",\"ownerId\":\"" + OWNER
                + "\",\"planCode\":\"MONTHLY\",\"status\":\"ACTIVE\",\"startsAt\":\"" + T0
                + "\",\"expiresAt\":\"" + expiresAt + "\",\"actorId\":\"" + actor
                + "\",\"actorRole\":\"PLATFORM_ADMIN\",\"correction\":\"EXPIRY_EXTENDED\","
                + "\"previousExpiresAt\":\"" + T0.plus(Duration.ofDays(30)) + "\","
                + "\"reason\":\"Approved support ticket 1240\",\"occurredAt\":\"" + T0.plusSeconds(1)
                + "\"}";

        publish(PlatformEventsMessagingConfiguration.BILLING_EXCHANGE,
                PlatformEventsMessagingConfiguration.SUBSCRIPTION_CHANGED_ROUTING_KEY, event);
        publish(PlatformEventsMessagingConfiguration.BILLING_EXCHANGE,
                PlatformEventsMessagingConfiguration.SUBSCRIPTION_CHANGED_ROUTING_KEY, event);

        awaitUntil(() -> count("SELECT count(*) FROM processed_events WHERE event_id = '" + eventId + "'") == 1);
        awaitUntil(() -> types().contains(AuditEntry.PLATFORM_SUBSCRIPTION_CORRECTED));
        sleep(Duration.ofSeconds(1));
        assertThat(types()).containsExactly(AuditEntry.PLATFORM_SUBSCRIPTION_CORRECTED);
        assertThat(jdbcTemplate.queryForObject("SELECT plan_code || ' ' || status FROM user_subscriptions"
                + " WHERE subscription_id = ?", String.class, subscriptionId)).isEqualTo("MONTHLY ACTIVE");
        assertThat(jdbcTemplate.queryForObject("SELECT EXTRACT(EPOCH FROM expires_at)::bigint FROM user_subscriptions"
                + " WHERE subscription_id = ?", Long.class, subscriptionId)).isEqualTo(expiresAt.getEpochSecond());
        assertThat(jdbcTemplate.queryForObject("SELECT actor_id FROM audit_entries WHERE event_id = ?", UUID.class,
                eventId)).isEqualTo(actor);
        assertThat(jdbcTemplate.queryForObject("SELECT actor_role FROM audit_entries WHERE event_id = ?", String.class,
                eventId)).isEqualTo("PLATFORM_ADMIN");
        assertThat(jdbcTemplate.queryForObject("SELECT reason FROM audit_entries WHERE event_id = ?", String.class,
                eventId)).isEqualTo("Approved support ticket 1240");
        assertThat(jdbcTemplate.queryForObject("SELECT details ->> 'correction' FROM audit_entries WHERE event_id = ?",
                String.class, eventId)).isEqualTo("EXPIRY_EXTENDED");
    }

    @Test
    void anIncompleteMessageGoesToTheDeadLetterQueue() {
        publish(PlatformEventsMessagingConfiguration.BILLING_EXCHANGE,
                PlatformEventsMessagingConfiguration.PAYMENT_RECORDED_ROUTING_KEY,
                "{\"eventId\":\"" + UUID.randomUUID() + "\"}");
        publish(PlatformEventsMessagingConfiguration.BILLING_EXCHANGE,
                PlatformEventsMessagingConfiguration.SUBSCRIPTION_CHANGED_ROUTING_KEY, "not json");

        assertThat(rabbitTemplate.receive(PlatformEventsMessagingConfiguration.AUDIT_DLQ, 10_000)).isNotNull();
        assertThat(rabbitTemplate.receive(PlatformEventsMessagingConfiguration.SUBSCRIPTION_CHANGED_DLQ, 10_000))
                .isNotNull();
        assertThat(types()).isEmpty();
    }

    private static String alert(Instant occurredAt) {
        return "{\"eventId\":\"" + UUID.randomUUID() + "\",\"alertId\":\"" + UUID.randomUUID() + "\",\"buildingId\":\""
                + BUILDING + "\",\"userId\":\"" + OWNER + "\",\"occurredAt\":\"" + occurredAt + "\"}";
    }

    private void publish(String exchange, String routingKey, String json) {
        MessageProperties properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        rabbitTemplate.send(exchange, routingKey, new Message(json.getBytes(StandardCharsets.UTF_8), properties));
    }

    private List<String> types() {
        return jdbcTemplate.queryForList("SELECT type FROM audit_entries WHERE subject_user_id = ? ORDER BY occurred_at",
                String.class, OWNER);
    }

    private int count(String sql) {
        Integer count = jdbcTemplate.queryForObject(sql, Integer.class);
        return count == null ? 0 : count;
    }

    private static void awaitUntil(BooleanSupplier condition) {
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("Condition not met within 10 seconds");
            }
            sleep(Duration.ofMillis(100));
        }
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration.toMillis());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }
}
