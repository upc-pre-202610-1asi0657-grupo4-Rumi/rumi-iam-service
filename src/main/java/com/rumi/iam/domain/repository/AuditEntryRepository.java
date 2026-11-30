package com.rumi.iam.domain.repository;

import com.rumi.iam.domain.model.AuditEntry;

/**
 * The audit log of the platform (audit_entries). T10b adds the reads (the timeline of a user) and the entries that
 * come from the events of other services.
 */
public interface AuditEntryRepository {

    void add(AuditEntry entry);
}
