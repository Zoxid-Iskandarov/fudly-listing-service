package com.fudly.listing.listing.application;

import com.fudly.common.listing.ListingCancelledEvent;
import com.fudly.common.listing.ListingCreatedEvent;
import com.fudly.common.listing.ListingExpirationChangedEvent;
import com.fudly.listing.branch.domain.exception.BranchNotAcceptingListingsException;
import com.fudly.listing.branch.domain.exception.BranchNotFoundException;
import com.fudly.listing.branch.domain.model.Branch;
import com.fudly.listing.branch.domain.model.BranchStatus;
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
import com.fudly.listing.merchant.application.BranchAccessService;
import com.fudly.listing.merchant.domain.exception.BranchAccessDeniedException;
import com.fudly.listing.merchant.domain.exception.MerchantNotActiveException;
import com.fudly.listing.merchant.domain.model.Merchant;
import com.fudly.listing.merchant.domain.model.MerchantStatus;
import com.fudly.listing.shared.dto.PageResponse;
import com.fudly.listing.shared.outbox.ListingEventMapper;
import com.fudly.listing.shared.outbox.OutboxEventPublisher;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class ListingServiceTest {
    private static final UUID BRANCH_ID = UUID.randomUUID();
    private static final UUID MERCHANT_ID = UUID.randomUUID();
    private static final UUID LISTING_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-12-19T12:00:00Z");

    @Mock
    private ListingRepository listingRepository;
    @Mock
    private BranchRepository branchRepository;
    @Mock
    private BranchAccessService branchAccessService;
    @Mock
    private ListingMapper listingMapper;
    @Mock
    private ListingEventMapper listingEventMapper;
    @Mock
    private OutboxEventPublisher outboxEventPublisher;
    @Mock
    private Clock clock;
    @Mock
    private TransactionTemplate transactionTemplate;

    @InjectMocks
    private ListingService listingService;

    @Test
    void getListingById_whenListingIsMissing_shouldThrowListingNotFoundException() {
        // Arrange
        doReturn(Optional.empty()).when(listingRepository).findById(LISTING_ID);

        // Act & Assert
        assertThatThrownBy(() -> listingService.getListingById(LISTING_ID))
                .isInstanceOf(ListingNotFoundException.class)
                .hasMessageContaining(LISTING_ID.toString());
        verifyNoInteractions(listingMapper);
    }

    @Test
    void getListingById_whenListingExists_shouldReturnMapperResponse() {
        // Arrange
        Listing listing = listing(ListingStatus.ACTIVE);
        ListingDetailsResponse expectedResponse = detailsResponse();
        doReturn(Optional.of(listing)).when(listingRepository).findById(LISTING_ID);
        doReturn(expectedResponse).when(listingMapper).toDetailsResponse(listing);

        // Act
        ListingDetailsResponse response = listingService.getListingById(LISTING_ID);

        // Assert
        assertThat(response).isSameAs(expectedResponse);
        verify(listingMapper).toDetailsResponse(listing);
    }

    @Test
    void getListingById_whenListingIsNotActiveAndExpiredByTime_shouldReturnMapperResponse() {
        // Arrange
        Listing listing = listing(ListingStatus.CANCELLED);
        listing.setExpiresAt(NOW.minusSeconds(1));
        ListingDetailsResponse expectedResponse = detailsResponse();
        doReturn(Optional.of(listing)).when(listingRepository).findById(LISTING_ID);
        doReturn(expectedResponse).when(listingMapper).toDetailsResponse(listing);

        // Act
        ListingDetailsResponse response = listingService.getListingById(LISTING_ID);

        // Assert
        assertThat(response).isSameAs(expectedResponse);
        verify(listingMapper).toDetailsResponse(listing);
    }

    @Test
    void getActiveListingsByBranch_whenBranchIsMissing_shouldThrowBranchNotFoundException() {
        // Arrange
        doReturn(Optional.empty()).when(branchRepository).findWithMerchantById(BRANCH_ID);

        // Act & Assert
        assertThatThrownBy(() -> listingService.getActiveListingsByBranch(BRANCH_ID))
                .isInstanceOf(BranchNotFoundException.class)
                .hasMessageContaining(BRANCH_ID.toString());
        verifyNoInteractions(listingRepository, listingMapper);
    }

    @ParameterizedTest
    @EnumSource(value = BranchStatus.class, names = {"TEMPORARILY_CLOSED", "CLOSED"})
    void getActiveListingsByBranch_whenBranchIsNotOpen_shouldReturnEmptyList(BranchStatus status) {
        // Arrange
        doReturn(Optional.of(branch(status, MerchantStatus.ACTIVE)))
                .when(branchRepository)
                .findWithMerchantById(BRANCH_ID);

        // Act
        List<ListingSummaryResponse> listings = listingService.getActiveListingsByBranch(BRANCH_ID);

        // Assert
        assertThat(listings).isEmpty();
        verifyNoInteractions(listingRepository, listingMapper);
    }

    @ParameterizedTest
    @EnumSource(value = MerchantStatus.class, names = {"SUSPENDED", "CLOSED"})
    void getActiveListingsByBranch_whenMerchantIsNotActive_shouldReturnEmptyList(MerchantStatus status) {
        // Arrange
        doReturn(Optional.of(branch(BranchStatus.OPEN, status))).when(branchRepository).findWithMerchantById(BRANCH_ID);

        // Act
        List<ListingSummaryResponse> listings = listingService.getActiveListingsByBranch(BRANCH_ID);

        // Assert
        assertThat(listings).isEmpty();
        verifyNoInteractions(listingRepository, listingMapper);
    }

    @Test
    void getActiveListingsByBranch_whenBranchIsOpen_shouldReturnMappedActiveListings() {
        // Arrange
        UUID secondListingId = UUID.randomUUID();
        givenNow();
        Listing first = listing(ListingStatus.ACTIVE);
        Listing second = listing(ListingStatus.ACTIVE);
        second.setId(secondListingId);
        ListingSummaryResponse firstResponse = summaryResponse(LISTING_ID);
        ListingSummaryResponse secondResponse = summaryResponse(secondListingId);
        doReturn(Optional.of(branch(BranchStatus.OPEN, MerchantStatus.ACTIVE)))
                .when(branchRepository)
                .findWithMerchantById(BRANCH_ID);
        doReturn(List.of(first, second))
                .when(listingRepository)
                .findAllByBranchIdAndStatusAndExpiresAtAfterOrderByCreatedAtDescIdAsc(
                        BRANCH_ID, ListingStatus.ACTIVE, NOW);
        doReturn(firstResponse).when(listingMapper).toSummaryResponse(first);
        doReturn(secondResponse).when(listingMapper).toSummaryResponse(second);

        // Act
        List<ListingSummaryResponse> listings = listingService.getActiveListingsByBranch(BRANCH_ID);

        // Assert
        assertThat(listings).containsExactly(firstResponse, secondResponse);
        verify(listingRepository)
                .findAllByBranchIdAndStatusAndExpiresAtAfterOrderByCreatedAtDescIdAsc(
                        BRANCH_ID, ListingStatus.ACTIVE, NOW);
        verify(listingMapper).toSummaryResponse(first);
        verify(listingMapper).toSummaryResponse(second);
    }

    @Test
    void getActiveListingsByBranch_whenNoActiveListings_shouldReturnEmptyList() {
        // Arrange
        givenNow();
        doReturn(Optional.of(branch(BranchStatus.OPEN, MerchantStatus.ACTIVE)))
                .when(branchRepository)
                .findWithMerchantById(BRANCH_ID);
        doReturn(List.of())
                .when(listingRepository)
                .findAllByBranchIdAndStatusAndExpiresAtAfterOrderByCreatedAtDescIdAsc(
                        BRANCH_ID, ListingStatus.ACTIVE, NOW);

        // Act
        List<ListingSummaryResponse> listings = listingService.getActiveListingsByBranch(BRANCH_ID);

        // Assert
        assertThat(listings).isEmpty();
        verifyNoInteractions(listingMapper);
    }

    @Test
    void getListingsByBranchForManagement_whenAccessDenied_shouldThrowBranchAccessDeniedException() {
        // Arrange
        doThrow(new BranchAccessDeniedException(BRANCH_ID, USER_ID))
                .when(branchAccessService)
                .assertCanManageBranch(BRANCH_ID, USER_ID);

        // Act & Assert
        assertThatThrownBy(() -> listingService.getListingsByBranchForManagement(
                BRANCH_ID, new ListingFilter(), PageRequest.of(0, 10), USER_ID))
                .isInstanceOf(BranchAccessDeniedException.class)
                .hasMessageContaining(BRANCH_ID.toString());
        verify(branchAccessService).assertCanManageBranch(BRANCH_ID, USER_ID);
        verifyNoInteractions(branchRepository, listingRepository, listingMapper);
    }

    @Test
    void getListingsByBranchForManagement_whenBranchIsMissing_shouldThrowBranchNotFoundException() {
        // Arrange
        doReturn(false).when(branchRepository).existsById(BRANCH_ID);

        // Act & Assert
        assertThatThrownBy(() -> listingService.getListingsByBranchForManagement(
                BRANCH_ID, new ListingFilter(), PageRequest.of(0, 10), USER_ID))
                .isInstanceOf(BranchNotFoundException.class)
                .hasMessageContaining(BRANCH_ID.toString());
        verify(branchAccessService).assertCanManageBranch(BRANCH_ID, USER_ID);
        verifyNoInteractions(listingRepository, listingMapper);
    }

    @Test
    void getListingsByBranchForManagement_whenListingsExist_shouldReturnMappedPage() {
        // Arrange
        UUID secondListingId = UUID.randomUUID();
        Pageable pageable = PageRequest.of(0, 5);
        Listing first = listing(ListingStatus.ACTIVE);
        Listing second = listing(ListingStatus.ACTIVE);
        second.setId(secondListingId);
        ListingResponse firstResponse = listingResponse(LISTING_ID);
        ListingResponse secondResponse = listingResponse(secondListingId);
        Page<Listing> page = new PageImpl<>(List.of(first, second), pageable, 5);
        doReturn(true).when(branchRepository).existsById(BRANCH_ID);
        doReturn(page).when(listingRepository)
                .findAll(ArgumentMatchers.<Specification<Listing>>any(), any(Pageable.class));
        doReturn(firstResponse).when(listingMapper).toResponse(first);
        doReturn(secondResponse).when(listingMapper).toResponse(second);
        ListingFilter filter = new ListingFilter();
        filter.setStatus(ListingStatus.ACTIVE);

        // Act
        PageResponse<ListingResponse> response = listingService.getListingsByBranchForManagement(
                BRANCH_ID, filter, pageable, USER_ID);

        // Assert
        assertThat(response.content()).containsExactly(firstResponse, secondResponse);
        assertThat(response.page()).isZero();
        assertThat(response.size()).isEqualTo(5);
        assertThat(response.totalElements()).isEqualTo(5);
        assertThat(response.totalPages()).isEqualTo(1);
        verify(branchAccessService).assertCanManageBranch(BRANCH_ID, USER_ID);
        verify(listingMapper).toResponse(first);
        verify(listingMapper).toResponse(second);
    }

    @Test
    void getListingsByBranchForManagement_whenSortDoesNotContainId_shouldAppendIdAscTieBreaker() {
        // Arrange
        doReturn(true).when(branchRepository).existsById(BRANCH_ID);
        Pageable requested = PageRequest.of(2, 7, Sort.by(Sort.Direction.DESC, Listing_.CREATED_AT));
        Page<Listing> page = new PageImpl<>(List.of(), requested, 0);
        doReturn(page).when(listingRepository)
                .findAll(ArgumentMatchers.<Specification<Listing>>any(), any(Pageable.class));

        // Act
        listingService.getListingsByBranchForManagement(BRANCH_ID, new ListingFilter(), requested, USER_ID);

        // Assert
        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(listingRepository).findAll(
                ArgumentMatchers.<Specification<Listing>>any(), pageableCaptor.capture());
        assertThat(pageableCaptor.getValue().getPageNumber()).isEqualTo(2);
        assertThat(pageableCaptor.getValue().getPageSize()).isEqualTo(7);
        assertThat(pageableCaptor.getValue().getSort()).isEqualTo(
                Sort.by(Sort.Order.desc(Listing_.CREATED_AT), Sort.Order.asc(Listing_.ID)));
    }

    @Test
    void getListingsByBranchForManagement_whenSortContainsId_shouldKeepRequestedSort() {
        // Arrange
        doReturn(true).when(branchRepository).existsById(BRANCH_ID);
        Sort requestedSort = Sort.by(
                Sort.Order.desc(Listing_.ID), Sort.Order.asc(Listing_.CREATED_AT));
        Pageable requested = PageRequest.of(1, 5, requestedSort);
        Page<Listing> page = new PageImpl<>(List.of(), requested, 0);
        doReturn(page).when(listingRepository)
                .findAll(ArgumentMatchers.<Specification<Listing>>any(), any(Pageable.class));

        // Act
        listingService.getListingsByBranchForManagement(BRANCH_ID, new ListingFilter(), requested, USER_ID);

        // Assert
        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(listingRepository).findAll(
                ArgumentMatchers.<Specification<Listing>>any(), pageableCaptor.capture());
        assertThat(pageableCaptor.getValue().getPageNumber()).isEqualTo(1);
        assertThat(pageableCaptor.getValue().getPageSize()).isEqualTo(5);
        assertThat(pageableCaptor.getValue().getSort()).isEqualTo(requestedSort);
    }

    @Test
    void getListingsByBranchForManagement_whenPageableIsUnpaged_shouldKeepUnpagedPageable() {
        // Arrange
        doReturn(true).when(branchRepository).existsById(BRANCH_ID);
        Page<Listing> emptyPage = Page.empty();
        doReturn(emptyPage).when(listingRepository)
                .findAll(ArgumentMatchers.<Specification<Listing>>any(), any(Pageable.class));

        // Act
        listingService.getListingsByBranchForManagement(BRANCH_ID, new ListingFilter(), Pageable.unpaged(), USER_ID);

        // Assert
        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(listingRepository).findAll(
                ArgumentMatchers.<Specification<Listing>>any(), pageableCaptor.capture());
        assertThat(pageableCaptor.getValue().isUnpaged()).isTrue();
    }

    @Test
    void createListing_whenAccessDenied_shouldThrowBranchAccessDeniedException() {
        // Arrange
        doThrow(new BranchAccessDeniedException(BRANCH_ID, USER_ID))
                .when(branchAccessService)
                .assertCanManageBranch(BRANCH_ID, USER_ID);

        // Act & Assert
        assertThatThrownBy(() -> listingService.createListing(BRANCH_ID, createRequest(), USER_ID))
                .isInstanceOf(BranchAccessDeniedException.class)
                .hasMessageContaining(BRANCH_ID.toString());
        verifyNoInteractions(branchRepository, listingRepository, listingMapper,
                listingEventMapper, outboxEventPublisher, transactionTemplate);
    }

    @Test
    void createListing_whenBranchIsMissing_shouldThrowBranchNotFoundException() {
        // Arrange
        givenTransactionExecutes();
        doReturn(Optional.empty()).when(branchRepository).findWithMerchantById(BRANCH_ID);

        // Act & Assert
        assertThatThrownBy(() -> listingService.createListing(BRANCH_ID, createRequest(), USER_ID))
                .isInstanceOf(BranchNotFoundException.class)
                .hasMessageContaining(BRANCH_ID.toString());
        verifyNoInteractions(listingRepository, listingMapper, listingEventMapper, outboxEventPublisher);
    }

    @ParameterizedTest
    @EnumSource(value = BranchStatus.class, names = {"TEMPORARILY_CLOSED", "CLOSED"})
    void createListing_whenBranchIsNotAcceptingListings_shouldThrowBranchNotAcceptingListingsException(
            BranchStatus status) {
        // Arrange
        givenTransactionExecutes();
        doReturn(Optional.of(branch(status, MerchantStatus.ACTIVE)))
                .when(branchRepository)
                .findWithMerchantById(BRANCH_ID);

        // Act & Assert
        assertThatThrownBy(() -> listingService.createListing(BRANCH_ID, createRequest(), USER_ID))
                .isInstanceOf(BranchNotAcceptingListingsException.class)
                .hasMessageContaining(BRANCH_ID.toString());
        verifyNoInteractions(listingRepository, listingMapper, listingEventMapper, outboxEventPublisher);
    }

    @ParameterizedTest
    @EnumSource(value = MerchantStatus.class, names = {"SUSPENDED", "CLOSED"})
    void createListing_whenMerchantIsNotActive_shouldThrowMerchantNotActiveException(
            MerchantStatus status) {
        // Arrange
        givenTransactionExecutes();
        doReturn(Optional.of(branch(BranchStatus.OPEN, status)))
                .when(branchRepository)
                .findWithMerchantById(BRANCH_ID);

        // Act & Assert
        assertThatThrownBy(() -> listingService.createListing(BRANCH_ID, createRequest(), USER_ID))
                .isInstanceOf(MerchantNotActiveException.class)
                .hasMessageContaining(MERCHANT_ID.toString());
        verifyNoInteractions(listingRepository, listingMapper, listingEventMapper, outboxEventPublisher);
    }

    @Test
    void createListing_whenRequestIsValid_shouldCreateActiveListingPublishEventAndReturnResponse() {
        // Arrange
        CreateListingRequest request = createRequest();
        Listing mapped = new Listing();
        mapped.setInitialQuantity(request.initialQuantity());
        mapped.setAvailableQuantity(0);
        mapped.setStatus(ListingStatus.CANCELLED);
        ListingCreatedEvent event = new ListingCreatedEvent(
                LISTING_ID, BRANCH_ID, request.initialQuantity(), request.expiresAt());
        ListingResponse expectedResponse = listingResponse(LISTING_ID);
        givenTransactionExecutes();
        doReturn(Optional.of(branch(BranchStatus.OPEN, MerchantStatus.ACTIVE)))
                .when(branchRepository)
                .findWithMerchantById(BRANCH_ID);
        doReturn(mapped).when(listingMapper).toEntity(request);
        doAnswer(invocation -> {
            Listing saved = invocation.getArgument(0);
            saved.setId(LISTING_ID);
            return saved;
        }).when(listingRepository).save(mapped);
        doReturn(event).when(listingEventMapper).toCreatedEvent(mapped);
        doReturn(expectedResponse).when(listingMapper).toResponse(mapped);

        // Act
        ListingResponse response = listingService.createListing(BRANCH_ID, request, USER_ID);

        // Assert
        assertThat(response).isSameAs(expectedResponse);
        assertThat(mapped.getBranchId()).isEqualTo(BRANCH_ID);
        assertThat(mapped.getStatus()).isEqualTo(ListingStatus.ACTIVE);
        assertThat(mapped.getAvailableQuantity()).isEqualTo(request.initialQuantity());
        assertThat(mapped.getInitialQuantity()).isEqualTo(request.initialQuantity());
        verify(branchAccessService).assertCanManageBranch(BRANCH_ID, USER_ID);
        verify(listingMapper).toEntity(request);
        verify(listingRepository).save(mapped);
        verify(listingEventMapper).toCreatedEvent(mapped);
        verify(outboxEventPublisher).publish(event);
        verify(listingMapper).toResponse(mapped);
        verify(transactionTemplate).execute(any());
    }

    @Test
    void updateListing_whenListingIsMissingOnFirstLookup_shouldThrowListingNotFoundException() {
        // Arrange
        doReturn(Optional.empty()).when(listingRepository).findBranchIdById(LISTING_ID);

        // Act & Assert
        assertThatThrownBy(() -> listingService.updateListing(LISTING_ID, updateRequest(), USER_ID))
                .isInstanceOf(ListingNotFoundException.class)
                .hasMessageContaining(LISTING_ID.toString());
        verifyNoInteractions(branchAccessService, branchRepository, listingMapper, transactionTemplate);
    }

    @Test
    void updateListing_whenAccessDenied_shouldThrowBranchAccessDeniedException() {
        // Arrange
        doReturn(Optional.of(BRANCH_ID)).when(listingRepository).findBranchIdById(LISTING_ID);
        doThrow(new BranchAccessDeniedException(BRANCH_ID, USER_ID))
                .when(branchAccessService)
                .assertCanManageBranch(BRANCH_ID, USER_ID);

        // Act & Assert
        assertThatThrownBy(() -> listingService.updateListing(LISTING_ID, updateRequest(), USER_ID))
                .isInstanceOf(BranchAccessDeniedException.class)
                .hasMessageContaining(BRANCH_ID.toString());
        verify(listingRepository, never()).findById(LISTING_ID);
        verifyNoInteractions(branchRepository, listingMapper, transactionTemplate, outboxEventPublisher);
    }

    @Test
    void updateListing_whenListingIsMissingInsideTransaction_shouldThrowListingNotFoundException() {
        // Arrange
        givenTransactionExecutes();
        doReturn(Optional.of(BRANCH_ID)).when(listingRepository).findBranchIdById(LISTING_ID);
        doReturn(Optional.empty()).when(listingRepository).findById(LISTING_ID);

        // Act & Assert
        assertThatThrownBy(() -> listingService.updateListing(LISTING_ID, updateRequest(), USER_ID))
                .isInstanceOf(ListingNotFoundException.class)
                .hasMessageContaining(LISTING_ID.toString());
        verifyNoInteractions(branchRepository, listingMapper, outboxEventPublisher);
    }

    @ParameterizedTest
    @EnumSource(value = ListingStatus.class, names = {"CANCELLED", "EXPIRED"})
    void updateListing_whenListingStatusIsNotEditable_shouldThrowListingNotEditableException(
            ListingStatus status) {
        // Arrange
        givenTransactionExecutes();
        doReturn(Optional.of(BRANCH_ID)).when(listingRepository).findBranchIdById(LISTING_ID);
        doReturn(Optional.of(listing(status))).when(listingRepository).findById(LISTING_ID);

        // Act & Assert
        assertThatThrownBy(() -> listingService.updateListing(LISTING_ID, updateRequest(), USER_ID))
                .isInstanceOf(ListingNotEditableException.class)
                .hasMessageContaining(LISTING_ID.toString());
        verifyNoInteractions(branchRepository, listingMapper, outboxEventPublisher);
    }

    @Test
    void updateListing_whenListingIsExpiredByTime_shouldThrowListingNotEditableException() {
        // Arrange
        givenNow();
        givenTransactionExecutes();
        Listing active = listing(ListingStatus.ACTIVE);
        active.setExpiresAt(NOW);
        doReturn(Optional.of(BRANCH_ID)).when(listingRepository).findBranchIdById(LISTING_ID);
        doReturn(Optional.of(active)).when(listingRepository).findById(LISTING_ID);

        // Act & Assert
        assertThatThrownBy(() -> listingService.updateListing(LISTING_ID, updateRequest(), USER_ID))
                .isInstanceOf(ListingNotEditableException.class)
                .hasMessageContaining(LISTING_ID.toString());
        verifyNoInteractions(branchRepository, listingMapper, outboxEventPublisher);
    }

    @Test
    void updateListing_whenBranchIsMissing_shouldThrowBranchNotFoundException() {
        // Arrange
        givenNow();
        givenTransactionExecutes();
        doReturn(Optional.of(BRANCH_ID)).when(listingRepository).findBranchIdById(LISTING_ID);
        doReturn(Optional.of(listing(ListingStatus.ACTIVE))).when(listingRepository).findById(LISTING_ID);
        doReturn(Optional.empty()).when(branchRepository).findWithMerchantById(BRANCH_ID);

        // Act & Assert
        assertThatThrownBy(() -> listingService.updateListing(LISTING_ID, updateRequest(), USER_ID))
                .isInstanceOf(BranchNotFoundException.class)
                .hasMessageContaining(BRANCH_ID.toString());
        verifyNoInteractions(listingMapper, outboxEventPublisher);
    }

    @ParameterizedTest
    @EnumSource(value = BranchStatus.class, names = {"TEMPORARILY_CLOSED", "CLOSED"})
    void updateListing_whenBranchIsNotAcceptingListings_shouldThrowBranchNotAcceptingListingsException(
            BranchStatus status) {
        // Arrange
        givenNow();
        givenTransactionExecutes();
        doReturn(Optional.of(BRANCH_ID)).when(listingRepository).findBranchIdById(LISTING_ID);
        doReturn(Optional.of(listing(ListingStatus.ACTIVE))).when(listingRepository).findById(LISTING_ID);
        doReturn(Optional.of(branch(status, MerchantStatus.ACTIVE)))
                .when(branchRepository)
                .findWithMerchantById(BRANCH_ID);

        // Act & Assert
        assertThatThrownBy(() -> listingService.updateListing(LISTING_ID, updateRequest(), USER_ID))
                .isInstanceOf(BranchNotAcceptingListingsException.class)
                .hasMessageContaining(BRANCH_ID.toString());
        verifyNoInteractions(listingMapper, outboxEventPublisher);
    }

    @ParameterizedTest
    @EnumSource(value = MerchantStatus.class, names = {"SUSPENDED", "CLOSED"})
    void updateListing_whenMerchantIsNotActive_shouldThrowMerchantNotActiveException(
            MerchantStatus status) {
        // Arrange
        givenNow();
        givenTransactionExecutes();
        doReturn(Optional.of(BRANCH_ID)).when(listingRepository).findBranchIdById(LISTING_ID);
        doReturn(Optional.of(listing(ListingStatus.ACTIVE))).when(listingRepository).findById(LISTING_ID);
        doReturn(Optional.of(branch(BranchStatus.OPEN, status)))
                .when(branchRepository)
                .findWithMerchantById(BRANCH_ID);

        // Act & Assert
        assertThatThrownBy(() -> listingService.updateListing(LISTING_ID, updateRequest(), USER_ID))
                .isInstanceOf(MerchantNotActiveException.class)
                .hasMessageContaining(MERCHANT_ID.toString());
        verifyNoInteractions(listingMapper, outboxEventPublisher);
    }

    @Test
    void updateListing_whenRequestIsValid_shouldUpdateEditableFieldsAndReturnResponse() {
        // Arrange
        UpdateListingRequest request = updateRequest();
        Listing listing = listing(ListingStatus.ACTIVE);
        listing.setExpiresAt(request.expiresAt());
        ListingResponse expectedResponse = listingResponse(LISTING_ID);
        givenNow();
        givenTransactionExecutes();
        doReturn(Optional.of(BRANCH_ID)).when(listingRepository).findBranchIdById(LISTING_ID);
        doReturn(Optional.of(listing)).when(listingRepository).findById(LISTING_ID);
        doReturn(Optional.of(branch(BranchStatus.OPEN, MerchantStatus.ACTIVE)))
                .when(branchRepository)
                .findWithMerchantById(BRANCH_ID);
        doReturn(expectedResponse).when(listingMapper).toResponse(listing);

        // Act
        ListingResponse response = listingService.updateListing(LISTING_ID, request, USER_ID);

        // Assert
        assertThat(response).isSameAs(expectedResponse);
        verify(branchAccessService).assertCanManageBranch(BRANCH_ID, USER_ID);
        verify(listingMapper).updateEntity(request, listing);
        verify(listingMapper).toResponse(listing);
        verify(listingRepository, never()).save(any());
        verifyNoInteractions(listingEventMapper, outboxEventPublisher);
    }

    @Test
    void updateListing_whenExpiresAtChanged_shouldPublishExpirationChangedEvent() {
        // Arrange
        UpdateListingRequest request = updateRequest();
        Listing listing = listing(ListingStatus.ACTIVE);
        ListingExpirationChangedEvent event = new ListingExpirationChangedEvent(
                LISTING_ID, request.expiresAt());
        ListingResponse expectedResponse = listingResponse(LISTING_ID);
        givenNow();
        givenTransactionExecutes();
        doReturn(Optional.of(BRANCH_ID)).when(listingRepository).findBranchIdById(LISTING_ID);
        doReturn(Optional.of(listing)).when(listingRepository).findById(LISTING_ID);
        doReturn(Optional.of(branch(BranchStatus.OPEN, MerchantStatus.ACTIVE)))
                .when(branchRepository)
                .findWithMerchantById(BRANCH_ID);
        doAnswer(invocation -> {
            listing.setExpiresAt(request.expiresAt());
            return null;
        }).when(listingMapper).updateEntity(request, listing);
        doReturn(event).when(listingEventMapper).toExpirationChangedEvent(listing);
        doReturn(expectedResponse).when(listingMapper).toResponse(listing);

        // Act
        ListingResponse response = listingService.updateListing(LISTING_ID, request, USER_ID);

        // Assert
        assertThat(response).isSameAs(expectedResponse);
        assertThat(listing.getExpiresAt()).isEqualTo(request.expiresAt());
        verify(listingMapper).updateEntity(request, listing);
        verify(listingEventMapper).toExpirationChangedEvent(listing);
        verify(outboxEventPublisher).publish(event);
        verify(listingMapper).toResponse(listing);
    }

    @Test
    void cancelListing_whenListingIsMissingOnFirstLookup_shouldThrowListingNotFoundException() {
        // Arrange
        doReturn(Optional.empty()).when(listingRepository).findBranchIdById(LISTING_ID);

        // Act & Assert
        assertThatThrownBy(() -> listingService.cancelListing(LISTING_ID, USER_ID))
                .isInstanceOf(ListingNotFoundException.class)
                .hasMessageContaining(LISTING_ID.toString());
        verifyNoInteractions(branchAccessService, listingMapper, transactionTemplate, outboxEventPublisher);
    }

    @Test
    void cancelListing_whenAccessDenied_shouldThrowBranchAccessDeniedException() {
        // Arrange
        doReturn(Optional.of(BRANCH_ID)).when(listingRepository).findBranchIdById(LISTING_ID);
        doThrow(new BranchAccessDeniedException(BRANCH_ID, USER_ID))
                .when(branchAccessService)
                .assertCanManageBranch(BRANCH_ID, USER_ID);

        // Act & Assert
        assertThatThrownBy(() -> listingService.cancelListing(LISTING_ID, USER_ID))
                .isInstanceOf(BranchAccessDeniedException.class)
                .hasMessageContaining(BRANCH_ID.toString());
        verify(listingRepository, never()).findById(LISTING_ID);
        verifyNoInteractions(listingMapper, transactionTemplate, outboxEventPublisher);
    }

    @Test
    void cancelListing_whenListingIsMissingInsideTransaction_shouldThrowListingNotFoundException() {
        // Arrange
        givenTransactionExecutes();
        doReturn(Optional.of(BRANCH_ID)).when(listingRepository).findBranchIdById(LISTING_ID);
        doReturn(Optional.empty()).when(listingRepository).findById(LISTING_ID);

        // Act & Assert
        assertThatThrownBy(() -> listingService.cancelListing(LISTING_ID, USER_ID))
                .isInstanceOf(ListingNotFoundException.class)
                .hasMessageContaining(LISTING_ID.toString());
        verifyNoInteractions(listingMapper, listingEventMapper, outboxEventPublisher);
    }

    @ParameterizedTest
    @EnumSource(value = ListingStatus.class, names = {"CANCELLED", "EXPIRED"})
    void cancelListing_whenStatusTransitionIsNotAllowed_shouldThrowInvalidListingStatusTransitionException(
            ListingStatus status) {
        // Arrange
        givenTransactionExecutes();
        doReturn(Optional.of(BRANCH_ID)).when(listingRepository).findBranchIdById(LISTING_ID);
        doReturn(Optional.of(listing(status))).when(listingRepository).findById(LISTING_ID);

        // Act & Assert
        assertThatThrownBy(() -> listingService.cancelListing(LISTING_ID, USER_ID))
                .isInstanceOf(InvalidListingStatusTransitionException.class)
                .hasMessageContaining(LISTING_ID.toString());
        verifyNoInteractions(listingMapper, listingEventMapper, outboxEventPublisher);
    }

    @Test
    void cancelListing_whenListingIsActive_shouldCancelListingAndPublishEvent() {
        // Arrange
        Listing listing = listing(ListingStatus.ACTIVE);
        ListingCancelledEvent event = new ListingCancelledEvent(LISTING_ID);
        ListingResponse expectedResponse = listingResponse(LISTING_ID);
        givenTransactionExecutes();
        doReturn(Optional.of(BRANCH_ID)).when(listingRepository).findBranchIdById(LISTING_ID);
        doReturn(Optional.of(listing)).when(listingRepository).findById(LISTING_ID);
        doReturn(event).when(listingEventMapper).toCancelledEvent(listing);
        doReturn(expectedResponse).when(listingMapper).toResponse(listing);

        // Act
        ListingResponse response = listingService.cancelListing(LISTING_ID, USER_ID);

        // Assert
        assertThat(response).isSameAs(expectedResponse);
        assertThat(listing.getStatus()).isEqualTo(ListingStatus.CANCELLED);
        verify(branchAccessService).assertCanManageBranch(BRANCH_ID, USER_ID);
        verify(listingEventMapper).toCancelledEvent(listing);
        verify(outboxEventPublisher).publish(event);
        verify(listingMapper).toResponse(listing);
        verifyNoInteractions(branchRepository, clock);
    }

    @Test
    void expireOutdatedListings_whenCalled_shouldReturnExpiredListingCount() {
        // Arrange
        givenNow();
        doReturn(3).when(listingRepository).expireOutdated(NOW);

        // Act
        int expiredCount = listingService.expireOutdatedListings();

        // Assert
        assertThat(expiredCount).isEqualTo(3);
        verify(listingRepository).expireOutdated(NOW);
        verifyNoInteractions(outboxEventPublisher);
    }

    private void givenNow() {
        doReturn(NOW).when(clock).instant();
    }

    private void givenTransactionExecutes() {
        doAnswer(invocation -> {
            TransactionCallback<?> callback = invocation.getArgument(0);
            return callback.doInTransaction(mock(TransactionStatus.class));
        }).when(transactionTemplate).execute(any());
    }

    private static Branch branch(BranchStatus status, MerchantStatus merchantStatus) {
        Branch branch = new Branch();
        branch.setId(BRANCH_ID);
        branch.setStatus(status);
        branch.setMerchant(merchant(merchantStatus));
        return branch;
    }

    private static Merchant merchant(MerchantStatus status) {
        Merchant merchant = new Merchant();
        merchant.setId(MERCHANT_ID);
        merchant.setStatus(status);
        return merchant;
    }

    private static Listing listing(ListingStatus status) {
        Listing listing = new Listing();
        listing.setId(LISTING_ID);
        listing.setBranchId(BRANCH_ID);
        listing.setTitle("Yogurt");
        listing.setDescription("Natural yogurt near expiry");
        listing.setOriginalPrice(new BigDecimal("10.00"));
        listing.setDiscountedPrice(new BigDecimal("5.00"));
        listing.setInitialQuantity(10);
        listing.setAvailableQuantity(10);
        listing.setExpiresAt(NOW.plusSeconds(3_600));
        listing.setStatus(status);
        return listing;
    }

    private static CreateListingRequest createRequest() {
        return new CreateListingRequest(
                "Yogurt",
                "Natural yogurt near expiry",
                new BigDecimal("10.00"),
                new BigDecimal("5.00"),
                10,
                NOW.plusSeconds(3_600));
    }

    private static UpdateListingRequest updateRequest() {
        return new UpdateListingRequest(
                "Yogurt 2",
                "Natural yogurt near expiry",
                new BigDecimal("10.00"),
                new BigDecimal("4.00"),
                NOW.plusSeconds(7_200));
    }

    private static ListingDetailsResponse detailsResponse() {
        return new ListingDetailsResponse(
                LISTING_ID, "Yogurt", new BigDecimal("10.00"), new BigDecimal("5.00"), 50,
                NOW.plusSeconds(3_600), 3, BRANCH_ID, "Natural yogurt near expiry",
                ListingStatus.ACTIVE);
    }

    private static ListingSummaryResponse summaryResponse(UUID listingId) {
        return new ListingSummaryResponse(
                listingId, "Yogurt", new BigDecimal("10.00"), new BigDecimal("5.00"), 50,
                NOW.plusSeconds(3_600), 10);
    }

    private static ListingResponse listingResponse(UUID listingId) {
        return new ListingResponse(
                listingId, BRANCH_ID, "Yogurt", "Natural yogurt near expiry",
                new BigDecimal("10.00"), new BigDecimal("5.00"), 50, 10, 10,
                NOW.plusSeconds(3_600), ListingStatus.ACTIVE);
    }
}
