package com.rumi.iam.infrastructure.web;

/**
 * The signed-in user has not given an alert phone (404).
 */
public class AlertPhoneNotFoundException extends RuntimeException {

    public static final String MESSAGE = "You have not given a phone for the SMS of emergency alerts.";

    public AlertPhoneNotFoundException() {
        super(MESSAGE);
    }
}
