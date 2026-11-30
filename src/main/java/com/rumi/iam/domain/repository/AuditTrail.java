package com.rumi.iam.domain.repository;

import com.rumi.iam.domain.model.AuditEntry;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Reads the audit log (T10b) and applies its retention. Writing is {@link AuditEntryRepository}.
 */
public interface AuditTrail {

    /** Matching entries, newest first. */
    Page search(Query query);

    /** Deletes the entries that occurred before {@code before}; returns how many. */
    int deleteOccurredBefore(Instant before);

    /**
     * Every filter is optional (null or empty).
     *
     * @param platformActionsOnly only the actions of the staff of Rumi and of the platform itself (type PLATFORM_*)
     * @param from                inclusive
     * @param to                  exclusive
     */
    record Query(UUID subjectUserId, UUID actorId, Set<String> types, Instant from, Instant to,
                 boolean platformActionsOnly, int page, int size) {

        public Query {
            types = types == null ? Set.of() : Set.copyOf(types);
        }
    }

    record Page(List<AuditEntry> items, int page, int size, long totalElements) {

        public Page {
            items = List.copyOf(items);
        }

        public int totalPages() {
            return size == 0 ? 0 : (int) ((totalElements + size - 1) / size);
        }
    }
}
