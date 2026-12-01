package com.rumi.iam.infrastructure.platform;

import com.rumi.iam.application.AuditTrailApplicationService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Deletes, every day, the audit entries older than rumi.audit.retention (AUDIT_RETENTION, 365 days). Off with
 * rumi.audit.cleanup.enabled=false (the tests call the cleanup themselves).
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "rumi.audit.cleanup.enabled", havingValue = "true", matchIfMissing = true)
public class AuditRetentionScheduler {

    private final AuditTrailApplicationService auditTrail;

    public AuditRetentionScheduler(AuditTrailApplicationService auditTrail) {
        this.auditTrail = auditTrail;
    }

    @Scheduled(cron = "${rumi.audit.cleanup.cron:0 30 3 * * *}")
    public void deleteExpiredEntries() {
        auditTrail.deleteExpiredEntries();
    }
}
