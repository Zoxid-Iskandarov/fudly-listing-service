package com.fudly.listing.listing.domain.model;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class ListingTest {
    private static final Instant NOW = Instant.parse("2026-12-19T12:00:00Z");

    @Test
    void isExpiredAt_whenExpiresAtIsAfterNow_shouldReturnFalse() {
        // Arrange
        Listing listing = listing(NOW.plusSeconds(1));

        // Act
        boolean expired = listing.isExpiredAt(NOW);

        // Assert
        assertThat(expired).isFalse();
    }

    @Test
    void isExpiredAt_whenExpiresAtEqualsNow_shouldReturnTrue() {
        // Arrange
        Listing listing = listing(NOW);

        // Act
        boolean expired = listing.isExpiredAt(NOW);

        // Assert
        assertThat(expired).isTrue();
    }

    @Test
    void isExpiredAt_whenExpiresAtIsBeforeNow_shouldReturnTrue() {
        // Arrange
        Listing listing = listing(NOW.minusSeconds(1));

        // Act
        boolean expired = listing.isExpiredAt(NOW);

        // Assert
        assertThat(expired).isTrue();
    }

    private static Listing listing(Instant expiresAt) {
        Listing listing = new Listing();
        listing.setExpiresAt(expiresAt);
        return listing;
    }
}
