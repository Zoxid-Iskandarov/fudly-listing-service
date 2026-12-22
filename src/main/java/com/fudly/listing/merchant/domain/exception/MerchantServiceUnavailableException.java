package com.fudly.listing.merchant.domain.exception;

import java.util.UUID;

public class MerchantServiceUnavailableException extends RuntimeException {

    public MerchantServiceUnavailableException(UUID branchId, UUID userId, Throwable cause) {
        super("Failed to check access to branch %s for user %s: merchant-service is unavailable"
                .formatted(branchId, userId), cause);
    }
}
