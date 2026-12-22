package com.fudly.listing.merchant.domain.exception;

import com.fudly.listing.shared.exception.ForbiddenException;

import java.util.UUID;

public class BranchAccessDeniedException extends ForbiddenException {

    public BranchAccessDeniedException(UUID branchId, UUID userId) {
        super("User %s cannot manage branch %s".formatted(userId, branchId));
    }
}
