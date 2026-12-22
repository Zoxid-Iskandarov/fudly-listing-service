package com.fudly.listing.listing.application.dto;

import java.math.BigDecimal;

public interface ListingPrices {

    BigDecimal originalPrice();

    BigDecimal discountedPrice();
}
