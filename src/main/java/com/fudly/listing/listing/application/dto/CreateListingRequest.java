package com.fudly.listing.listing.application.dto;

import com.fudly.listing.listing.application.validation.ValidListingPrices;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;

@ValidListingPrices
public record CreateListingRequest(
        @NotBlank
        @Size(max = 255)
        String title,

        String description,

        @NotNull
        @Positive
        @Digits(integer = 8, fraction = 2)
        BigDecimal originalPrice,

        @NotNull
        @Positive
        @Digits(integer = 8, fraction = 2)
        BigDecimal discountedPrice,

        @NotNull
        @Positive
        Integer initialQuantity,

        @NotNull
        @Future
        Instant expiresAt) implements ListingPrices {
}
