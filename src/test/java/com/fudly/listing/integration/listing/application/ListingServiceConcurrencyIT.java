package com.fudly.listing.integration.listing.application;

import com.fudly.common.listing.ListingEventType;
import com.fudly.common.merchant.BranchStatus;
import com.fudly.common.merchant.BranchUpsertedEvent;
import com.fudly.common.merchant.MerchantStatus;
import com.fudly.common.merchant.MerchantUpsertedEvent;
import com.fudly.listing.branch.application.BranchService;
import com.fudly.listing.branch.domain.repository.BranchRepository;
import com.fudly.listing.integration.IntegrationTestBase;
import com.fudly.listing.listing.application.ListingService;
import com.fudly.listing.listing.application.dto.CreateListingRequest;
import com.fudly.listing.listing.application.dto.ListingResponse;
import com.fudly.listing.listing.application.dto.UpdateListingRequest;
import com.fudly.listing.listing.domain.model.Listing;
import com.fudly.listing.listing.domain.model.ListingStatus;
import com.fudly.listing.listing.domain.repository.ListingRepository;
import com.fudly.listing.merchant.application.MerchantService;
import com.fudly.listing.merchant.domain.repository.MerchantRepository;
import com.fudly.listing.shared.outbox.OutboxEvent;
import com.fudly.listing.shared.outbox.OutboxEventRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;

class ListingServiceConcurrencyIT extends IntegrationTestBase {
    private static final Instant FIXED_NOW = Instant.parse("2026-12-16T10:00:00Z");
    private static final Instant FUTURE_EXPIRES_AT = FIXED_NOW.plusSeconds(3_600);
    private static final UUID USER_ID = UUID.randomUUID();
    private static final long LOCK_WAIT_TIMEOUT_MILLIS = 750;
    private static final long OPERATION_TIMEOUT_SECONDS = 10;
    private static final int PARALLEL_CALLS = 4;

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
    private OutboxEventRepository outboxEventRepository;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private UUID merchantId;
    private UUID branchId;
    private UUID listingId;
    private TransactionTemplate transactionTemplate;
    private ExecutorService executor;
    private CountDownLatch releaseLock;
    private AtomicReference<Throwable> blockerFailure;
    private Thread blocker;

    @BeforeEach
    void setUp() {
        transactionTemplate = new TransactionTemplate(transactionManager);
        executor = Executors.newFixedThreadPool(PARALLEL_CALLS);
        releaseLock = new CountDownLatch(1);
        blockerFailure = new AtomicReference<>();
        blocker = null;
        doReturn(FIXED_NOW).when(clock).instant();
        doReturn(true).when(merchantServiceClient).canManageBranch(any(UUID.class), any(UUID.class));
        cleanDatabase();
        merchantId = UUID.randomUUID();
        branchId = UUID.randomUUID();
        transactionTemplate.executeWithoutResult(tx -> {
            merchantService.upsert(new MerchantUpsertedEvent(merchantId, "Starbucks", MerchantStatus.ACTIVE));
            branchService.upsert(branchEvent(BranchStatus.OPEN));
        });
        listingId = listingService.createListing(branchId, listingRequest(), USER_ID).id();
    }

    @AfterEach
    void tearDown() throws InterruptedException {
        releaseLock.countDown();
        if (blocker != null) {
            blocker.join(TimeUnit.SECONDS.toMillis(5));
        }
        executor.shutdown();
        if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
            executor.shutdownNow();
        }
        cleanDatabase();
    }

    @Test
    @Timeout(20)
    void updateListing_whenAnotherUpdateCommittedUnderLock_shouldFailOptimistically() throws Exception {
        // Arrange
        Listing initial = listingState(listingId);
        startLockBlocker(() -> jdbcTemplate.update(
                "UPDATE listing SET title = ?, version = version + 1 WHERE id = ?",
                "Winner",
                listingId));

        // Act
        Future<ListingResponse> update = executor.submit(() ->
                listingService.updateListing(listingId, updateRequest("Yogurt 2"), USER_ID));

        // Assert
        assertWaitingForLock(update);
        releaseBlocker();

        ExecutionException failure = assertThrows(
                ExecutionException.class,
                () -> update.get(OPERATION_TIMEOUT_SECONDS, TimeUnit.SECONDS));
        assertThat(failure.getCause()).isInstanceOf(OptimisticLockingFailureException.class);
        Listing stored = listingState(listingId);
        assertThat(stored.getTitle()).isEqualTo("Winner");
        assertThat(stored.getVersion()).isEqualTo(initial.getVersion() + 1);
        assertThat(cancelledEvents()).isEmpty();
    }

    @Test
    @Timeout(20)
    void updateListing_whenTwoUpdatesRunConcurrently_shouldApplyExactlyOneUpdate() throws Exception {
        // Arrange
        Listing initial = listingState(listingId);
        startLockBlocker(() -> {
        });
        CountDownLatch started = new CountDownLatch(2);

        // Act
        Future<ListingResponse> first = executor.submit(() -> {
            started.countDown();
            return listingService.updateListing(listingId, updateRequest("Yogurt 2"), USER_ID);
        });
        Future<ListingResponse> second = executor.submit(() -> {
            started.countDown();
            return listingService.updateListing(listingId, updateRequest("Yogurt 3"), USER_ID);
        });

        // Assert
        assertTrue(awaitLatch(started), "both updates must start");
        assertWaitingForLock(first);
        assertWaitingForLock(second);
        releaseBlocker();

        List<Outcome<ListingResponse>> outcomes = List.of(awaitOutcome(first), awaitOutcome(second));
        assertThat(outcomes.stream().filter(outcome -> outcome.failure() == null).count()).isEqualTo(1);
        Outcome<ListingResponse> failed = outcomes.stream()
                .filter(outcome -> outcome.failure() != null)
                .findFirst()
                .orElseThrow();
        assertThat(failed.failure()).isInstanceOf(OptimisticLockingFailureException.class);
        ListingResponse winner = outcomes.stream()
                .filter(outcome -> outcome.failure() == null)
                .findFirst()
                .orElseThrow()
                .value();
        Listing stored = listingState(listingId);
        assertThat(stored.getVersion()).isEqualTo(initial.getVersion() + 1);
        assertThat(stored.getTitle()).isEqualTo(winner.title());
        assertThat(stored.getTitle()).isIn("Yogurt 2", "Yogurt 3");
        assertThat(cancelledEvents()).isEmpty();
    }

    @Test
    @Timeout(20)
    void cancelListing_whenTwoCancelsRunConcurrently_shouldCancelOnceAndPublishSingleEvent()
            throws Exception {
        // Arrange
        Listing initial = listingState(listingId);
        startLockBlocker(() -> {
        });
        CountDownLatch started = new CountDownLatch(2);

        // Act
        Future<ListingResponse> first = executor.submit(() -> {
            started.countDown();
            return listingService.cancelListing(listingId, USER_ID);
        });
        Future<ListingResponse> second = executor.submit(() -> {
            started.countDown();
            return listingService.cancelListing(listingId, USER_ID);
        });

        // Assert
        assertTrue(awaitLatch(started), "both cancels must start");
        assertWaitingForLock(first);
        assertWaitingForLock(second);
        releaseBlocker();

        List<Outcome<ListingResponse>> outcomes = List.of(awaitOutcome(first), awaitOutcome(second));
        assertThat(outcomes.stream().filter(outcome -> outcome.failure() == null).count()).isEqualTo(1);
        Outcome<ListingResponse> failed = outcomes.stream()
                .filter(outcome -> outcome.failure() != null)
                .findFirst()
                .orElseThrow();
        assertThat(failed.failure()).isInstanceOf(OptimisticLockingFailureException.class);
        Listing stored = listingState(listingId);
        assertThat(stored.getStatus()).isEqualTo(ListingStatus.CANCELLED);
        assertThat(stored.getVersion()).isEqualTo(initial.getVersion() + 1);
        assertThat(cancelledEvents()).hasSize(1);
    }

    @Test
    @Timeout(20)
    void updateListingAndCancelListing_whenRunConcurrently_shouldApplyExactlyOneChange()
            throws Exception {
        // Arrange
        Listing initial = listingState(listingId);
        startLockBlocker(() -> {
        });
        CountDownLatch started = new CountDownLatch(2);

        // Act
        Future<ListingResponse> update = executor.submit(() -> {
            started.countDown();
            return listingService.updateListing(listingId, updateRequest("Yogurt 2"), USER_ID);
        });
        Future<ListingResponse> cancel = executor.submit(() -> {
            started.countDown();
            return listingService.cancelListing(listingId, USER_ID);
        });

        // Assert
        assertTrue(awaitLatch(started), "both operations must start");
        assertWaitingForLock(update);
        assertWaitingForLock(cancel);
        releaseBlocker();

        List<Outcome<ListingResponse>> outcomes = List.of(awaitOutcome(update), awaitOutcome(cancel));
        assertThat(outcomes.stream().filter(outcome -> outcome.failure() == null).count()).isEqualTo(1);
        Outcome<ListingResponse> failed = outcomes.stream()
                .filter(outcome -> outcome.failure() != null)
                .findFirst()
                .orElseThrow();
        assertThat(failed.failure()).isInstanceOf(OptimisticLockingFailureException.class);
        ListingResponse winner = outcomes.stream()
                .filter(outcome -> outcome.failure() == null)
                .findFirst()
                .orElseThrow()
                .value();
        Listing stored = listingState(listingId);
        assertThat(stored.getVersion()).isEqualTo(initial.getVersion() + 1);
        if (winner.status() == ListingStatus.CANCELLED) {
            assertThat(stored.getStatus()).isEqualTo(ListingStatus.CANCELLED);
            assertThat(stored.getTitle()).isEqualTo("Yogurt");
            assertThat(cancelledEvents()).hasSize(1);
        } else {
            assertThat(winner.status()).isEqualTo(ListingStatus.ACTIVE);
            assertThat(stored.getStatus()).isEqualTo(ListingStatus.ACTIVE);
            assertThat(stored.getTitle()).isEqualTo("Yogurt 2");
            assertThat(cancelledEvents()).isEmpty();
        }
    }

    private void startLockBlocker(Runnable workUnderLock) {
        CountDownLatch lockHeld = new CountDownLatch(1);
        blocker = new Thread(() -> {
            try {
                transactionTemplate.executeWithoutResult(tx -> {
                    jdbcTemplate.queryForObject(
                            "SELECT id FROM listing WHERE id = ? FOR UPDATE",
                            UUID.class,
                            listingId);
                    workUnderLock.run();
                    lockHeld.countDown();
                    awaitLatch(releaseLock);
                });
            } catch (Throwable throwable) {
                blockerFailure.set(throwable);
                lockHeld.countDown();
            }
        }, "listing-lock-blocker");
        blocker.start();

        assertTrue(awaitLatch(lockHeld), "blocker must hold the listing row lock");
    }

    private void releaseBlocker() throws InterruptedException {
        releaseLock.countDown();
        blocker.join(TimeUnit.SECONDS.toMillis(5));
        assertNull(blockerFailure.get(), () -> "blocking transaction failed: " + blockerFailure.get());
    }

    private void assertWaitingForLock(Future<?> future) {
        assertThrows(
                TimeoutException.class,
                () -> future.get(LOCK_WAIT_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS),
                "operation must wait for the listing row lock");
    }

    private <T> Outcome<T> awaitOutcome(Future<T> future) throws Exception {
        try {
            return new Outcome<>(future.get(OPERATION_TIMEOUT_SECONDS, TimeUnit.SECONDS), null);
        } catch (ExecutionException exception) {
            return new Outcome<>(null, exception.getCause());
        }
    }

    private boolean awaitLatch(CountDownLatch latch) {
        try {
            return latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(exception);
        }
    }

    private BranchUpsertedEvent branchEvent(BranchStatus status) {
        return new BranchUpsertedEvent(
                branchId,
                merchantId,
                "123 Main Street",
                41.311,
                69.24,
                "Asia/Tashkent",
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

    private UpdateListingRequest updateRequest(String title) {
        return new UpdateListingRequest(
                title,
                "Natural yogurt near expiry",
                new BigDecimal("10.00"),
                new BigDecimal("4.00"),
                FIXED_NOW.plusSeconds(7_200));
    }

    private Listing listingState(UUID id) {
        return Objects.requireNonNull(transactionTemplate.execute(tx ->
                listingRepository.findById(id).orElseThrow()));
    }

    private List<OutboxEvent> cancelledEvents() {
        return Objects.requireNonNull(transactionTemplate.execute(tx ->
                outboxEventRepository.findAll())).stream()
                .filter(event -> ListingEventType.LISTING_CANCELLED.value().equals(event.getEventType()))
                .toList();
    }

    private void cleanDatabase() {
        transactionTemplate.executeWithoutResult(tx -> {
            outboxEventRepository.deleteAll();
            listingRepository.deleteAll();
            branchRepository.deleteAll();
            merchantRepository.deleteAll();
        });
    }

    private record Outcome<T>(T value, Throwable failure) {
    }
}
