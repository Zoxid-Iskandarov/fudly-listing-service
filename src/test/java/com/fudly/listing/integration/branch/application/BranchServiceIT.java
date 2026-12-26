package com.fudly.listing.integration.branch.application;

import com.fudly.common.merchant.BranchUpsertedEvent;
import com.fudly.common.merchant.OpeningHoursPayload;
import com.fudly.listing.branch.application.BranchService;
import com.fudly.listing.branch.application.dto.BranchDetailsQuery;
import com.fudly.listing.branch.application.dto.BranchDetailsResponse;
import com.fudly.listing.branch.application.dto.NearbyBranchResponse;
import com.fudly.listing.branch.application.dto.NearbyBranchesQuery;
import com.fudly.listing.branch.domain.exception.BranchNotFoundException;
import com.fudly.listing.branch.domain.model.Branch;
import com.fudly.listing.branch.domain.model.BranchStatus;
import com.fudly.listing.branch.domain.model.OpeningHours;
import com.fudly.listing.branch.domain.repository.BranchRepository;
import com.fudly.listing.integration.IntegrationTestBase;
import com.fudly.listing.listing.domain.model.Listing;
import com.fudly.listing.listing.domain.model.ListingStatus;
import com.fudly.listing.listing.domain.repository.ListingRepository;
import com.fudly.listing.merchant.domain.model.Merchant;
import com.fudly.listing.merchant.domain.model.MerchantStatus;
import com.fudly.listing.merchant.domain.repository.MerchantRepository;
import com.fudly.listing.shared.dto.PageResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.Point;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.doReturn;

class BranchServiceIT extends IntegrationTestBase {
    private static final Instant FIXED_NOW = Instant.parse("2026-12-16T10:00:00Z");
    private static final Instant FUTURE_EXPIRES_AT = FIXED_NOW.plusSeconds(3_600);
    private static final Instant PAST_EXPIRES_AT = FIXED_NOW.minusSeconds(60);
    private static final double LATITUDE = 41.311;
    private static final double LONGITUDE = 69.24;
    private static final String TASHKENT_TIMEZONE = "Asia/Tashkent";
    private static final String NEW_YORK_TIMEZONE = "America/New_York";
    private static final String MERCHANT_NAME = "Starbucks";
    private static final String BRANCH_ADDRESS = "123 Main Street";

    @Autowired
    private BranchService branchService;
    @Autowired
    private BranchRepository branchRepository;
    @Autowired
    private MerchantRepository merchantRepository;
    @Autowired
    private ListingRepository listingRepository;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private GeometryFactory geometryFactory;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private TransactionTemplate transactionTemplate;

    @BeforeEach
    void setUp() {
        transactionTemplate = new TransactionTemplate(transactionManager);
        doReturn(FIXED_NOW).when(clock).instant();
        cleanDatabase();
    }

    @AfterEach
    void tearDown() {
        cleanDatabase();
    }

    @Test
    void upsert_whenBranchIsNew_shouldPersistBranchWithGeographyPointAndSchedule() {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        UUID branchId = UUID.randomUUID();
        OpeningHoursPayload mondayHours = new OpeningHoursPayload(
                DayOfWeek.MONDAY, LocalTime.of(8, 0), LocalTime.of(18, 0));
        BranchUpsertedEvent event = branchEvent(
                branchId,
                merchant,
                "123 Main Street",
                LATITUDE,
                LONGITUDE,
                TASHKENT_TIMEZONE,
                false,
                List.of(mondayHours),
                BranchStatus.OPEN);

        // Act
        branchService.upsert(event);

        // Assert
        Branch stored = branchWithMerchant(branchId);
        assertThat(stored.getMerchant().getId()).isEqualTo(merchant.getId());
        assertThat(stored.getAddress()).isEqualTo("123 Main Street");
        assertThat(stored.getTimezone()).isEqualTo(TASHKENT_TIMEZONE);
        assertThat(stored.isOpen24x7()).isFalse();
        assertThat(stored.getStatus()).isEqualTo(BranchStatus.OPEN);
        assertThat(stored.getOpeningHours()).containsExactly(
                new OpeningHours(DayOfWeek.MONDAY, LocalTime.of(8, 0), LocalTime.of(18, 0)));
        Point location = stored.getLocation();
        assertThat((Object) location).isNotNull();
        assertThat(location.getSRID()).isEqualTo(4326);
        assertThat(location.getY()).isCloseTo(LATITUDE, within(1e-6));
        assertThat(location.getX()).isCloseTo(LONGITUDE, within(1e-6));

        GeographyRow geography = jdbcTemplate.queryForObject("""
                        SELECT ST_SRID(location::geometry) AS srid,
                               ST_X(location::geometry) AS x,
                               ST_Y(location::geometry) AS y,
                               ST_Distance(location, ST_GeogFromText('SRID=4326;POINT(69.24 41.311)')) AS distance
                        FROM branch
                        WHERE id = ?
                        """,
                (resultSet, rowNum) -> new GeographyRow(
                        resultSet.getInt("srid"),
                        resultSet.getDouble("x"),
                        resultSet.getDouble("y"),
                        resultSet.getDouble("distance")),
                branchId);
        assertThat(geography.srid()).isEqualTo(4326);
        assertThat(geography.x()).isCloseTo(LONGITUDE, within(1e-6));
        assertThat(geography.y()).isCloseTo(LATITUDE, within(1e-6));
        assertThat(geography.distance()).isCloseTo(0.0, within(1e-6));
    }

    @Test
    void upsert_whenBranchAlreadyExists_shouldUpdateBranchWithoutDuplicatingAndKeepCreatedAt() {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        Branch existing = givenBranch(merchant, BranchStatus.OPEN);
        Instant initialCreatedAt = existing.getCreatedAt();
        assertThat(initialCreatedAt).isNotNull();
        OpeningHoursPayload tuesdayHours = new OpeningHoursPayload(
                DayOfWeek.TUESDAY, LocalTime.of(9, 0), LocalTime.of(17, 0));
        BranchUpsertedEvent event = branchEvent(
                existing.getId(),
                merchant,
                "456 Oak Avenue",
                41.285,
                69.203,
                NEW_YORK_TIMEZONE,
                true,
                List.of(tuesdayHours),
                BranchStatus.TEMPORARILY_CLOSED);

        // Act
        branchService.upsert(event);

        // Assert
        assertThat(branchCount()).isEqualTo(1L);
        Branch stored = branchWithMerchant(existing.getId());
        assertThat(stored.getMerchant().getId()).isEqualTo(merchant.getId());
        assertThat(stored.getAddress()).isEqualTo("456 Oak Avenue");
        assertThat(stored.getTimezone()).isEqualTo(NEW_YORK_TIMEZONE);
        assertThat(stored.isOpen24x7()).isTrue();
        assertThat(stored.getStatus()).isEqualTo(BranchStatus.TEMPORARILY_CLOSED);
        assertThat(stored.getOpeningHours()).containsExactly(
                new OpeningHours(DayOfWeek.TUESDAY, LocalTime.of(9, 0), LocalTime.of(17, 0)));
        assertThat(stored.getCreatedAt()).isEqualTo(initialCreatedAt);
        assertThat(stored.getLocation().getY()).isCloseTo(41.285, within(1e-6));
        assertThat(stored.getLocation().getX()).isCloseTo(69.203, within(1e-6));
    }

    @Test
    void upsert_whenOpeningHoursIsNull_shouldStoreEmptySchedule() {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        UUID branchId = UUID.randomUUID();
        BranchUpsertedEvent event = branchEvent(
                branchId,
                merchant,
                "123 Main Street",
                LATITUDE,
                LONGITUDE,
                TASHKENT_TIMEZONE,
                true,
                null,
                BranchStatus.OPEN);

        // Act
        branchService.upsert(event);

        // Assert
        Branch stored = branchState(branchId);
        assertThat(stored.getOpeningHours()).isEmpty();
    }

    @Test
    void upsert_whenSameEventDeliveredTwice_shouldKeepSingleBranch() {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        UUID branchId = UUID.randomUUID();
        BranchUpsertedEvent event = branchEvent(
                branchId,
                merchant,
                "123 Main Street",
                LATITUDE,
                LONGITUDE,
                TASHKENT_TIMEZONE,
                true,
                List.of(),
                BranchStatus.OPEN);

        // Act
        branchService.upsert(event);
        branchService.upsert(event);

        // Assert
        assertThat(branchCount()).isEqualTo(1L);
        Branch stored = branchState(branchId);
        assertThat(stored.getAddress()).isEqualTo("123 Main Street");
    }

    @Test
    void getNearbyBranches_whenBranchesWithinRadius_shouldReturnThemSortedByDistanceWithCounts() {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        Branch near = givenBranch(
                merchant, BranchStatus.OPEN, "Near", LATITUDE, LONGITUDE, TASHKENT_TIMEZONE, true, List.of());
        Branch far = givenBranch(
                merchant, BranchStatus.OPEN, "Far", LATITUDE + 0.02, LONGITUDE, TASHKENT_TIMEZONE, true, List.of());
        givenListing(near.getId(), FUTURE_EXPIRES_AT, ListingStatus.ACTIVE);
        givenListing(near.getId(), FUTURE_EXPIRES_AT, ListingStatus.ACTIVE);
        givenListing(far.getId(), FUTURE_EXPIRES_AT, ListingStatus.ACTIVE);

        // Act
        PageResponse<NearbyBranchResponse> response =
                branchService.getNearbyBranches(query(5_000), PageRequest.of(0, 20));

        // Assert
        assertThat(response.content())
                .extracting(NearbyBranchResponse::branchId)
                .containsExactly(near.getId(), far.getId());
        NearbyBranchResponse nearBranch = response.content().getFirst();
        assertThat(nearBranch.merchantName()).isEqualTo(MERCHANT_NAME);
        assertThat(nearBranch.address()).isEqualTo("Near");
        assertThat(nearBranch.latitude()).isCloseTo(LATITUDE, within(1e-6));
        assertThat(nearBranch.longitude()).isCloseTo(LONGITUDE, within(1e-6));
        assertThat(nearBranch.distanceMeters()).isCloseTo(0L, within(5L));
        assertThat(nearBranch.activeListingsCount()).isEqualTo(2);
        assertThat(nearBranch.maxDiscountPercent()).isEqualTo(50);
        assertThat(nearBranch.open24x7()).isTrue();
        assertThat(nearBranch.openNow()).isTrue();
        assertThat(nearBranch.closesAt()).isNull();
        NearbyBranchResponse farBranch = response.content().get(1);
        assertThat(farBranch.distanceMeters()).isCloseTo(2_224L, within(100L));
        assertThat(farBranch.activeListingsCount()).isEqualTo(1);
        assertThat(response.totalElements()).isEqualTo(2);
    }

    @Test
    void getNearbyBranches_whenBranchesHaveEqualDistance_shouldOrderByIdAscending() {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        UUID lowId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID highId = UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff");
        givenBranch(lowId, merchant, BranchStatus.OPEN, "Low", LATITUDE, LONGITUDE, TASHKENT_TIMEZONE, true, List.of());
        givenBranch(
                highId, merchant, BranchStatus.OPEN, "High", LATITUDE, LONGITUDE,
                TASHKENT_TIMEZONE, true, List.of());
        givenListing(lowId, FUTURE_EXPIRES_AT, ListingStatus.ACTIVE);
        givenListing(highId, FUTURE_EXPIRES_AT, ListingStatus.ACTIVE);

        // Act
        PageResponse<NearbyBranchResponse> firstPage =
                branchService.getNearbyBranches(query(5_000), PageRequest.of(0, 1));
        PageResponse<NearbyBranchResponse> secondPage =
                branchService.getNearbyBranches(query(5_000), PageRequest.of(1, 1));

        // Assert
        assertThat(firstPage.content())
                .extracting(NearbyBranchResponse::branchId)
                .containsExactly(lowId);
        assertThat(secondPage.content())
                .extracting(NearbyBranchResponse::branchId)
                .containsExactly(highId);
        assertThat(firstPage.totalElements()).isEqualTo(2);
        assertThat(firstPage.totalPages()).isEqualTo(2);
        assertThat(secondPage.page()).isEqualTo(1);
    }

    @Test
    void getNearbyBranches_whenActiveListingsHaveDiscounts_shouldReturnMaxDiscountRoundedDown() {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        Branch branch = givenBranch(merchant, BranchStatus.OPEN);
        givenListing(branch.getId(), FUTURE_EXPIRES_AT, ListingStatus.ACTIVE, "10.00", "5.00");
        givenListing(branch.getId(), FUTURE_EXPIRES_AT, ListingStatus.ACTIVE, "3.00", "1.00");

        // Act
        NearbyBranchResponse nearby = branchService
                .getNearbyBranches(query(5_000), PageRequest.of(0, 20))
                .content()
                .getFirst();

        // Assert
        assertThat(nearby.activeListingsCount()).isEqualTo(2);
        assertThat(nearby.maxDiscountPercent()).isEqualTo(66);
    }

    @Test
    void getNearbyBranches_whenActiveAndExpiredOrCancelledListingsHaveDiscounts_shouldCountOnlyActiveNonExpired() {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        Branch branch = givenBranch(merchant, BranchStatus.OPEN);
        givenListing(branch.getId(), FUTURE_EXPIRES_AT, ListingStatus.ACTIVE, "10.00", "5.00");
        givenListing(branch.getId(), FUTURE_EXPIRES_AT, ListingStatus.ACTIVE, "3.00", "1.00");
        givenListing(branch.getId(), FUTURE_EXPIRES_AT, ListingStatus.CANCELLED, "10.00", "1.00");
        givenListing(branch.getId(), PAST_EXPIRES_AT, ListingStatus.ACTIVE, "10.00", "1.00");

        // Act
        NearbyBranchResponse branchResponse = branchService
                .getNearbyBranches(query(5_000), PageRequest.of(0, 20))
                .content()
                .getFirst();

        // Assert
        assertThat(branchResponse.activeListingsCount()).isEqualTo(2);
        assertThat(branchResponse.maxDiscountPercent()).isEqualTo(66);
    }

    @Test
    void getNearbyBranches_whenBranchIsOpenBySchedule_shouldReturnOpenNowAndClosesAtInBranchTimezone() {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        Branch branch = givenBranch(
                merchant,
                BranchStatus.OPEN,
                "Scheduled",
                LATITUDE,
                LONGITUDE,
                TASHKENT_TIMEZONE,
                false,
                List.of(openingHours(DayOfWeek.WEDNESDAY, 14, 16)));
        givenListing(branch.getId(), FUTURE_EXPIRES_AT, ListingStatus.ACTIVE);

        // Act
        NearbyBranchResponse branchResponse = branchService
                .getNearbyBranches(query(5_000), PageRequest.of(0, 20))
                .content()
                .getFirst();

        // Assert
        assertThat(branchResponse.open24x7()).isFalse();
        assertThat(branchResponse.openNow()).isTrue();
        assertThat(branchResponse.closesAt())
                .isEqualTo(OffsetDateTime.parse("2026-12-16T16:00:00+05:00"));
    }

    @Test
    void getNearbyBranches_whenBranchIsClosedBySchedule_shouldKeepItWithClosedStatus() {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        Branch branch = givenBranch(
                merchant,
                BranchStatus.OPEN,
                "Closed now",
                LATITUDE,
                LONGITUDE,
                TASHKENT_TIMEZONE,
                false,
                List.of(openingHours(DayOfWeek.WEDNESDAY, 8, 9)));
        givenListing(branch.getId(), FUTURE_EXPIRES_AT, ListingStatus.ACTIVE);

        // Act
        NearbyBranchResponse branchResponse = branchService
                .getNearbyBranches(query(5_000), PageRequest.of(0, 20))
                .content()
                .getFirst();

        // Assert
        assertThat(branchResponse.open24x7()).isFalse();
        assertThat(branchResponse.openNow()).isFalse();
        assertThat(branchResponse.closesAt()).isNull();
    }

    @Test
    void getNearbyBranches_whenScheduleIsUnknown_shouldReturnNullOpeningStatus() {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        Branch branch = givenBranch(
                merchant, BranchStatus.OPEN, "No schedule", LATITUDE, LONGITUDE,
                TASHKENT_TIMEZONE, false, List.of());
        givenListing(branch.getId(), FUTURE_EXPIRES_AT, ListingStatus.ACTIVE);

        // Act
        NearbyBranchResponse branchResponse = branchService
                .getNearbyBranches(query(5_000), PageRequest.of(0, 20))
                .content()
                .getFirst();

        // Assert
        assertThat(branchResponse.open24x7()).isFalse();
        assertThat(branchResponse.openNow()).isNull();
        assertThat(branchResponse.closesAt()).isNull();
    }

    @Test
    void getNearbyBranches_whenBranchIsBeyondRadius_shouldNotReturnIt() {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        Branch branch = givenBranch(
                merchant, BranchStatus.OPEN, "Far away", LATITUDE + 0.1, LONGITUDE,
                TASHKENT_TIMEZONE, true, List.of());
        givenListing(branch.getId(), FUTURE_EXPIRES_AT, ListingStatus.ACTIVE);

        // Act
        PageResponse<NearbyBranchResponse> response =
                branchService.getNearbyBranches(query(5_000), PageRequest.of(0, 20));

        // Assert
        assertThat(response.content()).isEmpty();
        assertThat(response.totalElements()).isZero();
    }

    @Test
    void getNearbyBranches_whenRadiusNotSpecified_shouldUseDefaultRadius() {
        // Arrange: точка в ~6.1 км — за дефолтными 5 км, но внутри 10 км
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        Branch branch = givenBranch(
                merchant, BranchStatus.OPEN, "Six km away", LATITUDE + 0.055, LONGITUDE,
                TASHKENT_TIMEZONE, true, List.of());
        givenListing(branch.getId(), FUTURE_EXPIRES_AT, ListingStatus.ACTIVE);

        // Act
        PageResponse<NearbyBranchResponse> withDefaultRadius =
                branchService.getNearbyBranches(query(null), PageRequest.of(0, 20));
        PageResponse<NearbyBranchResponse> withExplicitRadius =
                branchService.getNearbyBranches(query(10_000), PageRequest.of(0, 20));

        // Assert
        assertThat(withDefaultRadius.content()).isEmpty();
        assertThat(withExplicitRadius.content())
                .extracting(NearbyBranchResponse::branchId)
                .containsExactly(branch.getId());
    }

    @Test
    void getNearbyBranches_whenBranchHasNoActiveListings_shouldNotReturnIt() {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        Branch emptyBranch = givenBranch(merchant, BranchStatus.OPEN);
        Branch cancelledOnlyBranch = givenBranch(merchant, BranchStatus.OPEN);
        Branch activeBranch = givenBranch(merchant, BranchStatus.OPEN);
        givenListing(cancelledOnlyBranch.getId(), FUTURE_EXPIRES_AT, ListingStatus.CANCELLED);
        givenListing(activeBranch.getId(), FUTURE_EXPIRES_AT, ListingStatus.ACTIVE);

        // Act
        PageResponse<NearbyBranchResponse> response =
                branchService.getNearbyBranches(query(5_000), PageRequest.of(0, 20));

        // Assert
        assertThat(response.content())
                .extracting(NearbyBranchResponse::branchId)
                .containsExactly(activeBranch.getId())
                .doesNotContain(emptyBranch.getId(), cancelledOnlyBranch.getId());
    }

    @Test
    void getNearbyBranches_whenListingsAreExpired_shouldNotCountThemAndHideBranchWithoutFreshListings() {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        Branch mixedBranch = givenBranch(merchant, BranchStatus.OPEN);
        Branch expiredOnlyBranch = givenBranch(merchant, BranchStatus.OPEN);
        givenListing(mixedBranch.getId(), FUTURE_EXPIRES_AT, ListingStatus.ACTIVE);
        givenListing(mixedBranch.getId(), PAST_EXPIRES_AT, ListingStatus.ACTIVE);
        givenListing(expiredOnlyBranch.getId(), PAST_EXPIRES_AT, ListingStatus.ACTIVE);

        // Act
        PageResponse<NearbyBranchResponse> response =
                branchService.getNearbyBranches(query(5_000), PageRequest.of(0, 20));

        // Assert
        assertThat(response.content())
                .extracting(NearbyBranchResponse::branchId)
                .containsExactly(mixedBranch.getId());
        assertThat(response.content().getFirst().activeListingsCount()).isEqualTo(1);
    }

    @ParameterizedTest
    @EnumSource(value = BranchStatus.class, names = {"TEMPORARILY_CLOSED", "CLOSED"})
    void getNearbyBranches_whenBranchIsNotOpen_shouldNotReturnIt(BranchStatus status) {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        Branch branch = givenBranch(merchant, status);
        givenListing(branch.getId(), FUTURE_EXPIRES_AT, ListingStatus.ACTIVE);

        // Act
        PageResponse<NearbyBranchResponse> response =
                branchService.getNearbyBranches(query(5_000), PageRequest.of(0, 20));

        // Assert
        assertThat(response.content()).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = MerchantStatus.class, names = {"SUSPENDED", "CLOSED"})
    void getNearbyBranches_whenMerchantIsNotActive_shouldNotReturnItsBranches(MerchantStatus status) {
        // Arrange
        Merchant merchant = givenMerchant(status);
        Branch branch = givenBranch(merchant, BranchStatus.OPEN);
        givenListing(branch.getId(), FUTURE_EXPIRES_AT, ListingStatus.ACTIVE);

        // Act
        PageResponse<NearbyBranchResponse> response =
                branchService.getNearbyBranches(query(5_000), PageRequest.of(0, 20));

        // Assert
        assertThat(response.content()).isEmpty();
    }

    @Test
    void getNearbyBranches_whenPageRequested_shouldPaginateByDistance() {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        Branch first = givenBranch(
                merchant, BranchStatus.OPEN, "First", LATITUDE, LONGITUDE, TASHKENT_TIMEZONE, true, List.of());
        Branch second = givenBranch(
                merchant, BranchStatus.OPEN, "Second", LATITUDE + 0.01, LONGITUDE, TASHKENT_TIMEZONE, true, List.of());
        Branch third = givenBranch(
                merchant, BranchStatus.OPEN, "Third", LATITUDE + 0.02, LONGITUDE, TASHKENT_TIMEZONE, true, List.of());
        givenListing(first.getId(), FUTURE_EXPIRES_AT, ListingStatus.ACTIVE);
        givenListing(second.getId(), FUTURE_EXPIRES_AT, ListingStatus.ACTIVE);
        givenListing(third.getId(), FUTURE_EXPIRES_AT, ListingStatus.ACTIVE);

        // Act
        PageResponse<NearbyBranchResponse> firstPage =
                branchService.getNearbyBranches(query(5_000), PageRequest.of(0, 2));
        PageResponse<NearbyBranchResponse> secondPage =
                branchService.getNearbyBranches(query(5_000), PageRequest.of(1, 2));

        // Assert
        assertThat(firstPage.content())
                .extracting(NearbyBranchResponse::branchId)
                .containsExactly(first.getId(), second.getId());
        assertThat(firstPage.page()).isZero();
        assertThat(firstPage.totalElements()).isEqualTo(3);
        assertThat(firstPage.totalPages()).isEqualTo(2);
        assertThat(secondPage.page()).isEqualTo(1);
        assertThat(secondPage.content())
                .extracting(NearbyBranchResponse::branchId)
                .containsExactly(third.getId());
    }

    @Test
    void getBranchById_whenCoordinatesGiven_shouldReturnDistanceAndOpeningState() {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        Branch branch = givenBranch(merchant, BranchStatus.OPEN);

        // Act
        BranchDetailsResponse response =
                branchService.getBranchById(branch.getId(), detailsQuery(LATITUDE, LONGITUDE));

        // Assert
        assertThat(response.branchId()).isEqualTo(branch.getId());
        assertThat(response.merchantName()).isEqualTo(MERCHANT_NAME);
        assertThat(response.address()).isEqualTo(BRANCH_ADDRESS);
        assertThat(response.distanceMeters()).isCloseTo(0L, within(5L));
        assertThat(response.open24x7()).isTrue();
        assertThat(response.openNow()).isTrue();
        assertThat(response.closesAt()).isNull();
    }

    @Test
    void getBranchById_whenBranchHasDifferentTimezone_shouldReturnClosesAtInBranchTimezone() {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        // 10:00Z is 05:00 in America/New_York on Wednesday.
        Branch branch = givenBranch(
                merchant,
                BranchStatus.OPEN,
                "New York",
                LATITUDE,
                LONGITUDE,
                NEW_YORK_TIMEZONE,
                false,
                List.of(openingHours(DayOfWeek.WEDNESDAY, 4, 6)));

        // Act
        BranchDetailsResponse response =
                branchService.getBranchById(branch.getId(), detailsQuery(LATITUDE, LONGITUDE));

        // Assert
        assertThat(response.open24x7()).isFalse();
        assertThat(response.openNow()).isTrue();
        assertThat(response.closesAt())
                .isEqualTo(OffsetDateTime.parse("2026-12-16T06:00:00-05:00"));
    }

    @Test
    void getBranchById_whenUserIsAwayFromBranch_shouldReturnSameNonZeroDistanceAsNearby() {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        Branch branch = givenBranch(merchant, BranchStatus.OPEN);
        givenListing(branch.getId(), FUTURE_EXPIRES_AT, ListingStatus.ACTIVE);
        double userLat = LATITUDE + 0.01;

        // Act
        BranchDetailsResponse details =
                branchService.getBranchById(branch.getId(), detailsQuery(userLat, LONGITUDE));
        NearbyBranchResponse nearby = branchService
                .getNearbyBranches(query(userLat, LONGITUDE, 5_000), PageRequest.of(0, 20))
                .content()
                .getFirst();

        // Assert
        assertThat(details.distanceMeters()).isPositive();
        assertThat(details.distanceMeters()).isEqualTo(nearby.distanceMeters());
    }

    @Test
    void getBranchById_whenCoordinatesMissing_shouldReturnNullDistance() {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        Branch branch = givenBranch(merchant, BranchStatus.OPEN);

        // Act
        BranchDetailsResponse response =
                branchService.getBranchById(branch.getId(), detailsQuery(null, null));

        // Assert
        assertThat(response.branchId()).isEqualTo(branch.getId());
        assertThat(response.distanceMeters()).isNull();
        assertThat(response.openNow()).isTrue();
    }

    @Test
    void getBranchById_whenBranchIsClosedBySchedule_shouldReturnDetailsWithClosedState() {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        Branch branch = givenBranch(
                merchant,
                BranchStatus.OPEN,
                "Closed now",
                LATITUDE,
                LONGITUDE,
                TASHKENT_TIMEZONE,
                false,
                List.of(openingHours(DayOfWeek.WEDNESDAY, 8, 9)));

        // Act
        BranchDetailsResponse response =
                branchService.getBranchById(branch.getId(), detailsQuery(null, null));

        // Assert
        assertThat(response.open24x7()).isFalse();
        assertThat(response.openNow()).isFalse();
        assertThat(response.closesAt()).isNull();
    }

    @Test
    void getBranchById_whenScheduleIsUnknown_shouldReturnNullOpeningState() {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        Branch branch = givenBranch(
                merchant, BranchStatus.OPEN, "No schedule", LATITUDE, LONGITUDE,
                TASHKENT_TIMEZONE, false, List.of());

        // Act
        BranchDetailsResponse response =
                branchService.getBranchById(branch.getId(), detailsQuery(null, null));

        // Assert
        assertThat(response.open24x7()).isFalse();
        assertThat(response.openNow()).isNull();
        assertThat(response.closesAt()).isNull();
    }

    @Test
    void getBranchById_whenBranchIsMissing_shouldThrowBranchNotFoundException() {
        // Arrange
        UUID branchId = UUID.randomUUID();

        // Act & Assert
        assertThatThrownBy(() -> branchService.getBranchById(branchId, detailsQuery(null, null)))
                .isInstanceOf(BranchNotFoundException.class)
                .hasMessageContaining(branchId.toString());
    }

    @ParameterizedTest
    @EnumSource(value = BranchStatus.class, names = {"TEMPORARILY_CLOSED", "CLOSED"})
    void getBranchById_whenBranchIsNotOpen_shouldThrowBranchNotFoundException(BranchStatus status) {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        Branch branch = givenBranch(merchant, status);

        // Act & Assert
        assertThatThrownBy(() -> branchService.getBranchById(branch.getId(), detailsQuery(null, null)))
                .isInstanceOf(BranchNotFoundException.class)
                .hasMessageContaining(branch.getId().toString());
    }

    @ParameterizedTest
    @EnumSource(value = MerchantStatus.class, names = {"SUSPENDED", "CLOSED"})
    void getBranchById_whenMerchantIsNotActive_shouldThrowBranchNotFoundException(
            MerchantStatus status) {
        // Arrange
        Merchant merchant = givenMerchant(status);
        Branch branch = givenBranch(merchant, BranchStatus.OPEN);

        // Act & Assert
        assertThatThrownBy(() -> branchService.getBranchById(branch.getId(), detailsQuery(null, null)))
                .isInstanceOf(BranchNotFoundException.class)
                .hasMessageContaining(branch.getId().toString());
    }

    private Merchant givenMerchant(MerchantStatus status) {
        return Objects.requireNonNull(transactionTemplate.execute(tx -> {
            Merchant merchant = new Merchant();
            merchant.setId(UUID.randomUUID());
            merchant.setName(MERCHANT_NAME);
            merchant.setStatus(status);
            return merchantRepository.saveAndFlush(merchant);
        }));
    }

    private Branch givenBranch(Merchant merchant, BranchStatus status) {
        return givenBranch(
                UUID.randomUUID(),
                merchant,
                status,
                BRANCH_ADDRESS,
                LATITUDE,
                LONGITUDE,
                TASHKENT_TIMEZONE,
                true,
                List.of());
    }

    private Branch givenBranch(
            Merchant merchant,
            BranchStatus status,
            String address,
            double latitude,
            double longitude,
            String timezone,
            boolean open24x7,
            List<OpeningHours> openingHours) {
        return givenBranch(
                UUID.randomUUID(),
                merchant,
                status,
                address,
                latitude,
                longitude,
                timezone,
                open24x7,
                openingHours);
    }

    private Branch givenBranch(
            UUID branchId,
            Merchant merchant,
            BranchStatus status,
            String address,
            double latitude,
            double longitude,
            String timezone,
            boolean open24x7,
            List<OpeningHours> openingHours) {
        return Objects.requireNonNull(transactionTemplate.execute(tx -> {
            Branch branch = new Branch();
            branch.setId(branchId);
            branch.setMerchant(merchantRepository.findById(merchant.getId()).orElseThrow());
            branch.setAddress(address);
            branch.setLocation(geometryFactory.createPoint(new Coordinate(longitude, latitude)));
            branch.setTimezone(timezone);
            branch.setOpen24x7(open24x7);
            branch.setOpeningHours(openingHours);
            branch.setStatus(status);
            return branchRepository.saveAndFlush(branch);
        }));
    }

    private void givenListing(UUID branchId, Instant expiresAt, ListingStatus status) {
        givenListing(branchId, expiresAt, status, "10.00", "5.00");
    }

    private void givenListing(
            UUID branchId,
            Instant expiresAt,
            ListingStatus status,
            String originalPrice,
            String discountedPrice) {
        transactionTemplate.executeWithoutResult(tx -> {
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
            listingRepository.saveAndFlush(listing);
        });
    }

    private Branch branchState(UUID branchId) {
        return Objects.requireNonNull(transactionTemplate.execute(tx ->
                branchRepository.findById(branchId).orElseThrow()));
    }

    private Branch branchWithMerchant(UUID branchId) {
        return Objects.requireNonNull(transactionTemplate.execute(tx ->
                branchRepository.findWithMerchantById(branchId).orElseThrow()));
    }

    private long branchCount() {
        return Objects.requireNonNull(transactionTemplate.execute(tx -> branchRepository.count()));
    }

    private static BranchUpsertedEvent branchEvent(
            UUID branchId,
            Merchant merchant,
            String address,
            double latitude,
            double longitude,
            String timezone,
            boolean open24x7,
            List<OpeningHoursPayload> openingHours,
            BranchStatus status) {
        return new BranchUpsertedEvent(
                branchId,
                merchant.getId(),
                address,
                latitude,
                longitude,
                timezone,
                open24x7,
                openingHours,
                com.fudly.common.merchant.BranchStatus.valueOf(status.name()));
    }

    private static OpeningHours openingHours(DayOfWeek dayOfWeek, int opensAtHour, int closesAtHour) {
        return new OpeningHours(
                dayOfWeek,
                LocalTime.of(opensAtHour, 0),
                LocalTime.of(closesAtHour, 0));
    }

    private static BranchDetailsQuery detailsQuery(Double lat, Double lng) {
        BranchDetailsQuery query = new BranchDetailsQuery();
        query.setLat(lat);
        query.setLng(lng);
        return query;
    }

    private static NearbyBranchesQuery query(Integer radiusMeters) {
        return query(LATITUDE, LONGITUDE, radiusMeters);
    }

    private static NearbyBranchesQuery query(double lat, double lng, Integer radiusMeters) {
        NearbyBranchesQuery query = new NearbyBranchesQuery();
        query.setLat(lat);
        query.setLng(lng);
        query.setRadiusMeters(radiusMeters);
        return query;
    }

    private void cleanDatabase() {
        transactionTemplate.executeWithoutResult(tx -> {
            listingRepository.deleteAll();
            branchRepository.deleteAll();
            merchantRepository.deleteAll();
        });
    }

    private record GeographyRow(int srid, double x, double y, double distance) {
    }
}
