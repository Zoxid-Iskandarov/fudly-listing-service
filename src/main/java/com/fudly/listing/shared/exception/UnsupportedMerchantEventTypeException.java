package com.fudly.listing.shared.exception;

public class UnsupportedMerchantEventTypeException extends RuntimeException {
    public UnsupportedMerchantEventTypeException(String eventType) {
        super("Unsupported merchant event type: %s".formatted(eventType));
    }
}
