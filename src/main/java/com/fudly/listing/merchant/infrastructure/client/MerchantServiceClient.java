package com.fudly.listing.merchant.infrastructure.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.UUID;

@FeignClient(name = "merchant-service", url = "${app.merchant-service.base-url}")
public interface MerchantServiceClient {

    @GetMapping("/api/v1/internal/branches/{branchId}/access")
    boolean canManageBranch(@PathVariable("branchId") UUID branchId, @RequestParam("userId") UUID userId);
}
