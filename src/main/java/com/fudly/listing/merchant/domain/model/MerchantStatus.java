package com.fudly.listing.merchant.domain.model;

public enum MerchantStatus {
    ACTIVE,
    SUSPENDED,
    CLOSED;

    public boolean isActive() {
        return switch (this) {
            case ACTIVE -> true;
            case SUSPENDED, CLOSED -> false;
        };
    }
}
