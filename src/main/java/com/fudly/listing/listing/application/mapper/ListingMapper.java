package com.fudly.listing.listing.application.mapper;

import com.fudly.listing.listing.application.dto.CreateListingRequest;
import com.fudly.listing.listing.application.dto.ListingDetailsResponse;
import com.fudly.listing.listing.application.dto.ListingResponse;
import com.fudly.listing.listing.application.dto.ListingSummaryResponse;
import com.fudly.listing.listing.application.dto.UpdateListingRequest;
import com.fudly.listing.listing.domain.model.Listing;
import org.mapstruct.BeanMapping;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

@Mapper(componentModel = "spring")
public interface ListingMapper {

    @Mapping(target = "discountPercent", expression = "java(listing.discountPercent())")
    ListingResponse toResponse(Listing listing);

    @Mapping(target = "discountPercent", expression = "java(listing.discountPercent())")
    ListingSummaryResponse toSummaryResponse(Listing listing);

    @Mapping(target = "discountPercent", expression = "java(listing.discountPercent())")
    ListingDetailsResponse toDetailsResponse(Listing listing);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "title", source = "title")
    @Mapping(target = "description", source = "description")
    @Mapping(target = "originalPrice", source = "originalPrice")
    @Mapping(target = "discountedPrice", source = "discountedPrice")
    @Mapping(target = "initialQuantity", source = "initialQuantity")
    @Mapping(target = "expiresAt", source = "expiresAt")
    Listing toEntity(CreateListingRequest request);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "title", source = "title")
    @Mapping(target = "description", source = "description")
    @Mapping(target = "originalPrice", source = "originalPrice")
    @Mapping(target = "discountedPrice", source = "discountedPrice")
    @Mapping(target = "expiresAt", source = "expiresAt")
    void updateEntity(UpdateListingRequest request, @MappingTarget Listing listing);
}
