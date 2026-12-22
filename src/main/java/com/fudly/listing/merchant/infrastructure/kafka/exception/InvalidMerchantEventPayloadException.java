package com.fudly.listing.merchant.infrastructure.kafka.exception;

import java.util.UUID;

public class InvalidMerchantEventPayloadException extends RuntimeException {
    public InvalidMerchantEventPayloadException(UUID eventId, String eventType, Throwable cause) {
        super("Invalid payload for merchant event %s (eventId=%s)".formatted(eventType, eventId), cause);
    }
}
