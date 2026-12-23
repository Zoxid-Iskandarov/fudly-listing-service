package com.fudly.listing.listing.application.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record ListingSummaryResponse(
        UUID id,
        String title,
        BigDecimal originalPrice,
        BigDecimal discountedPrice,
        Integer discountPercent,
        Instant expiresAt,
        Integer availableQuantity) {
}
