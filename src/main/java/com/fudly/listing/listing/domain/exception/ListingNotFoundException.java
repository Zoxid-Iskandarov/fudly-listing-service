package com.fudly.listing.listing.domain.exception;

import com.fudly.listing.shared.exception.NotFoundException;

import java.util.UUID;

public class ListingNotFoundException extends NotFoundException {

    public ListingNotFoundException(UUID listingId) {
        super("Listing not found: %s".formatted(listingId));
    }
}
