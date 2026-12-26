package com.fudly.listing.shared.outbox;

import com.fudly.common.listing.ListingCancelledEvent;
import com.fudly.common.listing.ListingCreatedEvent;
import com.fudly.common.listing.ListingExpirationChangedEvent;
import com.fudly.listing.listing.domain.model.Listing;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface ListingEventMapper {

    @Mapping(target = "listingId", source = "id")
    ListingCreatedEvent toCreatedEvent(Listing listing);

    @Mapping(target = "listingId", source = "id")
    ListingCancelledEvent toCancelledEvent(Listing listing);

    @Mapping(target = "listingId", source = "id")
    ListingExpirationChangedEvent toExpirationChangedEvent(Listing listing);
}
