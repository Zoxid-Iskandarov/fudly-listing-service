package com.fudly.listing.listing.domain.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ListingStatusTest {

    @Test
    void canTransitionTo_whenActive_shouldAllowOnlyCancelledAndExpired() {
        // Arrange
        ListingStatus active = ListingStatus.ACTIVE;

        // Act & Assert
        assertThat(active.canTransitionTo(ListingStatus.CANCELLED)).isTrue();
        assertThat(active.canTransitionTo(ListingStatus.EXPIRED)).isTrue();
        assertThat(active.canTransitionTo(ListingStatus.ACTIVE)).isFalse();
    }

    @Test
    void canTransitionTo_whenTerminal_shouldNotAllowAnyTransition() {
        // Arrange
        ListingStatus[] terminal = {ListingStatus.CANCELLED, ListingStatus.EXPIRED};

        // Act & Assert
        for (ListingStatus from : terminal) {
            for (ListingStatus target : ListingStatus.values()) {
                assertThat(from.canTransitionTo(target)).isFalse();
            }
        }
    }

    @Test
    void isEditable_whenActive_shouldReturnTrue() {
        // Act & Assert
        assertThat(ListingStatus.ACTIVE.isEditable()).isTrue();
    }

    @Test
    void isEditable_whenTerminal_shouldReturnFalse() {
        // Act & Assert
        assertThat(ListingStatus.CANCELLED.isEditable()).isFalse();
        assertThat(ListingStatus.EXPIRED.isEditable()).isFalse();
    }
}
