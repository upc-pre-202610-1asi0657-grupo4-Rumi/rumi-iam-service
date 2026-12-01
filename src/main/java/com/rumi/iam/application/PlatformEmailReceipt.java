package com.rumi.iam.application;

import java.util.UUID;

/**
 * What a send of the platform accepted: the id of the send and how many users will get the email.
 */
public record PlatformEmailReceipt(UUID messageId, int recipients) {
}
