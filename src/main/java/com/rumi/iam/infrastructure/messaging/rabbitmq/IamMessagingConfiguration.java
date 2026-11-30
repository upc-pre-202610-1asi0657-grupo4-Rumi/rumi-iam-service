package com.rumi.iam.infrastructure.messaging.rabbitmq;

import com.rumi.iam.domain.event.UserProfileChanged;
import com.rumi.iam.domain.event.AlertContactChanged;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.autoconfigure.amqp.RabbitTemplateCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Queues of IAM on the Building Management exchange, and the exchange where IAM publishes its own events. A message
 * that cannot be applied goes to the dead letter queue instead of being redelivered forever.
 */
@Configuration
public class IamMessagingConfiguration {

    public static final String BUILDING_MANAGEMENT_EXCHANGE = "rumi.building-management.events";
    public static final String BUILDING_REGISTERED_ROUTING_KEY = "building-management.building.registered";
    public static final String BUILDING_REGISTERED_QUEUE = "rumi.iam.building-registered";
    public static final String BUILDING_REGISTERED_DLQ = BUILDING_REGISTERED_QUEUE + ".dlq";
    public static final String RESIDENT_JOINED_ROUTING_KEY = "building-management.resident.joined";
    public static final String RESIDENT_JOINED_QUEUE = "rumi.iam.resident-joined-building";
    public static final String RESIDENT_JOINED_DLQ = RESIDENT_JOINED_QUEUE + ".dlq";
    /** IAM declares no queues on its exchange: each consumer declares and binds its own. */
    public static final String IAM_EXCHANGE = "rumi.iam.events";
    public static final String ALERT_CONTACT_CHANGED_ROUTING_KEY = "iam.alert-contact.changed";
    public static final String USER_PROFILE_CHANGED_ROUTING_KEY = "iam.user-profile.changed";

    @Bean
    public TopicExchange iamEventsExchange() {
        return new TopicExchange(IAM_EXCHANGE, true, false);
    }

    static String routingKeyFor(String eventType) {
        if (AlertContactChanged.EVENT_TYPE.equals(eventType)) {
            return ALERT_CONTACT_CHANGED_ROUTING_KEY;
        }
        if (UserProfileChanged.EVENT_TYPE.equals(eventType)) {
            return USER_PROFILE_CHANGED_ROUTING_KEY;
        }
        throw new IllegalArgumentException("No routing key for event type " + eventType);
    }

    @Bean
    public TopicExchange buildingManagementEventsExchange() {
        return new TopicExchange(BUILDING_MANAGEMENT_EXCHANGE, true, false);
    }

    @Bean
    public Queue buildingRegisteredQueue() {
        return QueueBuilder.durable(BUILDING_REGISTERED_QUEUE)
                .deadLetterExchange("")
                .deadLetterRoutingKey(BUILDING_REGISTERED_DLQ)
                .build();
    }

    @Bean
    public Queue buildingRegisteredDeadLetterQueue() {
        return QueueBuilder.durable(BUILDING_REGISTERED_DLQ).build();
    }

    @Bean
    public Queue residentJoinedQueue() {
        return QueueBuilder.durable(RESIDENT_JOINED_QUEUE)
                .deadLetterExchange("")
                .deadLetterRoutingKey(RESIDENT_JOINED_DLQ)
                .build();
    }

    @Bean
    public Queue residentJoinedDeadLetterQueue() {
        return QueueBuilder.durable(RESIDENT_JOINED_DLQ).build();
    }

    @Bean
    public Binding residentJoinedBinding(Queue residentJoinedQueue, TopicExchange buildingManagementEventsExchange) {
        return BindingBuilder.bind(residentJoinedQueue)
                .to(buildingManagementEventsExchange)
                .with(RESIDENT_JOINED_ROUTING_KEY);
    }

    @Bean
    public Binding buildingRegisteredBinding(Queue buildingRegisteredQueue, TopicExchange buildingManagementEventsExchange) {
        return BindingBuilder.bind(buildingRegisteredQueue)
                .to(buildingManagementEventsExchange)
                .with(BUILDING_REGISTERED_ROUTING_KEY);
    }

    /**
     * The outbox relay publishes on its own connection: while the broker is down, the listeners retrying to connect
     * never hold it up, so a failed attempt is recorded and backed off at once (and a publisher never blocks the
     * consumers).
     */
    @Bean
    public RabbitTemplateCustomizer publisherConnection() {
        return template -> template.setUsePublisherConnection(true);
    }
}
