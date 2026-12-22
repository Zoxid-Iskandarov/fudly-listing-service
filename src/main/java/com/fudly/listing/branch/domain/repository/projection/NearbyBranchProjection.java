package com.fudly.listing.branch.domain.repository.projection;

import java.util.UUID;

public record NearbyBranchProjection(
        UUID branchId,
        String merchantName,
        String address,
        Double latitude,
        Double longitude,
        Long distanceMeters,
        Long activeListingsCount,
        Integer maxDiscountPercent,
        boolean open24x7,
        String timezone,
        String openingHoursJson) {
}
