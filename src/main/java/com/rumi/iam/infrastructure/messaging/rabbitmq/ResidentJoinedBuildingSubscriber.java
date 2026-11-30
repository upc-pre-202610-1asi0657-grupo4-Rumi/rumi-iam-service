package com.rumi.iam.infrastructure.messaging.rabbitmq;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rumi.iam.application.BuildingMembershipApplicationService;
import com.rumi.iam.application.MembershipRejectedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import java.io.IOException;

/**
 * Links the resident to the building whose invitation it accepted. Same contract rules as
 * BuildingRegisteredSubscriber: the JSON is read here, malformed messages, unknown users and users who are not
 * residents go to the dead letter queue, and the same event delivered twice is applied once.
 */
@Component
public class ResidentJoinedBuildingSubscriber {

    private static final Logger LOGGER = LoggerFactory.getLogger(ResidentJoinedBuildingSubscriber.class);

    private final BuildingMembershipApplicationService membershipService;
    private final ObjectMapper objectMapper;

    public ResidentJoinedBuildingSubscriber(BuildingMembershipApplicationService membershipService,
                                            ObjectMapper objectMapper) {
        this.membershipService = membershipService;
        this.objectMapper = objectMapper.copy().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
    }

    @RabbitListener(queues = IamMessagingConfiguration.RESIDENT_JOINED_QUEUE)
    public void onResidentJoinedBuilding(Message message) {
        ResidentJoinedBuildingMessage event = read(message);
        try {
            boolean applied = membershipService.linkResident(event.eventId(), event.buildingId(), event.residentId(),
                    event.occurredAt());
            if (applied) {
                LOGGER.info("Linked resident {} to building {} (event {})",
                        event.residentId(), event.buildingId(), event.eventId());
            } else {
                LOGGER.info("ResidentJoinedBuilding {} was already applied; discarded", event.eventId());
            }
        } catch (MembershipRejectedException rejected) {
            throw new AmqpRejectAndDontRequeueException(
                    "ResidentJoinedBuilding " + event.eventId() + " rejected: " + rejected.getMessage(), rejected);
        } catch (DataIntegrityViolationException concurrentDuplicate) {
            LOGGER.info("ResidentJoinedBuilding {} was applied by a concurrent delivery; discarded", event.eventId());
        }
    }

    private ResidentJoinedBuildingMessage read(Message message) {
        try {
            ResidentJoinedBuildingMessage event =
                    objectMapper.readValue(message.getBody(), ResidentJoinedBuildingMessage.class);
            if (event == null || !event.isComplete()) {
                throw new AmqpRejectAndDontRequeueException("ResidentJoinedBuilding message is missing fields");
            }
            return event;
        } catch (IOException malformed) {
            throw new AmqpRejectAndDontRequeueException("ResidentJoinedBuilding message is not valid JSON", malformed);
        }
    }
}
