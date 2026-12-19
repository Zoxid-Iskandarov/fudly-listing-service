package com.fudly.listing.listing.domain.model;

public enum ListingStatus {
    ACTIVE,
    CANCELLED,
    EXPIRED;

    public boolean canTransitionTo(ListingStatus target) {
        return switch (this) {
            case ACTIVE -> target == CANCELLED || target == EXPIRED;
            case CANCELLED, EXPIRED -> false;
        };
    }

    public boolean isEditable() {
        return switch (this) {
            case ACTIVE -> true;
            case CANCELLED, EXPIRED -> false;
        };
    }
}
