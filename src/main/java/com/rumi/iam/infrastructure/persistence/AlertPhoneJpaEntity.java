package com.rumi.iam.infrastructure.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "user_alert_phones")
public class AlertPhoneJpaEntity {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(nullable = false, length = 12)
    private String phone;

    @Column(name = "consent_version", nullable = false, length = 30)
    private String consentVersion;

    @Column(name = "consented_at", nullable = false)
    private Instant consentedAt;

    protected AlertPhoneJpaEntity() {
    }

    public AlertPhoneJpaEntity(UUID userId, String phone, String consentVersion, Instant consentedAt) {
        this.userId = userId;
        this.phone = phone;
        this.consentVersion = consentVersion;
        this.consentedAt = consentedAt;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getPhone() {
        return phone;
    }

    public String getConsentVersion() {
        return consentVersion;
    }

    public Instant getConsentedAt() {
        return consentedAt;
    }
}
