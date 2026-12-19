package com.fudly.listing.listing.domain.exception;

import com.fudly.listing.listing.domain.model.ListingStatus;
import com.fudly.listing.shared.exception.ConflictException;

import java.util.UUID;

public class InvalidListingStatusTransitionException extends ConflictException {

    public InvalidListingStatusTransitionException(UUID listingId, ListingStatus current, ListingStatus target) {
        super("Listing %s cannot transition from %s to %s".formatted(listingId, current, target));
    }
}
