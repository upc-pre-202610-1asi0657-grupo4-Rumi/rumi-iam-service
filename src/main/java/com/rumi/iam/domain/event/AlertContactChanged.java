package com.rumi.iam.domain.event;

import com.rumi.iam.domain.model.AlertPhone;
import com.rumi.iam.domain.model.DeviceToken;
import com.rumi.iam.domain.model.User;
import com.rumi.iam.domain.service.EmailMessage;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Where a user gets the alerts of its buildings: its email, its devices (Firebase tokens for push), its alert phone
 * (SMS of emergency alerts, only while the user consents) and the full list of those buildings (a snapshot, not a
 * delta). Notification replaces what it holds for the user with it, so a later event with fewer buildings or devices,
 * or without the phone, deletes what is no longer needed. Without buildings neither the email, nor the devices, nor
 * the phone are sent: they are not needed for anything (Ley 29733, minimization). They are used only to send alerts.
 * <p>
 * Published when the user joins a building, registers a device (new, moved from another user, or with another
 * platform), or gives, changes or withdraws its alert phone; later also when it changes its email or leaves a
 * building.
 */
public record AlertContactChanged(UUID eventId, UUID userId, List<UUID> buildingIds, String email, String phone,
                                  List<Device> devices, Instant occurredAt) {

    public static final String EVENT_TYPE = "AlertContactChanged";

    /**
     * A device of the user. {@code updatedAt} lets the consumer keep the newest owner of a token that moved between
     * users, whatever order the events arrive in.
     */
    public record Device(String token, String platform, Instant updatedAt) {

        public Device {
            Objects.requireNonNull(token, "Device token is required");
            Objects.requireNonNull(platform, "Device platform is required");
            Objects.requireNonNull(updatedAt, "Device update time is required");
        }

        static Device of(DeviceToken deviceToken) {
            return new Device(deviceToken.getToken(), deviceToken.getPlatform().name(), deviceToken.getUpdatedAt());
        }

        /** Never prints the token. */
        @Override
        public String toString() {
            return "Device[platform=" + platform + ", updatedAt=" + updatedAt + "]";
        }
    }

    public AlertContactChanged {
        Objects.requireNonNull(eventId, "Event id is required");
        Objects.requireNonNull(userId, "User id is required");
        buildingIds = List.copyOf(Objects.requireNonNull(buildingIds, "Building ids are required"));
        devices = List.copyOf(Objects.requireNonNull(devices, "Devices are required"));
        Objects.requireNonNull(occurredAt, "Occurrence time is required");
        if (!buildingIds.isEmpty() && email == null) {
            throw new IllegalArgumentException("An email is required while the user belongs to a building");
        }
        if (phone != null && !AlertPhone.isValid(phone)) {
            throw new IllegalArgumentException("The alert phone must be a Peruvian mobile number in E.164");
        }
        if (buildingIds.isEmpty()) {
            email = null;
            phone = null;
            devices = List.of();
        }
    }

    /**
     * The current contact of the user: its email, its devices, its alert phone (if it consented) and all its
     * buildings, in a stable order.
     */
    public static AlertContactChanged of(User user, List<DeviceToken> deviceTokens, Optional<AlertPhone> alertPhone,
                                         UUID eventId, Instant occurredAt) {
        List<UUID> buildings = user.getBuildingIds().stream().sorted().toList();
        List<Device> devices = deviceTokens.stream()
                .filter(device -> device.belongsTo(user.getId()))
                .sorted(Comparator.comparing(DeviceToken::getRegisteredAt).thenComparing(DeviceToken::getId))
                .map(Device::of)
                .toList();
        String phone = alertPhone.filter(found -> found.getUserId().equals(user.getId()))
                .map(AlertPhone::getPhone)
                .orElse(null);
        return new AlertContactChanged(eventId, user.getId(), buildings, user.getEmail().value(), phone, devices,
                occurredAt);
    }

    /** Never prints the address, the phone nor the tokens. */
    @Override
    public String toString() {
        return "AlertContactChanged[eventId=" + eventId + ", userId=" + userId + ", buildingIds=" + buildingIds
                + ", email=" + (email == null ? null : EmailMessage.mask(email))
                + ", phone=" + (phone == null ? null : AlertPhone.mask(phone)) + ", devices=" + devices.size()
                + ", occurredAt=" + occurredAt + "]";
    }
}
