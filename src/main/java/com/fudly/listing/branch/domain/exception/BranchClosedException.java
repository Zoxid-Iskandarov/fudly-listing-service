package com.fudly.listing.branch.domain.exception;

import com.fudly.listing.shared.exception.ConflictException;

import java.util.UUID;

public class BranchClosedException extends ConflictException {

    public BranchClosedException(UUID branchId) {
        super("Branch is closed: %s".formatted(branchId));
    }
}
