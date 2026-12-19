package com.fudly.listing.merchant.domain.exception;

import com.fudly.listing.merchant.domain.model.MerchantStatus;
import com.fudly.listing.shared.exception.ConflictException;

import java.util.UUID;

public class MerchantNotActiveException extends ConflictException {

    public MerchantNotActiveException(UUID merchantId, MerchantStatus status) {
        super("Merchant is not active in status %s: %s".formatted(status, merchantId));
    }
}
