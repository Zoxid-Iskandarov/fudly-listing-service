package com.fudly.listing.listing.domain.exception;

import com.fudly.listing.listing.domain.model.ListingStatus;
import com.fudly.listing.shared.exception.ConflictException;

import java.util.UUID;

public class ListingNotEditableException extends ConflictException {

    public ListingNotEditableException(UUID listingId, ListingStatus status) {
        super("Listing cannot be edited in status %s: %s".formatted(status, listingId));
    }
}
