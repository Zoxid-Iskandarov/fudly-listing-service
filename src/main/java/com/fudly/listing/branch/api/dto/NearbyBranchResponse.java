package com.fudly.listing.branch.api.dto;

import java.util.UUID;

public record NearbyBranchResponse(
        UUID branchId,
        String merchantName,
        String address,
        Double latitude,
        Double longitude,
        Long distanceMeters,
        Long activeListingsCount) {
}