package com.fudly.listing.branch.domain.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

class BranchStatusTest {

    @Test
    void canAcceptListings_whenOpen_shouldReturnTrue() {
        // Arrange
        BranchStatus status = BranchStatus.OPEN;

        // Act
        boolean canAccept = status.canAcceptListings();

        // Assert
        assertThat(canAccept).isTrue();
    }

    @ParameterizedTest
    @EnumSource(value = BranchStatus.class, names = {"TEMPORARILY_CLOSED", "CLOSED"})
    void canAcceptListings_whenNotOpen_shouldReturnFalse(BranchStatus status) {
        // Act
        boolean canAccept = status.canAcceptListings();

        // Assert
        assertThat(canAccept).isFalse();
    }
}
