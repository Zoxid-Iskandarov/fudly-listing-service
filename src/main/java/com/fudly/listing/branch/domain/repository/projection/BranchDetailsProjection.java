package com.fudly.listing.branch.domain.repository.projection;

import java.util.UUID;

public record BranchDetailsProjection(
        UUID branchId,
        String merchantName,
        String address,
        Long distanceMeters,
        boolean open24x7,
        String timezone,
        String openingHoursJson) {
}
