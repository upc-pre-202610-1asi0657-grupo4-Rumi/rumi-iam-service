package com.rumi.iam.infrastructure.messaging.rabbitmq;

import com.rumi.iam.infrastructure.messaging.outbox.OutboxMessage;
import com.rumi.iam.infrastructure.messaging.outbox.OutboxProperties;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.testcontainers.containers.RabbitMQContainer;

import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Publishes to a real RabbitMQ with publisher confirms and mandatory messages, as the relay does in Docker Compose.
 */
class RabbitOutboxPublisherTest {

    private static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3.13-management");
    private static final String QUEUE = "test.notification.alert-contact-changed";
    private static final OutboxProperties PROPERTIES = new OutboxProperties(
            new OutboxProperties.Relay(true, null, 0, 0, null, null, Duration.ofSeconds(5)), null);

    private static CachingConnectionFactory connectionFactory;
    private static RabbitAdmin admin;
    private static RabbitTemplate template;

    @BeforeAll
    static void startBroker() {
        RABBIT.start();
        connectionFactory = confirmingConnectionFactory(RABBIT.getHost(), RABBIT.getAmqpPort());
        connectionFactory.setUsername(RABBIT.getAdminUsername());
        connectionFactory.setPassword(RABBIT.getAdminPassword());
        admin = new RabbitAdmin(connectionFactory);
        admin.declareExchange(new TopicExchange(IamMessagingConfiguration.IAM_EXCHANGE, true, false));
        template = mandatoryTemplate(connectionFactory);
    }

    @AfterAll
    static void stopBroker() {
        connectionFactory.destroy();
        RABBIT.stop();
    }

    @BeforeEach
    void removeTheConsumerQueue() {
        admin.deleteQueue(QUEUE);
    }

    @Test
    void publishesTheJsonPayloadWithTheEventIdAndWaitsForTheConfirm() {
        bindConsumerQueue();
        UUID eventId = UUID.randomUUID();
        String payload = "{\"eventId\":\"" + eventId + "\",\"userId\":\"c1d2e3f4-a5b6-4c7d-8e9f-0a1b2c3d4e5f\","
                + "\"buildingIds\":[\"7a9b3c1d-2e4f-4b6a-8c0d-1e2f3a4b5c6d\"],\"email\":\"ana@rumi.pe\","
                + "\"occurredAt\":\"2026-11-28T06:00:00Z\"}";

        new RabbitOutboxPublisher(template, PROPERTIES).publish(new OutboxMessage(eventId, "AlertContactChanged", payload));

        Message received = template.receive(QUEUE, 5000);
        assertThat(received).isNotNull();
        assertThat(new String(received.getBody(), StandardCharsets.UTF_8)).isEqualTo(payload);
        assertThat(received.getMessageProperties().getMessageId()).isEqualTo(eventId.toString());
        assertThat(received.getMessageProperties().getContentType()).isEqualTo("application/json");
        assertThat(received.getMessageProperties().getType()).isEqualTo("AlertContactChanged");
        assertThat(received.getMessageProperties().getReceivedRoutingKey())
                .isEqualTo("iam.alert-contact.changed");
    }

    @Test
    void anEventThatNoQueueReceivesIsAFailureSoItStaysInTheOutbox() {
        RabbitOutboxPublisher publisher = new RabbitOutboxPublisher(template, PROPERTIES);
        OutboxMessage message = new OutboxMessage(UUID.randomUUID(), "AlertContactChanged", "{}");

        assertThatThrownBy(() -> publisher.publish(message))
                .isInstanceOf(OutboxPublishException.class)
                .hasMessage("No queue is bound to routing key iam.alert-contact.changed");
    }

    @Test
    void anUnreachableBrokerIsAFailure() throws Exception {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        CachingConnectionFactory unreachable = confirmingConnectionFactory("localhost", closedPort);
        try {
            RabbitOutboxPublisher publisher = new RabbitOutboxPublisher(mandatoryTemplate(unreachable), PROPERTIES);

            assertThatThrownBy(() -> publisher.publish(
                    new OutboxMessage(UUID.randomUUID(), "AlertContactChanged", "{}")))
                    .isInstanceOf(AmqpConnectException.class);
        } finally {
            unreachable.destroy();
        }
    }

    private static void bindConsumerQueue() {
        Queue queue = new Queue(QUEUE, false, false, true);
        admin.declareQueue(queue);
        admin.declareBinding(BindingBuilder.bind(queue)
                .to(new TopicExchange(IamMessagingConfiguration.IAM_EXCHANGE))
                .with(IamMessagingConfiguration.ALERT_CONTACT_CHANGED_ROUTING_KEY));
    }

    private static CachingConnectionFactory confirmingConnectionFactory(String host, int port) {
        CachingConnectionFactory factory = new CachingConnectionFactory(host, port);
        factory.setPublisherConfirmType(CachingConnectionFactory.ConfirmType.CORRELATED);
        factory.setPublisherReturns(true);
        return factory;
    }

    private static RabbitTemplate mandatoryTemplate(CachingConnectionFactory factory) {
        RabbitTemplate rabbitTemplate = new RabbitTemplate(factory);
        rabbitTemplate.setMandatory(true);
        return rabbitTemplate;
    }
}
