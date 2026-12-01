package com.rumi.iam.domain.service;

import java.util.List;

/**
 * Port that delivers an email of the platform (T10e) to its recipients. The adapter renders the templates of Rumi
 * and sends each email once, after the transaction that audited the send commits (if it rolls back, nothing leaves).
 */
public interface PlatformEmailNotifier {

    void send(List<EmailRecipient> recipients, PlatformEmail email);
}
