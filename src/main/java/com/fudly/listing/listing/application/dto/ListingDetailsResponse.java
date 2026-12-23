package com.fudly.listing.listing.application.dto;

import com.fudly.listing.listing.domain.model.ListingStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record ListingDetailsResponse(
        UUID id,
        String title,
        BigDecimal originalPrice,
        BigDecimal discountedPrice,
        Integer discountPercent,
        Instant expiresAt,
        Integer availableQuantity,
        UUID branchId,
        String description,
        ListingStatus status) {
}
