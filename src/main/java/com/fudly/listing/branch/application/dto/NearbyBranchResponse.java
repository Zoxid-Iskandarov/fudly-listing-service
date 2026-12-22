package com.fudly.listing.branch.application.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record NearbyBranchResponse(
        UUID branchId,
        String merchantName,
        String address,
        Double latitude,
        Double longitude,
        Long distanceMeters,
        Long activeListingsCount,
        Integer maxDiscountPercent,
        boolean open24x7,
        Boolean openNow,
        OffsetDateTime closesAt) {
}