package com.flowforge.notification;

public enum NotificationOutboxStatus {
    PENDING,
    PROCESSING,
    RETRYING,
    PROCESSED,
    FAILED
}
