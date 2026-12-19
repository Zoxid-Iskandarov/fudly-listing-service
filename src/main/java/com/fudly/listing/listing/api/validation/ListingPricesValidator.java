package com.fudly.listing.listing.api.validation;

import com.fudly.listing.listing.api.dto.ListingPrices;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class ListingPricesValidator implements ConstraintValidator<ValidListingPrices, ListingPrices> {

    @Override
    public boolean isValid(ListingPrices prices, ConstraintValidatorContext context) {
        if (prices.originalPrice() == null || prices.discountedPrice() == null) {
            return true;
        }

        return prices.discountedPrice().compareTo(prices.originalPrice()) < 0;
    }
}
