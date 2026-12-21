package com.fudly.listing.branch.api.controller;

import com.fudly.listing.branch.api.dto.NearbyBranchesQuery;
import com.fudly.listing.branch.api.dto.NearbyBranchResponse;
import com.fudly.listing.branch.application.BranchService;
import com.fudly.listing.shared.api.PageResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class BranchController {
    private final BranchService branchService;

    @GetMapping("/branches/nearby")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'MERCHANT_STAFF', 'MERCHANT_OWNER', 'ADMIN')")
    public PageResponse<NearbyBranchResponse> getNearbyBranches(
            @Valid @ModelAttribute NearbyBranchesQuery query,
            @PageableDefault(size = 20) Pageable pageable) {
        Pageable unsorted = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());

        return branchService.getNearbyBranches(query, unsorted);
    }
}
