package com.fudly.listing.branch.domain.exception;

import com.fudly.listing.branch.domain.model.BranchStatus;
import com.fudly.listing.shared.exception.ConflictException;

import java.util.UUID;

public class BranchNotAcceptingListingsException extends ConflictException {

    public BranchNotAcceptingListingsException(UUID branchId, BranchStatus status) {
        super("Branch cannot accept listings: %s (status %s)".formatted(branchId, status));
    }
}
