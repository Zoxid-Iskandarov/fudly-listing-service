package com.fudly.listing.branch.application.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record BranchDetailsResponse(
        UUID branchId,
        String merchantName,
        String address,
        Long distanceMeters,
        boolean open24x7,
        Boolean openNow,
        OffsetDateTime closesAt) {
}
