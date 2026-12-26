package com.fudly.listing.branch.application.dto;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BranchDetailsQueryTest {
    private static final double LATITUDE = 41.311;
    private static final double LONGITUDE = 69.24;

    @Test
    void isCoordinatesPairValid_whenBothCoordinatesAreMissing_shouldReturnTrue() {
        // Arrange
        BranchDetailsQuery query = query(null, null);

        // Act
        boolean valid = query.isCoordinatesPairValid();

        // Assert
        assertThat(valid).isTrue();
    }

    @Test
    void isCoordinatesPairValid_whenBothCoordinatesAreProvided_shouldReturnTrue() {
        // Arrange
        BranchDetailsQuery query = query(LATITUDE, LONGITUDE);

        // Act
        boolean valid = query.isCoordinatesPairValid();

        // Assert
        assertThat(valid).isTrue();
    }

    @Test
    void isCoordinatesPairValid_whenOnlyLatitudeIsProvided_shouldReturnFalse() {
        // Arrange
        BranchDetailsQuery query = query(LATITUDE, null);

        // Act
        boolean valid = query.isCoordinatesPairValid();

        // Assert
        assertThat(valid).isFalse();
    }

    @Test
    void isCoordinatesPairValid_whenOnlyLongitudeIsProvided_shouldReturnFalse() {
        // Arrange
        BranchDetailsQuery query = query(null, LONGITUDE);

        // Act
        boolean valid = query.isCoordinatesPairValid();

        // Assert
        assertThat(valid).isFalse();
    }

    private static BranchDetailsQuery query(Double lat, Double lng) {
        BranchDetailsQuery query = new BranchDetailsQuery();
        query.setLat(lat);
        query.setLng(lng);
        return query;
    }
}
