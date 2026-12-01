package com.rumi.iam.infrastructure.messaging.rabbitmq;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Queues of IAM for the platform (T10b): SubscriptionChanged of Billing (subscriptions of the users and their audit
 * timeline) and the audit queue, bound to the events of Building, Billing and Notification that go to the timeline.
 * The exchanges are declared here too, with the same parameters as in their services (topic, durable), so the
 * services can start in any order. A message that cannot be applied goes to the dead letter queue.
 */
@Configuration
public class PlatformEventsMessagingConfiguration {

    public static final String BILLING_EXCHANGE = "rumi.billing.events";
    public static final String NOTIFICATION_EXCHANGE = "rumi.notification.events";

    public static final String SUBSCRIPTION_CHANGED_ROUTING_KEY = "billing.subscription.changed";
    public static final String SUBSCRIPTION_CHANGED_QUEUE = "rumi.iam.subscription-changed";
    public static final String SUBSCRIPTION_CHANGED_DLQ = SUBSCRIPTION_CHANGED_QUEUE + ".dlq";

    public static final String INVITATION_CREATED_ROUTING_KEY = "building-management.invitation.created";
    public static final String PAYMENT_RECORDED_ROUTING_KEY = "billing.payment.recorded";
    public static final String ALERT_ACKNOWLEDGED_ROUTING_KEY = "notification.alert.acknowledged";
    public static final String ALERT_RESOLVED_ROUTING_KEY = "notification.alert.resolved";
    public static final String PLATFORM_SMS_SENT_ROUTING_KEY = "notification.platform.sms-sent";
    public static final String AUDIT_QUEUE = "rumi.iam.audit";
    public static final String AUDIT_DLQ = AUDIT_QUEUE + ".dlq";

    @Bean
    public TopicExchange billingEventsExchange() {
        return new TopicExchange(BILLING_EXCHANGE, true, false);
    }

    @Bean
    public TopicExchange notificationEventsExchange() {
        return new TopicExchange(NOTIFICATION_EXCHANGE, true, false);
    }

    @Bean
    public Queue subscriptionChangedQueue() {
        return QueueBuilder.durable(SUBSCRIPTION_CHANGED_QUEUE)
                .deadLetterExchange("")
                .deadLetterRoutingKey(SUBSCRIPTION_CHANGED_DLQ)
                .build();
    }

    @Bean
    public Queue subscriptionChangedDeadLetterQueue() {
        return QueueBuilder.durable(SUBSCRIPTION_CHANGED_DLQ).build();
    }

    @Bean
    public Binding subscriptionChangedBinding(Queue subscriptionChangedQueue, TopicExchange billingEventsExchange) {
        return BindingBuilder.bind(subscriptionChangedQueue).to(billingEventsExchange)
                .with(SUBSCRIPTION_CHANGED_ROUTING_KEY);
    }

    @Bean
    public Queue auditQueue() {
        return QueueBuilder.durable(AUDIT_QUEUE)
                .deadLetterExchange("")
                .deadLetterRoutingKey(AUDIT_DLQ)
                .build();
    }

    @Bean
    public Queue auditDeadLetterQueue() {
        return QueueBuilder.durable(AUDIT_DLQ).build();
    }

    @Bean
    public Declarables auditBindings(Queue auditQueue, TopicExchange buildingManagementEventsExchange,
                                     TopicExchange billingEventsExchange, TopicExchange notificationEventsExchange) {
        return new Declarables(
                BindingBuilder.bind(auditQueue).to(buildingManagementEventsExchange)
                        .with(INVITATION_CREATED_ROUTING_KEY),
                BindingBuilder.bind(auditQueue).to(billingEventsExchange).with(PAYMENT_RECORDED_ROUTING_KEY),
                BindingBuilder.bind(auditQueue).to(notificationEventsExchange).with(ALERT_ACKNOWLEDGED_ROUTING_KEY),
                BindingBuilder.bind(auditQueue).to(notificationEventsExchange).with(ALERT_RESOLVED_ROUTING_KEY),
                BindingBuilder.bind(auditQueue).to(notificationEventsExchange).with(PLATFORM_SMS_SENT_ROUTING_KEY));
    }
}
