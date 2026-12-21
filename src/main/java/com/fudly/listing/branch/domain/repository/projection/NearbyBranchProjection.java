package com.fudly.listing.branch.domain.repository.projection;

import java.util.UUID;

public record NearbyBranchProjection(
        UUID branchId,
        String merchantName,
        String address,
        Double latitude,
        Double longitude,
        Long distanceMeters,
        Long activeListingsCount) {
}