package com.fudly.listing.merchant.domain.exception;

import java.util.UUID;

public class MerchantServiceBadResponseException extends RuntimeException {

    public MerchantServiceBadResponseException(UUID branchId, UUID userId, Throwable cause) {
        super("Failed to check access to branch %s for user %s: merchant-service returned an unexpected response"
                .formatted(branchId, userId), cause);
    }
}
