package com.fudly.listing.shared.outbox;

import com.fudly.common.listing.ListingCancelledEvent;
import com.fudly.common.listing.ListingCreatedEvent;
import com.fudly.common.listing.ListingExpirationChangedEvent;
import com.fudly.listing.listing.domain.model.Listing;
import com.fudly.listing.listing.domain.model.ListingStatus;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ListingEventMapperTest {
    private static final UUID LISTING_ID = UUID.randomUUID();
    private static final UUID BRANCH_ID = UUID.randomUUID();
    private static final Instant EXPIRES_AT = Instant.parse("2026-12-24T12:00:00Z");

    private final ListingEventMapper mapper = Mappers.getMapper(ListingEventMapper.class);

    @Test
    void toCreatedEvent_whenListingIsGiven_shouldMapIdentityBranchQuantityAndExpiry() {
        // Arrange
        Listing listing = listing();

        // Act
        ListingCreatedEvent event = mapper.toCreatedEvent(listing);

        // Assert
        assertThat(event).isEqualTo(new ListingCreatedEvent(LISTING_ID, BRANCH_ID, 10, EXPIRES_AT));
    }

    @Test
    void toCancelledEvent_whenListingIsGiven_shouldMapOnlyListingId() {
        // Arrange
        Listing listing = listing();

        // Act
        ListingCancelledEvent event = mapper.toCancelledEvent(listing);

        // Assert
        assertThat(event).isEqualTo(new ListingCancelledEvent(LISTING_ID));
    }

    @Test
    void toExpirationChangedEvent_whenListingIsGiven_shouldMapListingIdAndExpiry() {
        // Arrange
        Listing listing = listing();

        // Act
        ListingExpirationChangedEvent event = mapper.toExpirationChangedEvent(listing);

        // Assert
        assertThat(event).isEqualTo(new ListingExpirationChangedEvent(LISTING_ID, EXPIRES_AT));
    }

    private static Listing listing() {
        Listing listing = new Listing();
        listing.setId(LISTING_ID);
        listing.setBranchId(BRANCH_ID);
        listing.setTitle("Yogurt");
        listing.setOriginalPrice(new BigDecimal("10.00"));
        listing.setDiscountedPrice(new BigDecimal("5.00"));
        listing.setInitialQuantity(10);
        listing.setAvailableQuantity(10);
        listing.setExpiresAt(EXPIRES_AT);
        listing.setStatus(ListingStatus.ACTIVE);
        return listing;
    }
}
