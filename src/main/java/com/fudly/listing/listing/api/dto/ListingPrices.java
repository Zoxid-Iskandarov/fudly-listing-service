package com.fudly.listing.listing.api.dto;

import java.math.BigDecimal;

public interface ListingPrices {

    BigDecimal originalPrice();

    BigDecimal discountedPrice();
}
