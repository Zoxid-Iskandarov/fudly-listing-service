package com.fudly.listing.merchant.application;

import com.fudly.listing.merchant.domain.exception.BranchAccessDeniedException;
import com.fudly.listing.merchant.domain.exception.MerchantServiceBadResponseException;
import com.fudly.listing.merchant.domain.exception.MerchantServiceUnavailableException;
import com.fudly.listing.merchant.infrastructure.client.MerchantServiceClient;
import feign.FeignException;
import feign.RetryableException;
import feign.codec.DecodeException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class BranchAccessService {
    private static final int CLIENT_ERROR_STATUS_MIN = 400;
    private static final int CLIENT_ERROR_STATUS_MAX = 499;

    private final MerchantServiceClient merchantServiceClient;

    public void assertCanManageBranch(UUID branchId, UUID userId) {
        if (!requestCanManageBranch(branchId, userId)) {
            throw new BranchAccessDeniedException(branchId, userId);
        }
    }

    private boolean requestCanManageBranch(UUID branchId, UUID userId) {
        try {
            return merchantServiceClient.canManageBranch(branchId, userId);
        } catch (RetryableException e) {
            log.warn("merchant-service is unavailable while checking access to branch {} for user {}",
                    branchId, userId, e);
            throw new MerchantServiceUnavailableException(branchId, userId, e);
        } catch (DecodeException e) {
            log.error("merchant-service returned an unreadable response while checking access to branch {} for user {}",
                    branchId, userId, e);
            throw new MerchantServiceBadResponseException(branchId, userId, e);
        } catch (FeignException e) {
            if (isClientError(e)) {
                log.error("merchant-service returned status {} while checking access to branch {} for user {}",
                        e.status(), branchId, userId, e);
                throw new MerchantServiceBadResponseException(branchId, userId, e);
            }
            log.warn("merchant-service returned status {} while checking access to branch {} for user {}",
                    e.status(), branchId, userId, e);
            throw new MerchantServiceUnavailableException(branchId, userId, e);
        }
    }

    private boolean isClientError(FeignException exception) {
        return exception.status() >= CLIENT_ERROR_STATUS_MIN && exception.status() <= CLIENT_ERROR_STATUS_MAX;
    }
}
