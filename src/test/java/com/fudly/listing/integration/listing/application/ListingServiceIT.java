package com.fudly.listing.integration.listing.application;

import com.fudly.common.listing.ListingCancelledEvent;
import com.fudly.common.listing.ListingCreatedEvent;
import com.fudly.common.listing.ListingEventType;
import com.fudly.common.listing.ListingExpirationChangedEvent;
import com.fudly.common.merchant.BranchStatus;
import com.fudly.common.merchant.BranchUpsertedEvent;
import com.fudly.common.merchant.MerchantStatus;
import com.fudly.common.merchant.MerchantUpsertedEvent;
import com.fudly.listing.branch.application.BranchService;
import com.fudly.listing.branch.domain.exception.BranchNotAcceptingListingsException;
import com.fudly.listing.branch.domain.exception.BranchNotFoundException;
import com.fudly.listing.branch.domain.repository.BranchRepository;
import com.fudly.listing.integration.IntegrationTestBase;
import com.fudly.listing.listing.application.ListingService;
import com.fudly.listing.listing.application.dto.CreateListingRequest;
import com.fudly.listing.listing.application.dto.ListingDetailsResponse;
import com.fudly.listing.listing.application.dto.ListingFilter;
import com.fudly.listing.listing.application.dto.ListingResponse;
import com.fudly.listing.listing.application.dto.ListingSummaryResponse;
import com.fudly.listing.listing.application.dto.UpdateListingRequest;
import com.fudly.listing.listing.domain.exception.InvalidListingStatusTransitionException;
import com.fudly.listing.listing.domain.exception.ListingNotEditableException;
import com.fudly.listing.listing.domain.exception.ListingNotFoundException;
import com.fudly.listing.listing.domain.model.Listing;
import com.fudly.listing.listing.domain.model.ListingStatus;
import com.fudly.listing.listing.domain.model.Listing_;
import com.fudly.listing.listing.domain.repository.ListingRepository;
import com.fudly.listing.merchant.application.MerchantService;
import com.fudly.listing.merchant.domain.exception.BranchAccessDeniedException;
import com.fudly.listing.merchant.domain.exception.MerchantNotActiveException;
import com.fudly.listing.merchant.domain.repository.MerchantRepository;
import com.fudly.listing.shared.dto.PageResponse;
import com.fudly.listing.shared.outbox.OutboxEvent;
import com.fudly.listing.shared.outbox.OutboxEventRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;

class ListingServiceIT extends IntegrationTestBase {
    private static final Instant FIXED_NOW = Instant.parse("2026-12-16T10:00:00Z");
    private static final Instant FUTURE_EXPIRES_AT = FIXED_NOW.plusSeconds(3_600);
    private static final Instant PAST_EXPIRES_AT = FIXED_NOW.minusSeconds(60);
    private static final UUID USER_ID = UUID.randomUUID();
    private static final String MERCHANT_NAME = "Starbucks";
    private static final String BRANCH_ADDRESS = "123 Main Street";
    private static final double LATITUDE = 41.311;
    private static final double LONGITUDE = 69.24;
    private static final String TASHKENT_TIMEZONE = "Asia/Tashkent";

    @Autowired
    private ListingService listingService;
    @Autowired
    private ListingRepository listingRepository;
    @Autowired
    private BranchRepository branchRepository;
    @Autowired
    private MerchantRepository merchantRepository;
    @Autowired
    private MerchantService merchantService;
    @Autowired
    private BranchService branchService;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private OutboxEventRepository outboxEventRepository;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private UUID merchantId;
    private UUID branchId;
    private TransactionTemplate transactionTemplate;

    @BeforeEach
    void setUp() {
        transactionTemplate = new TransactionTemplate(transactionManager);
        doReturn(FIXED_NOW).when(clock).instant();
        cleanDatabase();
        merchantId = UUID.randomUUID();
        branchId = UUID.randomUUID();
        transactionTemplate.executeWithoutResult(tx -> {
            merchantService.upsert(new MerchantUpsertedEvent(merchantId, MERCHANT_NAME, MerchantStatus.ACTIVE));
            branchService.upsert(branchEvent(BranchStatus.OPEN));
        });
    }

    @AfterEach
    void tearDown() {
        cleanDatabase();
    }

    @Test
    void createListing_whenRequestIsValid_shouldPersistActiveListingWithAvailableEqualToInitial() {
        // Arrange
        allowBranchManagement();

        // Act
        ListingResponse response = listingService.createListing(branchId, listingRequest(), USER_ID);

        // Assert
        Listing stored = listingState(response.id());
        assertThat(stored.getStatus()).isEqualTo(ListingStatus.ACTIVE);
        assertThat(stored.getAvailableQuantity()).isEqualTo(stored.getInitialQuantity());
        assertThat(stored.getBranchId()).isEqualTo(branchId);
        assertThat(stored.getCreatedAt()).isNotNull();
        assertThat(stored.getUpdatedAt()).isNotNull();
        assertThat(stored.getVersion()).isZero();
    }

    @Test
    void createListing_whenRequestIsValid_shouldPersistListingCreatedOutboxEvent() throws Exception {
        // Arrange
        allowBranchManagement();
        CreateListingRequest request = listingRequest();

        // Act
        ListingResponse created = listingService.createListing(branchId, request, USER_ID);

        // Assert
        List<OutboxEvent> events = outboxEvents();
        assertThat(events).singleElement().satisfies(event -> {
            assertThat(event.getId()).isNotNull();
            assertThat(event.getAggregateType()).isEqualTo("listing");
            assertThat(event.getAggregateId()).isEqualTo(created.id());
            assertThat(event.getEventType()).isEqualTo(ListingEventType.LISTING_CREATED.value());
            assertThat(event.getCreatedAt()).isNotNull();
        });
        OutboxEvent stored = events.getFirst();
        JsonNode payload = stored.getPayload();
        assertThat(payload.size()).isEqualTo(4);
        assertThat(payload.get("listingId").asString()).isEqualTo(created.id().toString());
        assertThat(payload.get("branchId").asString()).isEqualTo(branchId.toString());
        assertThat(payload.get("initialQuantity").asInt()).isEqualTo(10);
        assertThat(payload.get("expiresAt").isString()).isTrue();
        assertThat(objectMapper.treeToValue(payload, ListingCreatedEvent.class))
                .isEqualTo(new ListingCreatedEvent(created.id(), branchId, 10, request.expiresAt()));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT jsonb_typeof(payload) FROM outbox WHERE id = ?", String.class, stored.getId()))
                .isEqualTo("object");
    }

    @Test
    void createListing_whenTransactionRollsBack_shouldNotPersistListingOrOutboxEvent() {
        // Arrange
        allowBranchManagement();

        // Act & Assert
        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
            listingService.createListing(branchId, listingRequest(), USER_ID);
            throw new IllegalStateException("rollback");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(allListings()).isEmpty();
        assertThat(outboxEvents()).isEmpty();
    }

    @Test
    void createListing_whenOutboxWriteFails_shouldNotPersistListing() {
        // Arrange
        allowBranchManagement();
        jdbcTemplate.execute("""
                CREATE FUNCTION fail_outbox_insert() RETURNS trigger AS $$
                BEGIN
                    RAISE EXCEPTION 'outbox write failed';
                END;
                $$ LANGUAGE plpgsql
                """);
        jdbcTemplate.execute("""
                CREATE TRIGGER fail_outbox_insert_trigger
                BEFORE INSERT ON outbox
                FOR EACH ROW EXECUTE FUNCTION fail_outbox_insert()
                """);

        // Act & Assert
        try {
            assertThatThrownBy(() -> listingService.createListing(branchId, listingRequest(), USER_ID))
                    .isInstanceOf(DataAccessException.class);
        } finally {
            jdbcTemplate.execute("DROP TRIGGER IF EXISTS fail_outbox_insert_trigger ON outbox");
            jdbcTemplate.execute("DROP FUNCTION IF EXISTS fail_outbox_insert()");
        }
        assertThat(allListings()).isEmpty();
        assertThat(outboxEvents()).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = BranchStatus.class, names = {"CLOSED", "TEMPORARILY_CLOSED"})
    void createListing_whenBranchIsNotAcceptingListings_shouldNotPersistListing(BranchStatus status) {
        // Arrange
        allowBranchManagement();
        setBranchStatus(status);

        // Act & Assert
        assertThatThrownBy(() -> listingService.createListing(branchId, listingRequest(), USER_ID))
                .isInstanceOf(BranchNotAcceptingListingsException.class);
        assertThat(allListings()).isEmpty();
        assertThat(outboxEvents()).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = MerchantStatus.class, names = {"SUSPENDED", "CLOSED"})
    void createListing_whenMerchantIsNotActive_shouldNotPersistListing(MerchantStatus status) {
        // Arrange
        allowBranchManagement();
        setMerchantStatus(status);

        // Act & Assert
        assertThatThrownBy(() -> listingService.createListing(branchId, listingRequest(), USER_ID))
                .isInstanceOf(MerchantNotActiveException.class);
        assertThat(allListings()).isEmpty();
        assertThat(outboxEvents()).isEmpty();
    }

    @Test
    void createListing_whenBranchIsMissing_shouldThrowBranchNotFoundException() {
        // Arrange
        allowBranchManagement();
        UUID missingBranchId = UUID.randomUUID();

        // Act & Assert
        assertThatThrownBy(() -> listingService.createListing(missingBranchId, listingRequest(), USER_ID))
                .isInstanceOf(BranchNotFoundException.class)
                .hasMessageContaining(missingBranchId.toString());
        assertThat(allListings()).isEmpty();
        assertThat(outboxEvents()).isEmpty();
    }

    @Test
    void createListing_whenAccessDenied_shouldNotPersistListing() {
        // Arrange
        doReturn(false).when(merchantServiceClient).canManageBranch(branchId, USER_ID);

        // Act & Assert
        assertThatThrownBy(() -> listingService.createListing(branchId, listingRequest(), USER_ID))
                .isInstanceOf(BranchAccessDeniedException.class);
        assertThat(allListings()).isEmpty();
        assertThat(outboxEvents()).isEmpty();
    }

    @Test
    void createListing_whenCheckingAccess_shouldNotHaveActiveTransaction() {
        // Arrange
        doAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return true;
        }).when(merchantServiceClient).canManageBranch(branchId, USER_ID);

        // Act
        ListingResponse response = listingService.createListing(branchId, listingRequest(), USER_ID);

        // Assert
        assertThat(response.status()).isEqualTo(ListingStatus.ACTIVE);
    }

    @Test
    void updateListing_whenListingIsActive_shouldUpdateEditableFieldsAndKeepQuantities() {
        // Arrange
        allowBranchManagement();
        UUID listingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        UpdateListingRequest request = updateRequest("Yogurt 2", "4.00");

        // Act
        listingService.updateListing(listingId, request, USER_ID);

        // Assert
        Listing stored = listingState(listingId);
        assertThat(stored.getTitle()).isEqualTo("Yogurt 2");
        assertThat(stored.getDiscountedPrice()).isEqualByComparingTo("4.00");
        assertThat(stored.getInitialQuantity()).isEqualTo(10);
        assertThat(stored.getAvailableQuantity()).isEqualTo(10);
        assertThat(stored.getStatus()).isEqualTo(ListingStatus.ACTIVE);
        assertThat(stored.getVersion()).isEqualTo(1);
    }

    @ParameterizedTest
    @EnumSource(value = BranchStatus.class, names = {"CLOSED", "TEMPORARILY_CLOSED"})
    void updateListing_whenBranchIsNotOpen_shouldNotUpdate(BranchStatus status) {
        // Arrange
        allowBranchManagement();
        UUID listingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        setBranchStatus(status);

        // Act & Assert
        assertThatThrownBy(() -> listingService.updateListing(
                listingId, updateRequest("Yogurt 2", "4.00"), USER_ID))
                .isInstanceOf(BranchNotAcceptingListingsException.class);
        assertThat(listingState(listingId).getTitle()).isEqualTo("Yogurt");
    }

    @ParameterizedTest
    @EnumSource(value = MerchantStatus.class, names = {"SUSPENDED", "CLOSED"})
    void updateListing_whenMerchantIsNotActive_shouldNotUpdate(MerchantStatus status) {
        // Arrange
        allowBranchManagement();
        UUID listingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        setMerchantStatus(status);

        // Act & Assert
        assertThatThrownBy(() -> listingService.updateListing(
                listingId, updateRequest("Yogurt 2", "4.00"), USER_ID))
                .isInstanceOf(MerchantNotActiveException.class);
        assertThat(listingState(listingId).getTitle()).isEqualTo("Yogurt");
    }

    @ParameterizedTest
    @EnumSource(value = ListingStatus.class, names = {"CANCELLED", "EXPIRED"})
    void updateListing_whenListingStatusIsNotEditable_shouldNotUpdate(ListingStatus status) {
        // Arrange
        allowBranchManagement();
        UUID listingId = saveListingDirectly(FUTURE_EXPIRES_AT, status);

        // Act & Assert
        assertThatThrownBy(() -> listingService.updateListing(
                listingId, updateRequest("Yogurt 2", "4.00"), USER_ID))
                .isInstanceOf(ListingNotEditableException.class);
        assertThat(listingState(listingId).getTitle()).isEqualTo("Yogurt");
    }

    @Test
    void updateListing_whenListingIsMissing_shouldThrowListingNotFoundException() {
        // Arrange
        UUID listingId = UUID.randomUUID();

        // Act & Assert
        assertThatThrownBy(() -> listingService.updateListing(
                listingId, updateRequest("Yogurt 2", "4.00"), USER_ID))
                .isInstanceOf(ListingNotFoundException.class)
                .hasMessageContaining(listingId.toString());
        assertThat(outboxEvents()).isEmpty();
    }

    @Test
    void updateListing_whenAccessDenied_shouldNotUpdate() {
        // Arrange
        allowBranchManagement();
        UUID listingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        doReturn(false).when(merchantServiceClient).canManageBranch(branchId, USER_ID);

        // Act & Assert
        assertThatThrownBy(() -> listingService.updateListing(
                listingId, updateRequest("Yogurt 2", "4.00"), USER_ID))
                .isInstanceOf(BranchAccessDeniedException.class);
        assertThat(listingState(listingId).getTitle()).isEqualTo("Yogurt");
    }

    @Test
    void updateListing_whenListingExpiresWhileCheckingAccess_shouldNotUpdate() {
        // Arrange
        allowBranchManagement();
        UUID listingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        doAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            jdbcTemplate.update(
                    "UPDATE listing SET status = 'EXPIRED', version = version + 1 WHERE id = ?", listingId);
            return true;
        }).when(merchantServiceClient).canManageBranch(branchId, USER_ID);

        // Act & Assert
        assertThatThrownBy(() -> listingService.updateListing(
                listingId, updateRequest("Yogurt 2", "4.00"), USER_ID))
                .isInstanceOf(ListingNotEditableException.class)
                .hasMessageContaining(listingId.toString());
        Listing stored = listingState(listingId);
        assertThat(stored.getTitle()).isEqualTo("Yogurt");
        assertThat(stored.getStatus()).isEqualTo(ListingStatus.EXPIRED);
    }

    @Test
    void updateListing_whenListingIsActiveButExpired_shouldNotUpdate() {
        // Arrange
        allowBranchManagement();
        UUID listingId = saveListingDirectly(PAST_EXPIRES_AT, ListingStatus.ACTIVE);

        // Act & Assert
        assertThatThrownBy(() -> listingService.updateListing(
                listingId, updateRequest("Yogurt 2", "4.00"), USER_ID))
                .isInstanceOf(ListingNotEditableException.class)
                .hasMessageContaining(listingId.toString());
        assertThat(listingState(listingId).getTitle()).isEqualTo("Yogurt");
    }

    @Test
    void updateListing_whenExpiresAtChanges_shouldPersistNewExpiresAtAndExpirationChangedOutboxEvent()
            throws Exception {
        // Arrange
        allowBranchManagement();
        UUID listingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        clearOutbox();
        Instant newExpiresAt = FIXED_NOW.plusSeconds(10_800);

        // Act
        listingService.updateListing(
                listingId, updateRequest("Yogurt 2", "4.00", newExpiresAt), USER_ID);

        // Assert
        Listing stored = listingState(listingId);
        assertThat(stored.getTitle()).isEqualTo("Yogurt 2");
        assertThat(stored.getExpiresAt()).isEqualTo(newExpiresAt);
        List<OutboxEvent> events = outboxEvents();
        assertThat(events).singleElement().satisfies(event -> {
            assertThat(event.getId()).isNotNull();
            assertThat(event.getAggregateType()).isEqualTo("listing");
            assertThat(event.getAggregateId()).isEqualTo(listingId);
            assertThat(event.getEventType()).isEqualTo(ListingEventType.LISTING_EXPIRATION_CHANGED.value());
            assertThat(event.getCreatedAt()).isNotNull();
        });
        JsonNode payload = events.getFirst().getPayload();
        assertThat(payload.size()).isEqualTo(2);
        assertThat(payload.get("listingId").asString()).isEqualTo(listingId.toString());
        assertThat(payload.get("expiresAt").isString()).isTrue();
        assertThat(objectMapper.treeToValue(payload, ListingExpirationChangedEvent.class))
                .isEqualTo(new ListingExpirationChangedEvent(listingId, newExpiresAt));
    }

    @Test
    void updateListing_whenOnlyOtherFieldsChangeWithSameExpiresAt_shouldNotPersistOutboxEvent() {
        // Arrange
        allowBranchManagement();
        UUID listingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        clearOutbox();

        // Act
        listingService.updateListing(
                listingId, updateRequest("Yogurt 2", "4.00", FUTURE_EXPIRES_AT), USER_ID);

        // Assert
        Listing stored = listingState(listingId);
        assertThat(stored.getTitle()).isEqualTo("Yogurt 2");
        assertThat(stored.getDiscountedPrice()).isEqualByComparingTo("4.00");
        assertThat(stored.getExpiresAt()).isEqualTo(FUTURE_EXPIRES_AT);
        assertThat(outboxEvents()).isEmpty();
    }

    @Test
    void updateListing_whenSameExpiresAtRequestRepeated_shouldNotPublishAnotherOutboxEvent() {
        // Arrange
        allowBranchManagement();
        UUID listingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        clearOutbox();
        Instant newExpiresAt = FIXED_NOW.plusSeconds(10_800);
        UpdateListingRequest request = updateRequest("Yogurt 2", "4.00", newExpiresAt);
        listingService.updateListing(listingId, request, USER_ID);

        // Act
        listingService.updateListing(listingId, request, USER_ID);

        // Assert
        assertThat(listingState(listingId).getExpiresAt()).isEqualTo(newExpiresAt);
        assertThat(outboxEvents()).singleElement()
                .extracting(OutboxEvent::getEventType)
                .isEqualTo(ListingEventType.LISTING_EXPIRATION_CHANGED.value());
    }

    @Test
    void updateListing_whenTransactionRollsBack_shouldNotPersistUpdateOrOutboxEvent() {
        // Arrange
        allowBranchManagement();
        UUID listingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        clearOutbox();
        Instant newExpiresAt = FIXED_NOW.plusSeconds(10_800);

        // Act & Assert
        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
            listingService.updateListing(
                    listingId, updateRequest("Yogurt 2", "4.00", newExpiresAt), USER_ID);
            throw new IllegalStateException("rollback");
        })).isInstanceOf(IllegalStateException.class);
        Listing stored = listingState(listingId);
        assertThat(stored.getTitle()).isEqualTo("Yogurt");
        assertThat(stored.getExpiresAt()).isEqualTo(FUTURE_EXPIRES_AT);
        assertThat(stored.getVersion()).isZero();
        assertThat(outboxEvents()).isEmpty();
    }

    @Test
    void updateListing_whenOutboxWriteFails_shouldNotPersistExpiresAtChange() {
        // Arrange
        allowBranchManagement();
        UUID listingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        clearOutbox();
        Instant newExpiresAt = FIXED_NOW.plusSeconds(10_800);
        jdbcTemplate.execute("""
                CREATE FUNCTION fail_outbox_insert() RETURNS trigger AS $$
                BEGIN
                    RAISE EXCEPTION 'outbox write failed';
                END;
                $$ LANGUAGE plpgsql
                """);
        jdbcTemplate.execute("""
                CREATE TRIGGER fail_outbox_insert_trigger
                BEFORE INSERT ON outbox
                FOR EACH ROW EXECUTE FUNCTION fail_outbox_insert()
                """);

        // Act & Assert
        try {
            assertThatThrownBy(() -> listingService.updateListing(
                    listingId, updateRequest("Yogurt 2", "4.00", newExpiresAt), USER_ID))
                    .isInstanceOf(DataAccessException.class);
        } finally {
            jdbcTemplate.execute("DROP TRIGGER IF EXISTS fail_outbox_insert_trigger ON outbox");
            jdbcTemplate.execute("DROP FUNCTION IF EXISTS fail_outbox_insert()");
        }
        Listing stored = listingState(listingId);
        assertThat(stored.getTitle()).isEqualTo("Yogurt");
        assertThat(stored.getExpiresAt()).isEqualTo(FUTURE_EXPIRES_AT);
        assertThat(outboxEvents()).isEmpty();
    }

    @Test
    void cancelListing_whenListingIsActive_shouldSetCancelledStatus() {
        // Arrange
        allowBranchManagement();
        UUID listingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();

        // Act
        listingService.cancelListing(listingId, USER_ID);

        // Assert
        assertThat(listingState(listingId).getStatus()).isEqualTo(ListingStatus.CANCELLED);
    }

    @Test
    void cancelListing_whenListingIsActive_shouldPersistListingCancelledOutboxEvent() throws Exception {
        // Arrange
        allowBranchManagement();
        UUID listingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        clearOutbox();

        // Act
        listingService.cancelListing(listingId, USER_ID);

        // Assert
        List<OutboxEvent> events = outboxEvents();
        assertThat(events).singleElement().satisfies(event -> {
            assertThat(event.getId()).isNotNull();
            assertThat(event.getAggregateType()).isEqualTo("listing");
            assertThat(event.getAggregateId()).isEqualTo(listingId);
            assertThat(event.getEventType()).isEqualTo(ListingEventType.LISTING_CANCELLED.value());
            assertThat(event.getCreatedAt()).isNotNull();
        });
        JsonNode payload = events.getFirst().getPayload();
        assertThat(payload.size()).isEqualTo(1);
        assertThat(payload.get("listingId").asString()).isEqualTo(listingId.toString());
        assertThat(objectMapper.treeToValue(payload, ListingCancelledEvent.class))
                .isEqualTo(new ListingCancelledEvent(listingId));
    }

    @Test
    void cancelListing_whenListingIsAlreadyCancelled_shouldNotPersistAnotherOutboxEvent() {
        // Arrange
        allowBranchManagement();
        UUID listingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        listingService.cancelListing(listingId, USER_ID);
        clearOutbox();

        // Act & Assert
        assertThatThrownBy(() -> listingService.cancelListing(listingId, USER_ID))
                .isInstanceOf(InvalidListingStatusTransitionException.class)
                .hasMessageContaining(listingId.toString());
        assertThat(outboxEvents()).isEmpty();
        assertThat(listingState(listingId).getStatus()).isEqualTo(ListingStatus.CANCELLED);
    }

    @Test
    void cancelListing_whenListingIsExpired_shouldNotPersistOutboxEvent() {
        // Arrange
        allowBranchManagement();
        UUID listingId = saveListingDirectly(FUTURE_EXPIRES_AT, ListingStatus.EXPIRED);

        // Act & Assert
        assertThatThrownBy(() -> listingService.cancelListing(listingId, USER_ID))
                .isInstanceOf(InvalidListingStatusTransitionException.class)
                .hasMessageContaining(listingId.toString());
        assertThat(outboxEvents()).isEmpty();
        assertThat(listingState(listingId).getStatus()).isEqualTo(ListingStatus.EXPIRED);
    }

    @Test
    void cancelListing_whenTransactionRollsBack_shouldNotPersistCancellationOrOutboxEvent() {
        // Arrange
        allowBranchManagement();
        UUID listingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        clearOutbox();

        // Act & Assert
        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
            listingService.cancelListing(listingId, USER_ID);
            throw new IllegalStateException("rollback");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(listingState(listingId).getStatus()).isEqualTo(ListingStatus.ACTIVE);
        assertThat(outboxEvents()).isEmpty();
    }

    @Test
    void cancelListing_whenBranchIsClosed_shouldCancelListing() {
        // Arrange
        allowBranchManagement();
        UUID listingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        setBranchStatus(BranchStatus.CLOSED);

        // Act
        listingService.cancelListing(listingId, USER_ID);

        // Assert
        assertThat(listingState(listingId).getStatus()).isEqualTo(ListingStatus.CANCELLED);
    }

    @Test
    void cancelListing_whenMerchantIsNotActive_shouldCancelListing() {
        // Arrange
        allowBranchManagement();
        UUID listingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        setMerchantStatus(MerchantStatus.SUSPENDED);

        // Act
        listingService.cancelListing(listingId, USER_ID);

        // Assert
        assertThat(listingState(listingId).getStatus()).isEqualTo(ListingStatus.CANCELLED);
    }

    @Test
    void cancelListing_whenListingIsActiveButExpired_shouldCancelListing() {
        // Arrange
        allowBranchManagement();
        UUID listingId = saveListingDirectly(PAST_EXPIRES_AT, ListingStatus.ACTIVE);

        // Act
        listingService.cancelListing(listingId, USER_ID);

        // Assert
        assertThat(listingState(listingId).getStatus()).isEqualTo(ListingStatus.CANCELLED);
    }

    @Test
    void cancelListing_whenAccessDenied_shouldNotCancel() {
        // Arrange
        allowBranchManagement();
        UUID listingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        clearOutbox();
        doReturn(false).when(merchantServiceClient).canManageBranch(branchId, USER_ID);

        // Act & Assert
        assertThatThrownBy(() -> listingService.cancelListing(listingId, USER_ID))
                .isInstanceOf(BranchAccessDeniedException.class);
        assertThat(listingState(listingId).getStatus()).isEqualTo(ListingStatus.ACTIVE);
        assertThat(outboxEvents()).isEmpty();
    }

    @Test
    void cancelListing_whenListingIsMissing_shouldThrowListingNotFoundException() {
        // Arrange
        UUID listingId = UUID.randomUUID();

        // Act & Assert
        assertThatThrownBy(() -> listingService.cancelListing(listingId, USER_ID))
                .isInstanceOf(ListingNotFoundException.class)
                .hasMessageContaining(listingId.toString());
        assertThat(outboxEvents()).isEmpty();
    }

    @Test
    void cancelListing_whenListingExpiresWhileCheckingAccess_shouldNotCancel() {
        // Arrange
        allowBranchManagement();
        UUID listingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        clearOutbox();
        doAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            jdbcTemplate.update(
                    "UPDATE listing SET status = 'EXPIRED', version = version + 1 WHERE id = ?", listingId);
            return true;
        }).when(merchantServiceClient).canManageBranch(branchId, USER_ID);

        // Act & Assert
        assertThatThrownBy(() -> listingService.cancelListing(listingId, USER_ID))
                .isInstanceOf(InvalidListingStatusTransitionException.class)
                .hasMessageContaining(listingId.toString());
        assertThat(listingState(listingId).getStatus()).isEqualTo(ListingStatus.EXPIRED);
        assertThat(outboxEvents()).isEmpty();
    }

    @Test
    void expireOutdatedListings_whenExpiresAtPassed_shouldExpireOnlyOutdatedActiveListings() {
        // Arrange
        UUID futureListingId = saveListingDirectly(FUTURE_EXPIRES_AT, ListingStatus.ACTIVE);
        UUID outdatedListingId = saveListingDirectly(PAST_EXPIRES_AT, ListingStatus.ACTIVE);
        UUID boundaryListingId = saveListingDirectly(FIXED_NOW, ListingStatus.ACTIVE);
        UUID cancelledListingId = saveListingDirectly(PAST_EXPIRES_AT, ListingStatus.CANCELLED);
        UUID expiredListingId = saveListingDirectly(PAST_EXPIRES_AT, ListingStatus.EXPIRED);
        Listing outdatedBefore = listingState(outdatedListingId);
        Listing boundaryBefore = listingState(boundaryListingId);
        Listing cancelledBefore = listingState(cancelledListingId);
        Listing expiredBefore = listingState(expiredListingId);

        // Act
        int expiredCount = listingService.expireOutdatedListings();

        // Assert
        assertThat(expiredCount).isEqualTo(2);
        Listing outdatedAfter = listingState(outdatedListingId);
        assertThat(outdatedAfter.getStatus()).isEqualTo(ListingStatus.EXPIRED);
        assertThat(outdatedAfter.getVersion()).isEqualTo(outdatedBefore.getVersion() + 1);
        Listing boundaryAfter = listingState(boundaryListingId);
        assertThat(boundaryAfter.getStatus()).isEqualTo(ListingStatus.EXPIRED);
        assertThat(boundaryAfter.getVersion()).isEqualTo(boundaryBefore.getVersion() + 1);
        assertThat(listingState(futureListingId).getStatus()).isEqualTo(ListingStatus.ACTIVE);
        assertThat(listingState(cancelledListingId).getStatus()).isEqualTo(ListingStatus.CANCELLED);
        assertThat(listingState(cancelledListingId).getVersion()).isEqualTo(cancelledBefore.getVersion());
        assertThat(listingState(expiredListingId).getStatus()).isEqualTo(ListingStatus.EXPIRED);
        assertThat(listingState(expiredListingId).getVersion()).isEqualTo(expiredBefore.getVersion());
    }

    @Test
    void getActiveListingsByBranch_whenBranchHasMixedStatuses_shouldReturnOnlyActiveNewestFirst() {
        // Arrange
        allowBranchManagement();
        UUID olderListingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        UUID newerListingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        UUID cancelledListingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        listingService.cancelListing(cancelledListingId, USER_ID);
        // создания попадают в одну миллисекунду — раздвигаем для детерминированного порядка
        jdbcTemplate.update(
                "UPDATE listing SET created_at = created_at - INTERVAL '1 hour' WHERE id = ?",
                olderListingId);

        // Act
        List<ListingSummaryResponse> listings = listingService.getActiveListingsByBranch(branchId);

        // Assert
        assertThat(listings)
                .extracting(ListingSummaryResponse::id)
                .containsExactly(newerListingId, olderListingId);
        assertThat(listings).allMatch(listing -> listing.discountPercent() == 50);
        assertThat(listings).allMatch(listing -> listing.availableQuantity().equals(10));
        assertThat(listings).allMatch(listing -> listing.expiresAt() != null);
    }

    @Test
    void getActiveListingsByBranch_whenListingsHaveSameCreatedAt_shouldOrderByIdAscending() {
        // Arrange
        UUID lowId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID highId = UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff");
        UUID originalLowId = saveListingDirectly(FUTURE_EXPIRES_AT, ListingStatus.ACTIVE);
        UUID originalHighId = saveListingDirectly(FUTURE_EXPIRES_AT, ListingStatus.ACTIVE);
        jdbcTemplate.update("UPDATE listing SET id = ? WHERE id = ?", lowId, originalLowId);
        jdbcTemplate.update("UPDATE listing SET id = ? WHERE id = ?", highId, originalHighId);
        jdbcTemplate.update(
                "UPDATE listing SET created_at = TIMESTAMPTZ '2030-01-01 00:00:00+00' WHERE branch_id = ?",
                branchId);

        // Act
        List<ListingSummaryResponse> listings = listingService.getActiveListingsByBranch(branchId);

        // Assert
        assertThat(listings)
                .extracting(ListingSummaryResponse::id)
                .containsExactly(lowId, highId);
    }

    @ParameterizedTest
    @EnumSource(value = BranchStatus.class, names = {"CLOSED", "TEMPORARILY_CLOSED"})
    void getActiveListingsByBranch_whenBranchIsNotOpen_shouldReturnEmptyList(BranchStatus status) {
        // Arrange
        allowBranchManagement();
        listingService.createListing(branchId, listingRequest(), USER_ID);
        setBranchStatus(status);

        // Act
        List<ListingSummaryResponse> listings = listingService.getActiveListingsByBranch(branchId);

        // Assert
        assertThat(listings).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = MerchantStatus.class, names = {"SUSPENDED", "CLOSED"})
    void getActiveListingsByBranch_whenMerchantIsNotActive_shouldReturnEmptyList(MerchantStatus status) {
        // Arrange
        allowBranchManagement();
        listingService.createListing(branchId, listingRequest(), USER_ID);
        setMerchantStatus(status);

        // Act
        List<ListingSummaryResponse> listings = listingService.getActiveListingsByBranch(branchId);

        // Assert
        assertThat(listings).isEmpty();
    }

    @Test
    void getActiveListingsByBranch_whenListingIsExpiredButStillActive_shouldNotReturnIt() {
        // Arrange
        allowBranchManagement();
        UUID futureListingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        UUID outdatedListingId = saveListingDirectly(PAST_EXPIRES_AT, ListingStatus.ACTIVE);

        // Act
        List<ListingSummaryResponse> listings = listingService.getActiveListingsByBranch(branchId);

        // Assert
        assertThat(listings)
                .extracting(ListingSummaryResponse::id)
                .containsExactly(futureListingId)
                .doesNotContain(outdatedListingId);
    }

    @Test
    void getActiveListingsByBranch_whenDiscountIsFractional_shouldReturnFloorPercent() {
        // Arrange
        saveListingDirectly(FUTURE_EXPIRES_AT, ListingStatus.ACTIVE, "3.00", "1.00");

        // Act
        List<ListingSummaryResponse> listings = listingService.getActiveListingsByBranch(branchId);

        // Assert
        assertThat(listings).singleElement()
                .extracting(ListingSummaryResponse::discountPercent)
                .isEqualTo(66);
    }

    @Test
    void getActiveListingsByBranch_whenBranchIsMissing_shouldThrowBranchNotFoundException() {
        // Arrange
        UUID missingBranchId = UUID.randomUUID();

        // Act & Assert
        assertThatThrownBy(() -> listingService.getActiveListingsByBranch(missingBranchId))
                .isInstanceOf(BranchNotFoundException.class)
                .hasMessageContaining(missingBranchId.toString());
    }

    @Test
    void getActiveListingsByBranch_whenBranchHasNoListings_shouldReturnEmptyList() {
        // Act
        List<ListingSummaryResponse> listings = listingService.getActiveListingsByBranch(branchId);

        // Assert
        assertThat(listings).isEmpty();
    }

    @Test
    void getListingById_whenListingHasDescription_shouldReturnDetailsWithCurrentAvailableQuantity() {
        // Arrange
        allowBranchManagement();
        CreateListingRequest request = listingRequest();
        ListingResponse created = listingService.createListing(branchId, request, USER_ID);
        transactionTemplate.executeWithoutResult(tx ->
                jdbcTemplate.update("UPDATE listing SET available_quantity = 4 WHERE id = ?", created.id()));

        // Act
        ListingDetailsResponse details = listingService.getListingById(created.id());

        // Assert
        assertThat(details.id()).isEqualTo(created.id());
        assertThat(details.branchId()).isEqualTo(branchId);
        assertThat(details.title()).isEqualTo("Yogurt");
        assertThat(details.description()).isEqualTo("Natural yogurt near expiry");
        assertThat(details.originalPrice()).isEqualByComparingTo("10.00");
        assertThat(details.discountedPrice()).isEqualByComparingTo("5.00");
        assertThat(details.discountPercent()).isEqualTo(50);
        assertThat(details.availableQuantity()).isEqualTo(4);
        assertThat(details.expiresAt()).isCloseTo(request.expiresAt(), within(1, ChronoUnit.MICROS));
        assertThat(details.status()).isEqualTo(ListingStatus.ACTIVE);
    }

    @Test
    void getListingById_whenListingIsCancelled_shouldReturnDetailsWithCancelledStatus() {
        // Arrange
        allowBranchManagement();
        UUID listingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        listingService.cancelListing(listingId, USER_ID);

        // Act
        ListingDetailsResponse details = listingService.getListingById(listingId);

        // Assert
        assertThat(details.id()).isEqualTo(listingId);
        assertThat(details.status()).isEqualTo(ListingStatus.CANCELLED);
    }

    @Test
    void getListingById_whenListingIsExpired_shouldReturnDetailsWithExpiredStatus() {
        // Arrange
        UUID listingId = saveListingDirectly(PAST_EXPIRES_AT, ListingStatus.EXPIRED);

        // Act
        ListingDetailsResponse details = listingService.getListingById(listingId);

        // Assert
        assertThat(details.id()).isEqualTo(listingId);
        assertThat(details.status()).isEqualTo(ListingStatus.EXPIRED);
    }

    @Test
    void getListingById_whenListingIsActiveButOutdated_shouldReturnDetails() {
        // Arrange
        UUID listingId = saveListingDirectly(PAST_EXPIRES_AT, ListingStatus.ACTIVE);

        // Act
        ListingDetailsResponse details = listingService.getListingById(listingId);

        // Assert
        assertThat(details.id()).isEqualTo(listingId);
        assertThat(details.status()).isEqualTo(ListingStatus.ACTIVE);
        assertThat(details.expiresAt()).isEqualTo(PAST_EXPIRES_AT);
    }

    @Test
    void getListingById_whenListingIsMissing_shouldThrowListingNotFoundException() {
        // Arrange
        UUID listingId = UUID.randomUUID();

        // Act & Assert
        assertThatThrownBy(() -> listingService.getListingById(listingId))
                .isInstanceOf(ListingNotFoundException.class)
                .hasMessageContaining(listingId.toString());
    }

    @Test
    void getListingsByBranchForManagement_whenStatusFilterProvided_shouldReturnOnlyMatchingListings() {
        // Arrange
        allowBranchManagement();
        listingService.createListing(branchId, listingRequest(), USER_ID);
        UUID cancelledListingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        listingService.cancelListing(cancelledListingId, USER_ID);
        ListingFilter filter = new ListingFilter();
        filter.setStatus(ListingStatus.CANCELLED);

        // Act
        PageResponse<ListingResponse> response = listingService.getListingsByBranchForManagement(
                branchId, filter, PageRequest.of(0, 10), USER_ID);

        // Assert
        assertThat(response.content())
                .extracting(ListingResponse::id)
                .containsExactly(cancelledListingId);
        assertThat(response.totalElements()).isEqualTo(1);
    }

    @Test
    void getListingsByBranchForManagement_whenFilterIsEmpty_shouldReturnAllStatusesPaginated() {
        // Arrange
        allowBranchManagement();
        UUID firstListingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        UUID secondListingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        UUID cancelledListingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        listingService.cancelListing(cancelledListingId, USER_ID);

        // Act
        PageResponse<ListingResponse> firstPage = listingService.getListingsByBranchForManagement(
                branchId, new ListingFilter(), PageRequest.of(0, 2), USER_ID);
        PageResponse<ListingResponse> secondPage = listingService.getListingsByBranchForManagement(
                branchId, new ListingFilter(), PageRequest.of(1, 2), USER_ID);

        // Assert
        assertThat(firstPage.content()).hasSize(2);
        assertThat(firstPage.page()).isZero();
        assertThat(firstPage.size()).isEqualTo(2);
        assertThat(firstPage.totalElements()).isEqualTo(3);
        assertThat(firstPage.totalPages()).isEqualTo(2);
        assertThat(secondPage.content()).hasSize(1);
        assertThat(secondPage.page()).isEqualTo(1);
        assertThat(secondPage.totalElements()).isEqualTo(3);
        List<UUID> returnedIds = java.util.stream.Stream.concat(
                        firstPage.content().stream(), secondPage.content().stream())
                .map(ListingResponse::id)
                .toList();
        assertThat(returnedIds)
                .doesNotContainNull()
                .doesNotHaveDuplicates()
                .containsExactlyInAnyOrder(firstListingId, secondListingId, cancelledListingId);
    }

    @Test
    void getListingsByBranchForManagement_whenListingsHaveSameCreatedAt_shouldPaginateWithoutDuplicatesAndGaps() {
        // Arrange
        allowBranchManagement();
        UUID firstId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        UUID secondId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        UUID thirdId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
        UUID lowId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID middleId = UUID.fromString("00000000-0000-0000-0000-000000000002");
        UUID highId = UUID.fromString("00000000-0000-0000-0000-000000000003");
        // выставляем id в порядке, обратном порядку вставки, чтобы отличить heap-порядок от id ASC
        jdbcTemplate.update("UPDATE listing SET id = ? WHERE id = ?", highId, firstId);
        jdbcTemplate.update("UPDATE listing SET id = ? WHERE id = ?", middleId, secondId);
        jdbcTemplate.update("UPDATE listing SET id = ? WHERE id = ?", lowId, thirdId);
        jdbcTemplate.update(
                "UPDATE listing SET created_at = TIMESTAMPTZ '2030-01-01 00:00:00+00' WHERE branch_id = ?",
                branchId);
        Sort defaultSort = Sort.by(Sort.Direction.DESC, Listing_.CREATED_AT);

        // Act
        PageResponse<ListingResponse> firstPage = listingService.getListingsByBranchForManagement(
                branchId, new ListingFilter(), PageRequest.of(0, 2, defaultSort), USER_ID);
        PageResponse<ListingResponse> secondPage = listingService.getListingsByBranchForManagement(
                branchId, new ListingFilter(), PageRequest.of(1, 2, defaultSort), USER_ID);

        // Assert
        assertThat(firstPage.content())
                .extracting(ListingResponse::id)
                .containsExactly(lowId, middleId);
        assertThat(secondPage.content())
                .extracting(ListingResponse::id)
                .containsExactly(highId);
    }

    @Test
    void getListingsByBranchForManagement_whenAccessDenied_shouldThrowBranchAccessDeniedException() {
        // Arrange
        doReturn(false).when(merchantServiceClient).canManageBranch(branchId, USER_ID);

        // Act & Assert
        assertThatThrownBy(() -> listingService.getListingsByBranchForManagement(
                branchId, new ListingFilter(), PageRequest.of(0, 10), USER_ID))
                .isInstanceOf(BranchAccessDeniedException.class);
    }

    @Test
    void getListingsByBranchForManagement_whenBranchIsMissing_shouldThrowBranchNotFoundException() {
        // Arrange
        allowBranchManagement();
        UUID missingBranchId = UUID.randomUUID();

        // Act & Assert
        assertThatThrownBy(() -> listingService.getListingsByBranchForManagement(
                missingBranchId, new ListingFilter(), PageRequest.of(0, 10), USER_ID))
                .isInstanceOf(BranchNotFoundException.class)
                .hasMessageContaining(missingBranchId.toString());
    }

    @Test
    void getListingsByBranchForManagement_whenCheckingAccess_shouldNotHaveActiveTransaction() {
        // Arrange
        doAnswer(invocation -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return true;
        }).when(merchantServiceClient).canManageBranch(branchId, USER_ID);

        // Act
        PageResponse<ListingResponse> response = listingService.getListingsByBranchForManagement(
                branchId, new ListingFilter(), PageRequest.of(0, 10), USER_ID);

        // Assert
        assertThat(response.content()).isEmpty();
    }

    private void allowBranchManagement() {
        doReturn(true).when(merchantServiceClient).canManageBranch(any(UUID.class), any(UUID.class));
    }

    private void setBranchStatus(BranchStatus status) {
        branchService.upsert(branchEvent(status));
    }

    private void setMerchantStatus(MerchantStatus status) {
        merchantService.upsert(new MerchantUpsertedEvent(merchantId, MERCHANT_NAME, status));
    }

    private BranchUpsertedEvent branchEvent(BranchStatus status) {
        return new BranchUpsertedEvent(
                branchId,
                merchantId,
                BRANCH_ADDRESS,
                LATITUDE,
                LONGITUDE,
                TASHKENT_TIMEZONE,
                true,
                null,
                status);
    }

    private CreateListingRequest listingRequest() {
        return new CreateListingRequest(
                "Yogurt",
                "Natural yogurt near expiry",
                new BigDecimal("10.00"),
                new BigDecimal("5.00"),
                10,
                FUTURE_EXPIRES_AT);
    }

    private UpdateListingRequest updateRequest(String title, String discountedPrice) {
        return updateRequest(title, discountedPrice, FIXED_NOW.plusSeconds(7_200));
    }

    private UpdateListingRequest updateRequest(String title, String discountedPrice, Instant expiresAt) {
        return new UpdateListingRequest(
                title,
                "Natural yogurt near expiry",
                new BigDecimal("10.00"),
                new BigDecimal(discountedPrice),
                expiresAt);
    }

    private UUID saveListingDirectly(Instant expiresAt, ListingStatus status) {
        return saveListingDirectly(expiresAt, status, "10.00", "5.00");
    }

    private UUID saveListingDirectly(
            Instant expiresAt, ListingStatus status, String originalPrice, String discountedPrice) {
        return Objects.requireNonNull(transactionTemplate.execute(tx -> {
            Listing listing = new Listing();
            listing.setBranchId(branchId);
            listing.setTitle("Yogurt");
            listing.setDescription("Natural yogurt near expiry");
            listing.setOriginalPrice(new BigDecimal(originalPrice));
            listing.setDiscountedPrice(new BigDecimal(discountedPrice));
            listing.setInitialQuantity(10);
            listing.setAvailableQuantity(10);
            listing.setExpiresAt(expiresAt);
            listing.setStatus(status);
            return listingRepository.saveAndFlush(listing).getId();
        }));
    }

    private Listing listingState(UUID listingId) {
        return Objects.requireNonNull(transactionTemplate.execute(tx ->
                listingRepository.findById(listingId).orElseThrow()));
    }

    private List<Listing> allListings() {
        return Objects.requireNonNull(transactionTemplate.execute(tx -> listingRepository.findAll()));
    }

    private List<OutboxEvent> outboxEvents() {
        return Objects.requireNonNull(transactionTemplate.execute(tx -> outboxEventRepository.findAll()));
    }

    private void clearOutbox() {
        transactionTemplate.executeWithoutResult(tx -> outboxEventRepository.deleteAll());
    }

    private void cleanDatabase() {
        transactionTemplate.executeWithoutResult(tx -> {
            outboxEventRepository.deleteAll();
            listingRepository.deleteAll();
            branchRepository.deleteAll();
            merchantRepository.deleteAll();
        });
    }
}
