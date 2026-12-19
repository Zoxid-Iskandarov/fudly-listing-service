package com.fudly.listing.branch.domain.exception;

import com.fudly.listing.shared.exception.NotFoundException;

import java.util.UUID;

public class BranchNotFoundException extends NotFoundException {

    public BranchNotFoundException(UUID branchId) {
        super("Branch not found: %s".formatted(branchId));
    }
}
