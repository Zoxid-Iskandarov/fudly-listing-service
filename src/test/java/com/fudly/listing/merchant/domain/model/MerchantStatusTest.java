package com.fudly.listing.merchant.domain.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

class MerchantStatusTest {

    @Test
    void isActive_whenActive_shouldReturnTrue() {
        // Act
        boolean active = MerchantStatus.ACTIVE.isActive();

        // Assert
        assertThat(active).isTrue();
    }

    @ParameterizedTest
    @EnumSource(value = MerchantStatus.class, names = {"SUSPENDED", "CLOSED"})
    void isActive_whenNotActive_shouldReturnFalse(MerchantStatus status) {
        // Act
        boolean active = status.isActive();

        // Assert
        assertThat(active).isFalse();
    }
}
