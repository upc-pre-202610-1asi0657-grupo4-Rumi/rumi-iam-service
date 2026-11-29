package com.rumi.iam.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * The mobile phone where a {@link User} accepted to get the SMS of the emergency alerts of its buildings. It belongs
 * to the User aggregate and exists only with that consent (Ley 29733): withdrawing it deletes the number.
 * {@code consentVersion} is the version of the consent text the user accepted and {@code consentedAt} when.
 * <p>
 * Only Peruvian mobile numbers in E.164 ({@code +519XXXXXXXX}). The number is never printed whole.
 */
public final class AlertPhone {

    /** Version of the consent text the frontend shows; a request with another version is rejected. */
    public static final String CONSENT_VERSION = "sms-emergencia-v1";

    private static final Pattern PERU_MOBILE = Pattern.compile("\\+519[0-9]{8}");

    private final UUID userId;
    private final String phone;
    private final String consentVersion;
    private final Instant consentedAt;

    public AlertPhone(UUID userId, String phone, String consentVersion, Instant consentedAt) {
        this.userId = Objects.requireNonNull(userId, "Alert phone user id is required");
        this.phone = requirePhone(phone);
        this.consentVersion = Objects.requireNonNull(consentVersion, "Consent version is required");
        this.consentedAt = Objects.requireNonNull(consentedAt, "Consent time is required");
    }

    /**
     * The number the user gives with its consent to the current text.
     *
     * @throws IllegalArgumentException if the number is not a Peruvian mobile in E.164 or the consent text is not
     *                                  the current one
     */
    public static AlertPhone consent(UUID userId, String phone, String consentVersion, Instant now) {
        if (!CONSENT_VERSION.equals(consentVersion)) {
            throw new IllegalArgumentException("The consent text is not the current one (" + CONSENT_VERSION + ")");
        }
        return new AlertPhone(userId, phone, consentVersion, now);
    }

    public static boolean isValid(String phone) {
        return phone != null && PERU_MOBILE.matcher(phone).matches();
    }

    /** {@code +51******321}: only the country code and the last three digits. */
    public static String mask(String phone) {
        if (phone == null || phone.length() < 6) {
            return "***";
        }
        return phone.substring(0, 3) + "*".repeat(phone.length() - 6) + phone.substring(phone.length() - 3);
    }

    public boolean sameNumberAs(AlertPhone other) {
        return phone.equals(other.phone);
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

    public String maskedPhone() {
        return mask(phone);
    }

    @Override
    public String toString() {
        return "AlertPhone[userId=" + userId + ", phone=" + maskedPhone() + ", consentVersion=" + consentVersion
                + ", consentedAt=" + consentedAt + "]";
    }

    private static String requirePhone(String phone) {
        if (!isValid(phone)) {
            throw new IllegalArgumentException("The phone must be a Peruvian mobile number in E.164 (+519XXXXXXXX)");
        }
        return phone;
    }
}
