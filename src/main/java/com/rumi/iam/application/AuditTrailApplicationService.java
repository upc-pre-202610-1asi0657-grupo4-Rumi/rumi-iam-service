package com.rumi.iam.application;

import com.rumi.iam.domain.model.AuditEntry;
import com.rumi.iam.domain.model.Role;
import com.rumi.iam.domain.model.UserSubscription;
import com.rumi.iam.domain.repository.AuditEntryRepository;
import com.rumi.iam.domain.repository.AuditTrail;
import com.rumi.iam.domain.repository.ProcessedEventRepository;
import com.rumi.iam.domain.repository.UserSubscriptionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * The audit log of the platform (T10b): the entries that come from the events of other services, the subscriptions
 * of Billing kept for the list of users, the two views of the staff of Rumi (the timeline of a user and the actions of
 * the platform) and the retention.
 * <p>
 * Both platform roles may read the log; it holds ids, types, states and amounts, never personal data.
 */
@Service
public class AuditTrailApplicationService {

    static final String SUBSCRIPTION_CHANGED_EVENT = "SubscriptionChanged";
    public static final int MAX_PAGE_SIZE = 100;
    public static final int MAX_TYPES = 20;
    private static final Pattern TYPE = Pattern.compile("[A-Z][A-Z_]{0,59}");
    private static final Logger LOGGER = LoggerFactory.getLogger(AuditTrailApplicationService.class);

    private final AuditEntryRepository audit;
    private final AuditTrail trail;
    private final UserSubscriptionRepository subscriptions;
    private final ProcessedEventRepository processedEvents;
    private final Duration retention;
    private final Clock clock;

    public AuditTrailApplicationService(AuditEntryRepository audit, AuditTrail trail,
                                        UserSubscriptionRepository subscriptions,
                                        ProcessedEventRepository processedEvents,
                                        @Value("${rumi.audit.retention:P365D}") Duration retention, Clock clock) {
        this.audit = audit;
        this.trail = trail;
        this.subscriptions = subscriptions;
        this.processedEvents = processedEvents;
        this.retention = retention;
        this.clock = clock;
    }

    /** Records an entry announced by another service; the same event delivered twice is recorded once. */
    @Transactional
    public void record(AuditEntry entry) {
        audit.add(entry);
    }

    /**
     * Applies SubscriptionChanged of Billing: keeps the subscription for the list of users (an older event never
     * overwrites a newer one) and records it in the timeline of its owner.
     *
     * @return false if the event had already been applied
     */
    @Transactional
    public boolean applySubscriptionChanged(UUID eventId, UserSubscription subscription) {
        if (processedEvents.isProcessed(eventId)) {
            return false;
        }
        boolean newer = subscriptions.findById(subscription.subscriptionId())
                .map(stored -> !stored.updatedAt().isAfter(subscription.updatedAt()))
                .orElse(true);
        if (newer) {
            subscriptions.save(subscription);
        }
        Map<String, Object> details = new HashMap<>();
        details.put("subscriptionId", subscription.subscriptionId().toString());
        details.put("planCode", subscription.planCode());
        details.put("status", subscription.status());
        if (subscription.expiresAt() != null) {
            details.put("expiresAt", subscription.expiresAt().toString());
        }
        audit.add(AuditEntry.fromEvent(eventId, "billing", AuditEntry.SUBSCRIPTION_CHANGED, subscription.userId(),
                subscription.buildingId(), subscription.userId(), subscription.updatedAt(), details));
        processedEvents.markProcessed(eventId, SUBSCRIPTION_CHANGED_EVENT, now());
        return true;
    }

    /** Applies a platform correction from Billing to the subscription projection and the audit trail atomically. */
    @Transactional
    public boolean applySubscriptionCorrection(UUID eventId, UserSubscription subscription, UUID actorId,
                                               Role actorRole, String correction, Instant previousExpiresAt,
                                               String reason) {
        if (processedEvents.isProcessed(eventId)) {
            return false;
        }
        boolean newer = subscriptions.findById(subscription.subscriptionId())
                .map(stored -> !stored.updatedAt().isAfter(subscription.updatedAt()))
                .orElse(true);
        if (newer) {
            subscriptions.save(subscription);
        }
        Map<String, Object> details = new HashMap<>();
        details.put("subscriptionId", subscription.subscriptionId().toString());
        details.put("correction", correction);
        details.put("status", subscription.status());
        if (previousExpiresAt != null) {
            details.put("previousExpiresAt", previousExpiresAt.toString());
        }
        if (subscription.expiresAt() != null) {
            details.put("expiresAt", subscription.expiresAt().toString());
        }
        audit.add(new AuditEntry(UUID.randomUUID(), eventId, subscription.userId(), subscription.buildingId(),
                actorId, actorRole, AuditEntry.PLATFORM_SUBSCRIPTION_CORRECTED, "billing", subscription.updatedAt(),
                reason, details));
        processedEvents.markProcessed(eventId, SUBSCRIPTION_CHANGED_EVENT, now());
        return true;
    }

    /** Everything recorded about a user, newest first (both platform roles). */
    @Transactional(readOnly = true)
    public AuditTrail.Page timeline(PlatformActor actor, UUID userId, Set<String> types, Instant from, Instant to,
                                    int page, int size) {
        requireReader(actor);
        return trail.search(query(userId, null, types, from, to, false, page, size));
    }

    /** The actions of the staff of Rumi and of the platform (type PLATFORM_*), newest first (both platform roles). */
    @Transactional(readOnly = true)
    public AuditTrail.Page platformActions(PlatformActor actor, UUID actorId, UUID subjectUserId, Set<String> types,
                                           Instant from, Instant to, int page, int size) {
        requireReader(actor);
        return trail.search(query(subjectUserId, actorId, types, from, to, true, page, size));
    }

    /** Deletes the entries older than rumi.audit.retention (365 days). */
    @Transactional
    public int deleteExpiredEntries() {
        int deleted = trail.deleteOccurredBefore(now().minus(retention));
        if (deleted > 0) {
            LOGGER.info("Deleted {} audit entries older than {}", deleted, retention);
        }
        return deleted;
    }

    private static void requireReader(PlatformActor actor) {
        if (actor == null) {
            throw new PlatformAccessDeniedException("Only the staff of Rumi can read the audit log");
        }
    }

    private static AuditTrail.Query query(UUID subjectUserId, UUID actorId, Set<String> types, Instant from,
                                          Instant to, boolean platformActionsOnly, int page, int size) {
        if (page < 0) {
            throw new IllegalArgumentException("page must be 0 or more");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("size must be between 1 and " + MAX_PAGE_SIZE);
        }
        if (from != null && to != null && !from.isBefore(to)) {
            throw new IllegalArgumentException("from must be before to");
        }
        Set<String> checkedTypes = types == null ? Set.of() : types;
        if (checkedTypes.size() > MAX_TYPES) {
            throw new IllegalArgumentException("At most " + MAX_TYPES + " types");
        }
        if (checkedTypes.stream().anyMatch(type -> !TYPE.matcher(type).matches())) {
            throw new IllegalArgumentException("A type is upper case letters and underscores, for example USER_SIGNED_IN");
        }
        return new AuditTrail.Query(subjectUserId, actorId, checkedTypes, from, to, platformActionsOnly, page, size);
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
