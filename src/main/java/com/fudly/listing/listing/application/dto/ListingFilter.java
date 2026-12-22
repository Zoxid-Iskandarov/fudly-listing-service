package com.fudly.listing.listing.application.dto;

import com.fudly.listing.listing.domain.model.ListingStatus;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class ListingFilter {
    private ListingStatus status;
}
