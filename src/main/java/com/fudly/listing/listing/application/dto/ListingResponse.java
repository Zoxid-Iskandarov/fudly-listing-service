package com.fudly.listing.listing.application.dto;

import com.fudly.listing.listing.domain.model.ListingStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record ListingResponse(
        UUID id,
        UUID branchId,
        String title,
        String description,
        BigDecimal originalPrice,
        BigDecimal discountedPrice,
        Integer discountPercent,
        Integer initialQuantity,
        Integer availableQuantity,
        Instant expiresAt,
        ListingStatus status) {
}
