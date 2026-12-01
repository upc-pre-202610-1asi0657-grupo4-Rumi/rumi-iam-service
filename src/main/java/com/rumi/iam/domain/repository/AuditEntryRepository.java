package com.rumi.iam.domain.repository;

import com.rumi.iam.domain.model.AuditEntry;

/**
 * Writes the audit log of the platform (audit_entries). Reads and retention are {@link AuditTrail}.
 */
public interface AuditEntryRepository {

    /**
     * Records the entry, idempotently by its eventId: an entry whose eventId is already recorded (an event of another
     * service delivered twice) is ignored.
     */
    void add(AuditEntry entry);
}
