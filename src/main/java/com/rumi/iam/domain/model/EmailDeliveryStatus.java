package com.rumi.iam.domain.model;

/**
 * PENDING while it is being sent, SENT when the provider took it, FAILED when it was rejected or every retry
 * failed, UNKNOWN when the provider may have taken it (not retried, to avoid sending it twice).
 */
public enum EmailDeliveryStatus {
    PENDING,
    SENT,
    FAILED,
    UNKNOWN
}
