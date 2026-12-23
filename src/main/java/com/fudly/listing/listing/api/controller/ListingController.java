package com.fudly.listing.listing.api.controller;

import com.fudly.common.security.CurrentUserProvider;
import com.fudly.listing.listing.application.dto.CreateListingRequest;
import com.fudly.listing.listing.application.dto.ListingDetailsResponse;
import com.fudly.listing.listing.application.dto.ListingFilter;
import com.fudly.listing.listing.application.dto.ListingResponse;
import com.fudly.listing.listing.application.dto.ListingSummaryResponse;
import com.fudly.listing.listing.application.dto.UpdateListingRequest;
import com.fudly.listing.listing.domain.model.Listing_;
import com.fudly.listing.listing.application.ListingService;
import com.fudly.listing.shared.dto.PageResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.data.web.SortDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ListingController {
    private final ListingService listingService;

    @GetMapping("/listings/{listingId}")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'MERCHANT_STAFF', 'MERCHANT_OWNER', 'ADMIN')")
    public ListingDetailsResponse getListingById(@PathVariable("listingId") UUID listingId) {
        return listingService.getListingById(listingId);
    }

    @GetMapping("/branches/{branchId}/listings")
    @PreAuthorize("hasAnyRole('CUSTOMER', 'MERCHANT_STAFF', 'MERCHANT_OWNER', 'ADMIN')")
    public List<ListingSummaryResponse> getActiveListingsByBranch(@PathVariable("branchId") UUID branchId) {
        return listingService.getActiveListingsByBranch(branchId);
    }

    @GetMapping("/branches/{branchId}/listings/manage")
    @PreAuthorize("hasAnyRole('MERCHANT_OWNER', 'MERCHANT_STAFF')")
    public PageResponse<ListingResponse> getListingsByBranchForManagement(
            @PathVariable("branchId") UUID branchId,
            @ModelAttribute ListingFilter filter,
            @PageableDefault(size = 20)
            @SortDefault.SortDefaults({
                    @SortDefault(sort = Listing_.CREATED_AT, direction = Sort.Direction.DESC),
                    @SortDefault(sort = Listing_.ID, direction = Sort.Direction.ASC)})
            Pageable pageable,
            @AuthenticationPrincipal Jwt jwt) {
        return listingService.getListingsByBranchForManagement(
                branchId, filter, pageable, CurrentUserProvider.getUserId(jwt));
    }

    @PostMapping("/branches/{branchId}/listings")
    @PreAuthorize("hasAnyRole('MERCHANT_OWNER', 'MERCHANT_STAFF')")
    public ResponseEntity<ListingResponse> createListing(
            @PathVariable("branchId") UUID branchId,
            @Valid @RequestBody CreateListingRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        ListingResponse response = listingService.createListing(branchId, request, CurrentUserProvider.getUserId(jwt));
        URI location = ServletUriComponentsBuilder.fromCurrentContextPath()
                .path("/api/v1/listings/{listingId}")
                .buildAndExpand(response.id())
                .toUri();

        return ResponseEntity.created(location)
                .body(response);
    }

    @PutMapping("/listings/{listingId}")
    @PreAuthorize("hasAnyRole('MERCHANT_OWNER', 'MERCHANT_STAFF')")
    public ListingResponse updateListing(
            @PathVariable("listingId") UUID listingId,
            @Valid @RequestBody UpdateListingRequest request,
            @AuthenticationPrincipal Jwt jwt) {
        return listingService.updateListing(listingId, request, CurrentUserProvider.getUserId(jwt));
    }

    @PostMapping("/listings/{listingId}/cancel")
    @PreAuthorize("hasAnyRole('MERCHANT_OWNER', 'MERCHANT_STAFF')")
    public ListingResponse cancelListing(
            @PathVariable("listingId") UUID listingId,
            @AuthenticationPrincipal Jwt jwt) {
        return listingService.cancelListing(listingId, CurrentUserProvider.getUserId(jwt));
    }
}
