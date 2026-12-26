package com.fudly.listing.listing.application;

import com.fudly.listing.branch.domain.exception.BranchNotAcceptingListingsException;
import com.fudly.listing.branch.domain.exception.BranchNotFoundException;
import com.fudly.listing.branch.domain.model.Branch;
import com.fudly.listing.branch.domain.repository.BranchRepository;
import com.fudly.listing.listing.application.dto.CreateListingRequest;
import com.fudly.listing.listing.application.dto.ListingDetailsResponse;
import com.fudly.listing.listing.application.dto.ListingFilter;
import com.fudly.listing.listing.application.dto.ListingResponse;
import com.fudly.listing.listing.application.dto.ListingSummaryResponse;
import com.fudly.listing.listing.application.dto.UpdateListingRequest;
import com.fudly.listing.listing.application.mapper.ListingMapper;
import com.fudly.listing.listing.domain.exception.InvalidListingStatusTransitionException;
import com.fudly.listing.listing.domain.exception.ListingNotEditableException;
import com.fudly.listing.listing.domain.exception.ListingNotFoundException;
import com.fudly.listing.listing.domain.model.Listing;
import com.fudly.listing.listing.domain.model.ListingStatus;
import com.fudly.listing.listing.domain.model.Listing_;
import com.fudly.listing.listing.domain.repository.ListingRepository;
import com.fudly.listing.listing.domain.repository.specification.ListingSpecifications;
import com.fudly.listing.merchant.application.BranchAccessService;
import com.fudly.listing.merchant.domain.exception.MerchantNotActiveException;
import com.fudly.listing.merchant.domain.model.Merchant;
import com.fudly.listing.shared.dto.PageResponse;
import com.fudly.listing.shared.outbox.ListingEventMapper;
import com.fudly.listing.shared.outbox.OutboxEventPublisher;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ListingService {
    private final ListingRepository listingRepository;
    private final BranchRepository branchRepository;
    private final BranchAccessService branchAccessService;
    private final ListingMapper listingMapper;
    private final ListingEventMapper listingEventMapper;
    private final OutboxEventPublisher outboxEventPublisher;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    @Transactional(readOnly = true)
    public ListingDetailsResponse getListingById(UUID listingId) {
        return listingMapper.toDetailsResponse(getListingOrThrow(listingId));
    }

    @Transactional(readOnly = true)
    public List<ListingSummaryResponse> getActiveListingsByBranch(UUID branchId) {
        Branch branch = getBranchWithMerchantOrThrow(branchId);
        if (!canAcceptListings(branch)) {
            return List.of();
        }

        return listingRepository.findAllByBranchIdAndStatusAndExpiresAtAfterOrderByCreatedAtDescIdAsc(
                        branchId, ListingStatus.ACTIVE, clock.instant())
                .stream()
                .map(listingMapper::toSummaryResponse)
                .toList();
    }

    public PageResponse<ListingResponse> getListingsByBranchForManagement(
            UUID branchId, ListingFilter filter, Pageable pageable, UUID userId) {
        branchAccessService.assertCanManageBranch(branchId, userId);
        assertBranchExists(branchId);

        Specification<Listing> specification = ListingSpecifications.belongsToBranch(branchId)
                .and(ListingSpecifications.hasStatus(filter.getStatus()));

        Page<Listing> listings = listingRepository.findAll(specification, withIdTieBreaker(pageable));

        return PageResponse.from(listings.map(listingMapper::toResponse));
    }

    public ListingResponse createListing(UUID branchId, CreateListingRequest request, UUID userId) {
        branchAccessService.assertCanManageBranch(branchId, userId);

        return transactionTemplate.execute(status -> {
            Branch branch = getBranchWithMerchantOrThrow(branchId);
            assertBranchAcceptsListings(branch);

            Listing listing = listingMapper.toEntity(request);
            listing.setBranchId(branchId);
            listing.setStatus(ListingStatus.ACTIVE);
            listing.setAvailableQuantity(request.initialQuantity());

            Listing saved = listingRepository.save(listing);
            outboxEventPublisher.publish(listingEventMapper.toCreatedEvent(saved));

            return listingMapper.toResponse(saved);
        });
    }

    public ListingResponse updateListing(UUID listingId, UpdateListingRequest request, UUID userId) {
        UUID branchId = getBranchIdByListingIdOrThrow(listingId);
        branchAccessService.assertCanManageBranch(branchId, userId);

        return transactionTemplate.execute(status -> {
            Listing listing = getListingOrThrow(listingId);
            assertEditable(listing);
            Branch branch = getBranchWithMerchantOrThrow(branchId);
            assertBranchAcceptsListings(branch);

            Instant previousExpiresAt = listing.getExpiresAt();
            listingMapper.updateEntity(request, listing);
            if (!Objects.equals(previousExpiresAt, listing.getExpiresAt())) {
                outboxEventPublisher.publish(listingEventMapper.toExpirationChangedEvent(listing));
            }

            return listingMapper.toResponse(listing);
        });
    }

    public ListingResponse cancelListing(UUID listingId, UUID userId) {
        UUID branchId = getBranchIdByListingIdOrThrow(listingId);
        branchAccessService.assertCanManageBranch(branchId, userId);

        return transactionTemplate.execute(status -> {
            Listing listing = getListingOrThrow(listingId);
            assertTransitionAllowed(listing, ListingStatus.CANCELLED);

            listing.setStatus(ListingStatus.CANCELLED);
            outboxEventPublisher.publish(listingEventMapper.toCancelledEvent(listing));

            return listingMapper.toResponse(listing);
        });
    }

    @Transactional
    public int expireOutdatedListings() {
        return listingRepository.expireOutdated(clock.instant());
    }

    private Pageable withIdTieBreaker(Pageable pageable) {
        if (pageable.isUnpaged() || pageable.getSort().getOrderFor(Listing_.ID) != null) {
            return pageable;
        }
        Sort sort = pageable.getSort().and(Sort.by(Sort.Order.asc(Listing_.ID)));
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), sort);
    }

    private void assertBranchAcceptsListings(Branch branch) {
        if (!branch.getStatus().canAcceptListings()) {
            throw new BranchNotAcceptingListingsException(branch.getId(), branch.getStatus());
        }

        Merchant merchant = branch.getMerchant();
        if (!merchant.getStatus().isActive()) {
            throw new MerchantNotActiveException(merchant.getId(), merchant.getStatus());
        }
    }

    private boolean canAcceptListings(Branch branch) {
        return branch.getStatus().canAcceptListings() && branch.getMerchant().getStatus().isActive();
    }

    private void assertEditable(Listing listing) {
        if (!listing.getStatus().isEditable()) {
            throw new ListingNotEditableException(listing.getId(), listing.getStatus());
        }
        if (listing.isExpiredAt(clock.instant())) {
            throw new ListingNotEditableException(listing.getId(), listing.getExpiresAt());
        }
    }

    private void assertTransitionAllowed(Listing listing, ListingStatus target) {
        if (!listing.getStatus().canTransitionTo(target)) {
            throw new InvalidListingStatusTransitionException(listing.getId(), listing.getStatus(), target);
        }
    }

    private Listing getListingOrThrow(UUID listingId) {
        return listingRepository.findById(listingId)
                .orElseThrow(() -> new ListingNotFoundException(listingId));
    }

    private UUID getBranchIdByListingIdOrThrow(UUID listingId) {
        return listingRepository.findBranchIdById(listingId)
                .orElseThrow(() -> new ListingNotFoundException(listingId));
    }

    private Branch getBranchWithMerchantOrThrow(UUID branchId) {
        return branchRepository.findWithMerchantById(branchId)
                .orElseThrow(() -> new BranchNotFoundException(branchId));
    }

    private void assertBranchExists(UUID branchId) {
        if (!branchRepository.existsById(branchId)) {
            throw new BranchNotFoundException(branchId);
        }
    }
}
