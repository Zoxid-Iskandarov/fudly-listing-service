package com.fudly.listing.listing.application.validation;

import com.fudly.listing.listing.application.dto.ListingPrices;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class ListingPricesValidator implements ConstraintValidator<ValidListingPrices, ListingPrices> {
    private static final String DISCOUNTED_PRICE_FIELD = "discountedPrice";

    @Override
    public boolean isValid(ListingPrices prices, ConstraintValidatorContext context) {
        if (prices.originalPrice() == null || prices.discountedPrice() == null) return true;
        if (prices.discountedPrice().compareTo(prices.originalPrice()) < 0) return true;

        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                .addPropertyNode(DISCOUNTED_PRICE_FIELD)
                .addConstraintViolation();

        return false;
    }
}
