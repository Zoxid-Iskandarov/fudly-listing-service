package com.fudly.listing.listing.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class ListingDiscountTest {

    @Test
    void discountPercent_whenDiscountIsExact_shouldReturnWholePercent() {
        assertThat(listing("10.00", "5.00").discountPercent()).isEqualTo(50);
    }

    @Test
    void discountPercent_whenDiscountIsFractional_shouldRoundDown() {
        assertThat(listing("3.00", "1.00").discountPercent()).isEqualTo(66);
    }

    @Test
    void discountPercent_whenDiscountIsLessThanOnePercent_shouldReturnZero() {
        assertThat(listing("1000.00", "999.99").discountPercent()).isZero();
    }

    private static Listing listing(String originalPrice, String discountedPrice) {
        Listing listing = new Listing();
        listing.setOriginalPrice(new BigDecimal(originalPrice));
        listing.setDiscountedPrice(new BigDecimal(discountedPrice));
        return listing;
    }
}
