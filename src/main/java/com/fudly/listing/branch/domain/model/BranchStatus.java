package com.fudly.listing.branch.domain.model;

public enum BranchStatus {
    OPEN,
    TEMPORARILY_CLOSED,
    CLOSED;

    public boolean canAcceptListings() {
        return switch (this) {
            case OPEN, TEMPORARILY_CLOSED -> true;
            case CLOSED -> false;
        };
    }
}
