package com.fudly.listing.integration.branch.api.controller;

import com.fudly.common.security.KeycloakJwtConverter;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.GeometryFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.Mockito.doReturn;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BranchControllerIT extends IntegrationTestBase {
    private static final String API_BRANCHES = "/api/v1/branches";
    private static final Instant FIXED_NOW = Instant.parse("2026-12-16T10:00:00Z");
    private static final Instant FUTURE_EXPIRES_AT = FIXED_NOW.plusSeconds(3_600);
    private static final UUID BRANCH_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();
    private static final double LATITUDE = 41.311;
    private static final double LONGITUDE = 69.24;
    private static final String TASHKENT_TIMEZONE = "Asia/Tashkent";
    private static final String MERCHANT_NAME = "Starbucks";
    private static final String BRANCH_ADDRESS = "123 Main Street";
    private static final String ROLE_CUSTOMER = "CUSTOMER";
    private static final String ROLE_STAFF = "MERCHANT_STAFF";
    private static final String ROLE_OWNER = "MERCHANT_OWNER";
    private static final String ROLE_ADMIN = "ADMIN";
    private static final String ROLE_UNKNOWN = "UNKNOWN_ROLE";

    @Autowired
    private MockMvc mockMvc;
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

    @ParameterizedTest
    @ValueSource(strings = {ROLE_CUSTOMER, ROLE_STAFF, ROLE_OWNER, ROLE_ADMIN})
    void getNearbyBranches_whenViewerHasAllowedRole_shouldReturnOk(String role) throws Exception {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        Branch branch = givenBranch(merchant, BranchStatus.OPEN);
        givenListing(branch.getId(), FUTURE_EXPIRES_AT, ListingStatus.ACTIVE);

        // Act & Assert
        mockMvc.perform(get(API_BRANCHES + "/nearby")
                        .param("lat", String.valueOf(LATITUDE))
                        .param("lng", String.valueOf(LONGITUDE))
                        .with(authenticatedAs(USER_ID, role)))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {ROLE_CUSTOMER, ROLE_STAFF, ROLE_OWNER, ROLE_ADMIN})
    void getBranchById_whenViewerHasAllowedRole_shouldReturnOk(String role) throws Exception {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        Branch branch = givenBranch(merchant, BranchStatus.OPEN);

        // Act & Assert
        mockMvc.perform(get(API_BRANCHES + "/{branchId}", branch.getId())
                        .with(authenticatedAs(USER_ID, role)))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"nearby", "branch"})
    void requests_whenUnauthenticated_shouldReturnUnauthorized(String endpoint) throws Exception {
        // Arrange
        MockHttpServletRequestBuilder request = "nearby".equals(endpoint)
                ? get(API_BRANCHES + "/nearby")
                        .param("lat", String.valueOf(LATITUDE))
                        .param("lng", String.valueOf(LONGITUDE))
                : get(API_BRANCHES + "/{branchId}", BRANCH_ID);

        // Act & Assert
        mockMvc.perform(request)
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.title").value("Unauthorized"))
                .andExpect(jsonPath("$.detail").value("Authentication required"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"nearby", "branch"})
    void requests_whenViewerHasUnknownRole_shouldReturnForbidden(String endpoint) throws Exception {
        // Arrange
        MockHttpServletRequestBuilder request = "nearby".equals(endpoint)
                ? get(API_BRANCHES + "/nearby")
                        .param("lat", String.valueOf(LATITUDE))
                        .param("lng", String.valueOf(LONGITUDE))
                        .with(authenticatedAs(USER_ID, ROLE_UNKNOWN))
                : get(API_BRANCHES + "/{branchId}", BRANCH_ID)
                        .with(authenticatedAs(USER_ID, ROLE_UNKNOWN));

        // Act & Assert
        mockMvc.perform(request)
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.title").value("Forbidden"))
                .andExpect(jsonPath("$.detail").value("Access denied"));
    }

    @Test
    void getNearbyBranches_whenViewerHasNoRoles_shouldReturnForbidden() throws Exception {
        // Arrange
        MockHttpServletRequestBuilder request = get(API_BRANCHES + "/nearby")
                .param("lat", String.valueOf(LATITUDE))
                .param("lng", String.valueOf(LONGITUDE))
                .with(authenticatedAs(USER_ID));

        // Act & Assert
        mockMvc.perform(request)
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Access denied"));
    }

    @Test
    void getNearbyBranches_whenBranchHasActiveListings_shouldReturnFullCardContract() throws Exception {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        Branch branch = givenBranch(merchant, BranchStatus.OPEN);
        givenListing(branch.getId(), FUTURE_EXPIRES_AT, ListingStatus.ACTIVE, "10.00", "5.00");
        givenListing(branch.getId(), FUTURE_EXPIRES_AT, ListingStatus.ACTIVE, "3.00", "1.00");

        // Act & Assert
        mockMvc.perform(get(API_BRANCHES + "/nearby")
                        .param("lat", String.valueOf(LATITUDE))
                        .param("lng", String.valueOf(LONGITUDE))
                        .with(authenticatedAs(USER_ID, ROLE_CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].branchId").value(branch.getId().toString()))
                .andExpect(jsonPath("$.content[0].merchantName").value(MERCHANT_NAME))
                .andExpect(jsonPath("$.content[0].address").value(BRANCH_ADDRESS))
                .andExpect(jsonPath("$.content[0].latitude").value(LATITUDE))
                .andExpect(jsonPath("$.content[0].longitude").value(LONGITUDE))
                .andExpect(jsonPath("$.content[0].distanceMeters").value(0))
                .andExpect(jsonPath("$.content[0].activeListingsCount").value(2))
                .andExpect(jsonPath("$.content[0].maxDiscountPercent").value(66))
                .andExpect(jsonPath("$.content[0].open24x7").value(true))
                .andExpect(jsonPath("$.content[0].openNow").value(true))
                .andExpect(jsonPath("$.content[0].closesAt").value(nullValue()))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1));
    }

    @Test
    void getNearbyBranches_whenScheduleCoversNow_shouldReturnOpenStateAndClosingTime() throws Exception {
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

        // Act & Assert
        mockMvc.perform(get(API_BRANCHES + "/nearby")
                        .param("lat", String.valueOf(LATITUDE))
                        .param("lng", String.valueOf(LONGITUDE))
                        .with(authenticatedAs(USER_ID, ROLE_CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].open24x7").value(false))
                .andExpect(jsonPath("$.content[0].openNow").value(true))
                .andExpect(jsonPath("$.content[0].closesAt").value("2026-12-16T16:00:00+05:00"));
    }

    @Test
    void getNearbyBranches_whenNoBranchesExist_shouldReturnEmptyPage() throws Exception {
        // Act & Assert
        mockMvc.perform(get(API_BRANCHES + "/nearby")
                        .param("lat", String.valueOf(LATITUDE))
                        .param("lng", String.valueOf(LONGITUDE))
                        .with(authenticatedAs(USER_ID, ROLE_CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(0)))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(0))
                .andExpect(jsonPath("$.totalPages").value(0));
    }

    @Test
    void getNearbyBranches_whenRadiusAndPaginationSpecified_shouldApplyThemAndIgnoreSort()
            throws Exception {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        Branch first = givenBranch(
                merchant, BranchStatus.OPEN, "First", LATITUDE, LONGITUDE,
                TASHKENT_TIMEZONE, true, List.of());
        Branch second = givenBranch(
                merchant, BranchStatus.OPEN, "Second", LATITUDE + 0.01, LONGITUDE,
                TASHKENT_TIMEZONE, true, List.of());
        Branch third = givenBranch(
                merchant, BranchStatus.OPEN, "Third", LATITUDE + 0.02, LONGITUDE,
                TASHKENT_TIMEZONE, true, List.of());
        Branch beyondRadius = givenBranch(
                merchant, BranchStatus.OPEN, "Far", LATITUDE + 0.05, LONGITUDE,
                TASHKENT_TIMEZONE, true, List.of());
        givenListing(first.getId(), FUTURE_EXPIRES_AT, ListingStatus.ACTIVE);
        givenListing(second.getId(), FUTURE_EXPIRES_AT, ListingStatus.ACTIVE);
        givenListing(third.getId(), FUTURE_EXPIRES_AT, ListingStatus.ACTIVE);
        givenListing(beyondRadius.getId(), FUTURE_EXPIRES_AT, ListingStatus.ACTIVE);

        // Act & Assert
        mockMvc.perform(get(API_BRANCHES + "/nearby")
                        .param("lat", String.valueOf(LATITUDE))
                        .param("lng", String.valueOf(LONGITUDE))
                        .param("radiusMeters", "2500")
                        .param("page", "0")
                        .param("size", "2")
                        .param("sort", "distanceMeters,desc")
                        .with(authenticatedAs(USER_ID, ROLE_CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(2)))
                .andExpect(jsonPath("$.content[0].branchId").value(first.getId().toString()))
                .andExpect(jsonPath("$.content[1].branchId").value(second.getId().toString()))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));

        mockMvc.perform(get(API_BRANCHES + "/nearby")
                        .param("lat", String.valueOf(LATITUDE))
                        .param("lng", String.valueOf(LONGITUDE))
                        .param("radiusMeters", "2500")
                        .param("page", "1")
                        .param("size", "2")
                        .with(authenticatedAs(USER_ID, ROLE_CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].branchId").value(third.getId().toString()))
                .andExpect(jsonPath("$.page").value(1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"lat", "lng"})
    void getNearbyBranches_whenCoordinateIsMissing_shouldReturnBadRequest(String missingCoordinate)
            throws Exception {
        // Arrange
        MockHttpServletRequestBuilder request = get(API_BRANCHES + "/nearby")
                .with(authenticatedAs(USER_ID, ROLE_CUSTOMER));
        if ("lat".equals(missingCoordinate)) {
            request.param("lng", String.valueOf(LONGITUDE));
        } else {
            request.param("lat", String.valueOf(LATITUDE));
        }

        // Act & Assert
        mockMvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.detail").value("Validation failed"))
                .andExpect(jsonPath("$.errors." + missingCoordinate).exists());
    }

    @ParameterizedTest
    @CsvSource({"91,69.24", "-91,69.24", "41.311,181", "41.311,-181"})
    void getNearbyBranches_whenCoordinatesOutOfRange_shouldReturnBadRequest(double lat, double lng)
            throws Exception {
        // Act & Assert
        mockMvc.perform(get(API_BRANCHES + "/nearby")
                        .param("lat", String.valueOf(lat))
                        .param("lng", String.valueOf(lng))
                        .with(authenticatedAs(USER_ID, ROLE_CUSTOMER)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Validation failed"));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 50_001})
    void getNearbyBranches_whenRadiusOutOfRange_shouldReturnBadRequest(int radiusMeters)
            throws Exception {
        // Act & Assert
        mockMvc.perform(get(API_BRANCHES + "/nearby")
                        .param("lat", String.valueOf(LATITUDE))
                        .param("lng", String.valueOf(LONGITUDE))
                        .param("radiusMeters", String.valueOf(radiusMeters))
                        .with(authenticatedAs(USER_ID, ROLE_CUSTOMER)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Validation failed"))
                .andExpect(jsonPath("$.errors.radiusMeters").exists());
    }

    @Test
    void getBranchById_whenBranchExistsAndCoordinatesGiven_shouldReturnFullDetails() throws Exception {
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

        // Act & Assert
        mockMvc.perform(get(API_BRANCHES + "/{branchId}", branch.getId())
                        .param("lat", String.valueOf(LATITUDE))
                        .param("lng", String.valueOf(LONGITUDE))
                        .with(authenticatedAs(USER_ID, ROLE_CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.branchId").value(branch.getId().toString()))
                .andExpect(jsonPath("$.merchantName").value(MERCHANT_NAME))
                .andExpect(jsonPath("$.address").value("Scheduled"))
                .andExpect(jsonPath("$.distanceMeters").value(0))
                .andExpect(jsonPath("$.open24x7").value(false))
                .andExpect(jsonPath("$.openNow").value(true))
                .andExpect(jsonPath("$.closesAt").value("2026-12-16T16:00:00+05:00"));
    }

    @Test
    void getBranchById_whenCoordinatesNotSpecified_shouldReturnNullDistance() throws Exception {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        Branch branch = givenBranch(merchant, BranchStatus.OPEN);

        // Act & Assert
        mockMvc.perform(get(API_BRANCHES + "/{branchId}", branch.getId())
                        .with(authenticatedAs(USER_ID, ROLE_CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.distanceMeters").value(nullValue()))
                .andExpect(jsonPath("$.open24x7").value(true))
                .andExpect(jsonPath("$.openNow").value(true))
                .andExpect(jsonPath("$.closesAt").value(nullValue()));
    }

    @Test
    void getBranchById_whenBranchIsMissing_shouldReturnNotFound() throws Exception {
        // Arrange
        UUID branchId = UUID.randomUUID();

        // Act & Assert
        mockMvc.perform(get(API_BRANCHES + "/{branchId}", branchId)
                        .with(authenticatedAs(USER_ID, ROLE_CUSTOMER)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.detail").value("Branch not found: " + branchId));
    }

    @Test
    void getBranchById_whenBranchIsNotVisible_shouldReturnNotFound() throws Exception {
        // Arrange
        Merchant merchant = givenMerchant(MerchantStatus.ACTIVE);
        Branch branch = givenBranch(merchant, BranchStatus.CLOSED);

        // Act & Assert
        mockMvc.perform(get(API_BRANCHES + "/{branchId}", branch.getId())
                        .with(authenticatedAs(USER_ID, ROLE_CUSTOMER)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Branch not found: " + branch.getId()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"lat", "lng"})
    void getBranchById_whenOnlyOneCoordinateProvided_shouldReturnBadRequest(String coordinate)
            throws Exception {
        // Arrange
        MockHttpServletRequestBuilder request = get(API_BRANCHES + "/{branchId}", BRANCH_ID)
                .with(authenticatedAs(USER_ID, ROLE_CUSTOMER));
        if ("lat".equals(coordinate)) {
            request.param("lat", String.valueOf(LATITUDE));
        } else {
            request.param("lng", String.valueOf(LONGITUDE));
        }

        // Act & Assert
        mockMvc.perform(request)
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Validation failed"));
    }

    @Test
    void getBranchById_whenBranchIdIsNotUuid_shouldReturnBadRequest() throws Exception {
        // Act & Assert
        mockMvc.perform(get(API_BRANCHES + "/not-a-uuid")
                        .with(authenticatedAs(USER_ID, ROLE_CUSTOMER)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    private static RequestPostProcessor authenticatedAs(UUID userId, String... roles) {
        return jwt()
                .jwt(builder -> builder
                        .subject(userId.toString())
                        .claim("realm_access", Map.of("roles", List.of(roles))))
                .authorities(new KeycloakJwtConverter());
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

    private static OpeningHours openingHours(DayOfWeek dayOfWeek, int opensAtHour, int closesAtHour) {
        return new OpeningHours(
                dayOfWeek,
                LocalTime.of(opensAtHour, 0),
                LocalTime.of(closesAtHour, 0));
    }

    private void cleanDatabase() {
        transactionTemplate.executeWithoutResult(tx -> {
            listingRepository.deleteAll();
            branchRepository.deleteAll();
            merchantRepository.deleteAll();
        });
    }
}
