package com.fudly.listing.listing.domain.exception;

import com.fudly.listing.shared.exception.ForbiddenException;

import java.util.UUID;

public class ListingAccessDeniedException extends ForbiddenException {

    public ListingAccessDeniedException(UUID branchId, UUID userId) {
        super("User %s cannot manage listings of branch %s".formatted(userId, branchId));
    }
}
