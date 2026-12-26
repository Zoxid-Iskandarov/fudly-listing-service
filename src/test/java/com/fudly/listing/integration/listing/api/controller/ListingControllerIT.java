package com.fudly.listing.integration.listing.api.controller;

import com.fudly.common.listing.ListingEventType;
import com.fudly.common.merchant.BranchStatus;
import com.fudly.common.merchant.BranchUpsertedEvent;
import com.fudly.common.merchant.MerchantStatus;
import com.fudly.common.merchant.MerchantUpsertedEvent;
import com.fudly.common.security.KeycloakJwtConverter;
import com.fudly.listing.branch.application.BranchService;
import com.fudly.listing.branch.domain.repository.BranchRepository;
import com.fudly.listing.integration.IntegrationTestBase;
import com.fudly.listing.listing.application.dto.ListingDetailsResponse;
import com.fudly.listing.listing.application.dto.ListingResponse;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ListingControllerIT extends IntegrationTestBase {
    private static final String API_LISTINGS = "/api/v1/listings";
    private static final String API_BRANCHES = "/api/v1/branches";
    private static final Instant FIXED_NOW = Instant.parse("2026-12-16T10:00:00Z");
    private static final Instant FUTURE_EXPIRES_AT = FIXED_NOW.plusSeconds(3_600);
    private static final Instant PAST_EXPIRES_AT = FIXED_NOW.minusSeconds(60);
    private static final Instant REQUEST_EXPIRES_AT = Instant.parse("2099-01-01T12:00:00Z");
    private static final UUID LISTING_ID = UUID.randomUUID();
    private static final UUID BRANCH_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();
    private static final double LATITUDE = 41.311;
    private static final double LONGITUDE = 69.24;
    private static final String MERCHANT_NAME = "Starbucks";
    private static final String BRANCH_ADDRESS = "123 Main Street";
    private static final String TASHKENT_TIMEZONE = "Asia/Tashkent";
    private static final String ROLE_CUSTOMER = "CUSTOMER";
    private static final String ROLE_STAFF = "MERCHANT_STAFF";
    private static final String ROLE_OWNER = "MERCHANT_OWNER";
    private static final String ROLE_ADMIN = "ADMIN";
    private static final String ROLE_UNKNOWN = "UNKNOWN_ROLE";
    private static final String CREATE_REQUEST_BODY = """
            {
              "title": "Yogurt",
              "description": "Natural yogurt near expiry",
              "originalPrice": 10.00,
              "discountedPrice": 5.00,
              "initialQuantity": 10,
              "expiresAt": "2099-01-01T12:00:00Z"
            }
            """;
    private static final String UPDATE_REQUEST_BODY = """
            {
              "title": "Yogurt 2",
              "description": "Natural yogurt near expiry",
              "originalPrice": 10.00,
              "discountedPrice": 4.00,
              "expiresAt": "2099-01-01T12:00:00Z"
            }
            """;
    private static final String INVALID_CREATE_TITLE_BODY = """
            {
              "title": "",
              "originalPrice": 10.00,
              "discountedPrice": 5.00,
              "initialQuantity": 10,
              "expiresAt": "2099-01-01T12:00:00Z"
            }
            """;
    private static final String INVALID_PRICES_BODY = """
            {
              "title": "Yogurt",
              "description": "Natural yogurt near expiry",
              "originalPrice": 10.00,
              "discountedPrice": 10.00,
              "initialQuantity": 10,
              "expiresAt": "2099-01-01T12:00:00Z"
            }
            """;
    private static final String PAST_EXPIRES_BODY = """
            {
              "title": "Yogurt",
              "description": "Natural yogurt near expiry",
              "originalPrice": 10.00,
              "discountedPrice": 5.00,
              "initialQuantity": 10,
              "expiresAt": "2020-01-01T12:00:00Z"
            }
            """;
    private static final String INVALID_UPDATE_TITLE_BODY = """
            {
              "title": "",
              "description": "Natural yogurt near expiry",
              "originalPrice": 10.00,
              "discountedPrice": 4.00,
              "expiresAt": "2099-01-01T12:00:00Z"
            }
            """;
    private static final String INVALID_UPDATE_PRICES_BODY = """
            {
              "title": "Yogurt 2",
              "description": "Natural yogurt near expiry",
              "originalPrice": 10.00,
              "discountedPrice": 10.00,
              "expiresAt": "2099-01-01T12:00:00Z"
            }
            """;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private ListingRepository listingRepository;
    @Autowired
    private BranchRepository branchRepository;
    @Autowired
    private MerchantRepository merchantRepository;
    @Autowired
    private OutboxEventRepository outboxEventRepository;
    @Autowired
    private MerchantService merchantService;
    @Autowired
    private BranchService branchService;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private UUID merchantId;
    private UUID branchId;
    private TransactionTemplate transactionTemplate;

    @BeforeEach
    void setUp() {
        transactionTemplate = new TransactionTemplate(transactionManager);
        doReturn(FIXED_NOW).when(clock).instant();
        doReturn(true).when(merchantServiceClient).canManageBranch(any(UUID.class), any(UUID.class));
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

    @ParameterizedTest
    @ValueSource(strings = {ROLE_CUSTOMER, ROLE_STAFF, ROLE_OWNER, ROLE_ADMIN})
    void getListingById_whenViewerHasAllowedRole_shouldReturnListing(String role) throws Exception {
        // Arrange
        UUID listingId = givenListing(ListingStatus.ACTIVE, FUTURE_EXPIRES_AT);

        // Act & Assert
        mockMvc.perform(get(API_LISTINGS + "/{listingId}", listingId)
                        .with(authenticatedAs(USER_ID, role)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
    }

    @ParameterizedTest
    @ValueSource(strings = {ROLE_CUSTOMER, ROLE_STAFF, ROLE_OWNER, ROLE_ADMIN})
    void getActiveListingsByBranch_whenViewerHasAllowedRole_shouldReturnListings(String role)
            throws Exception {
        // Arrange
        givenListing(ListingStatus.ACTIVE, FUTURE_EXPIRES_AT);

        // Act & Assert
        mockMvc.perform(get(API_BRANCHES + "/{branchId}/listings", branchId)
                        .with(authenticatedAs(USER_ID, role)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
    }

    @ParameterizedTest
    @ValueSource(strings = {"getListing", "getActiveListings", "manage", "create", "update", "cancel"})
    void requests_whenUnauthenticated_shouldReturnUnauthorized(String endpoint) throws Exception {
        // Act & Assert
        mockMvc.perform(requestFor(endpoint))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.title").value("Unauthorized"))
                .andExpect(jsonPath("$.detail").value("Authentication required"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"getListing", "getActiveListings", "manage", "create", "update", "cancel"})
    void requests_whenViewerHasUnknownRole_shouldReturnForbidden(String endpoint) throws Exception {
        // Act & Assert
        mockMvc.perform(requestFor(endpoint).with(authenticatedAs(USER_ID, ROLE_UNKNOWN)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.title").value("Forbidden"))
                .andExpect(jsonPath("$.detail").value("Access denied"));
    }

    @ParameterizedTest
    @CsvSource({
            "manage,CUSTOMER",
            "manage,ADMIN",
            "create,CUSTOMER",
            "create,ADMIN",
            "update,CUSTOMER",
            "update,ADMIN",
            "cancel,CUSTOMER",
            "cancel,ADMIN"
    })
    void managementRequests_whenViewerHasForbiddenRole_shouldReturnForbidden(
            String endpoint, String role) throws Exception {
        // Act & Assert
        mockMvc.perform(requestFor(endpoint).with(authenticatedAs(USER_ID, role)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Access denied"));
    }

    @Test
    void getListingById_whenListingExists_shouldReturnFullDetailsContract() throws Exception {
        // Arrange
        UUID listingId = givenListing(ListingStatus.ACTIVE, FUTURE_EXPIRES_AT);

        // Act
        MvcResult result = mockMvc.perform(get(API_LISTINGS + "/{listingId}", listingId)
                        .with(authenticatedAs(USER_ID, ROLE_CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.initialQuantity").doesNotExist())
                .andReturn();

        // Assert
        ListingDetailsResponse response = objectMapper.readValue(
                result.getResponse().getContentAsString(), ListingDetailsResponse.class);
        assertThat(response.id()).isEqualTo(listingId);
        assertThat(response.branchId()).isEqualTo(branchId);
        assertThat(response.title()).isEqualTo("Yogurt");
        assertThat(response.description()).isEqualTo("Natural yogurt near expiry");
        assertThat(response.originalPrice()).isEqualByComparingTo("10.00");
        assertThat(response.discountedPrice()).isEqualByComparingTo("5.00");
        assertThat(response.discountPercent()).isEqualTo(50);
        assertThat(response.expiresAt()).isEqualTo(FUTURE_EXPIRES_AT);
        assertThat(response.availableQuantity()).isEqualTo(10);
        assertThat(response.status()).isEqualTo(ListingStatus.ACTIVE);
    }

    @ParameterizedTest
    @EnumSource(value = ListingStatus.class, names = {"CANCELLED", "EXPIRED"})
    void getListingById_whenListingIsNotActive_shouldStillReturnDetails(ListingStatus listingStatus)
            throws Exception {
        // Arrange
        UUID listingId = givenListing(listingStatus, FUTURE_EXPIRES_AT);

        // Act & Assert
        mockMvc.perform(get(API_LISTINGS + "/{listingId}", listingId)
                        .with(authenticatedAs(USER_ID, ROLE_CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(listingId.toString()))
                .andExpect(jsonPath("$.status").value(listingStatus.name()));
    }

    @Test
    void getListingById_whenListingIsMissing_shouldReturnNotFound() throws Exception {
        // Arrange
        UUID listingId = UUID.randomUUID();

        // Act & Assert
        mockMvc.perform(get(API_LISTINGS + "/{listingId}", listingId)
                        .with(authenticatedAs(USER_ID, ROLE_CUSTOMER)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.detail").value("Listing not found: " + listingId));
    }

    @Test
    void getListingById_whenListingIdIsNotUuid_shouldReturnBadRequest() throws Exception {
        // Act & Assert
        mockMvc.perform(get(API_LISTINGS + "/not-a-uuid")
                        .with(authenticatedAs(USER_ID, ROLE_CUSTOMER)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @Test
    void getActiveListingsByBranch_whenListingsHaveDifferentStatuses_shouldReturnActiveNewestFirst()
            throws Exception {
        // Arrange
        UUID olderId = givenListing(ListingStatus.ACTIVE, FUTURE_EXPIRES_AT);
        UUID newerId = givenListing(ListingStatus.ACTIVE, FUTURE_EXPIRES_AT);
        givenListing(ListingStatus.ACTIVE, PAST_EXPIRES_AT);
        givenListing(ListingStatus.CANCELLED, FUTURE_EXPIRES_AT);
        givenListing(ListingStatus.EXPIRED, FUTURE_EXPIRES_AT);
        setCreatedAt(olderId, Instant.parse("2026-01-01T10:00:00Z"));
        setCreatedAt(newerId, Instant.parse("2026-01-02T10:00:00Z"));

        // Act & Assert
        mockMvc.perform(get(API_BRANCHES + "/{branchId}/listings", branchId)
                        .with(authenticatedAs(USER_ID, ROLE_CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(newerId.toString()))
                .andExpect(jsonPath("$[0].title").value("Yogurt"))
                .andExpect(jsonPath("$[0].discountPercent").value(50))
                .andExpect(jsonPath("$[0].expiresAt").value(FUTURE_EXPIRES_AT.toString()))
                .andExpect(jsonPath("$[0].availableQuantity").value(10))
                .andExpect(jsonPath("$[0].description").doesNotExist())
                .andExpect(jsonPath("$[0].initialQuantity").doesNotExist())
                .andExpect(jsonPath("$[1].id").value(olderId.toString()));
    }

    @ParameterizedTest
    @EnumSource(value = BranchStatus.class, names = {"CLOSED", "TEMPORARILY_CLOSED"})
    void getActiveListingsByBranch_whenBranchIsNotOpen_shouldReturnEmptyList(BranchStatus status)
            throws Exception {
        // Arrange
        givenListing(ListingStatus.ACTIVE, FUTURE_EXPIRES_AT);
        setBranchStatus(status);

        // Act & Assert
        mockMvc.perform(get(API_BRANCHES + "/{branchId}/listings", branchId)
                        .with(authenticatedAs(USER_ID, ROLE_CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @ParameterizedTest
    @EnumSource(value = MerchantStatus.class, names = {"SUSPENDED", "CLOSED"})
    void getActiveListingsByBranch_whenMerchantIsNotActive_shouldReturnEmptyList(MerchantStatus status)
            throws Exception {
        // Arrange
        givenListing(ListingStatus.ACTIVE, FUTURE_EXPIRES_AT);
        setMerchantStatus(status);

        // Act & Assert
        mockMvc.perform(get(API_BRANCHES + "/{branchId}/listings", branchId)
                        .with(authenticatedAs(USER_ID, ROLE_CUSTOMER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void getActiveListingsByBranch_whenBranchIsMissing_shouldReturnNotFound() throws Exception {
        // Arrange
        UUID missingBranchId = UUID.randomUUID();

        // Act & Assert
        mockMvc.perform(get(API_BRANCHES + "/{branchId}/listings", missingBranchId)
                        .with(authenticatedAs(USER_ID, ROLE_CUSTOMER)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Branch not found: " + missingBranchId));
    }

    @Test
    void getActiveListingsByBranch_whenBranchIdIsNotUuid_shouldReturnBadRequest() throws Exception {
        // Act & Assert
        mockMvc.perform(get(API_BRANCHES + "/not-a-uuid/listings")
                        .with(authenticatedAs(USER_ID, ROLE_CUSTOMER)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @ParameterizedTest
    @ValueSource(strings = {ROLE_OWNER, ROLE_STAFF})
    void getListingsByBranchForManagement_whenViewerHasAllowedRole_shouldReturnPage(String role)
            throws Exception {
        // Arrange
        UUID listingId = givenListing(ListingStatus.ACTIVE, FUTURE_EXPIRES_AT);

        // Act & Assert
        mockMvc.perform(get(API_BRANCHES + "/{branchId}/listings/manage", branchId)
                        .with(authenticatedAs(USER_ID, role)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].id").value(listingId.toString()));
        verify(merchantServiceClient).canManageBranch(branchId, USER_ID);
    }

    @Test
    void getListingsByBranchForManagement_whenFilterAndPageRequested_shouldBindThemAndReturnPage()
            throws Exception {
        // Arrange
        UUID firstActiveId = givenListing(ListingStatus.ACTIVE, FUTURE_EXPIRES_AT);
        UUID secondActiveId = givenListing(ListingStatus.ACTIVE, FUTURE_EXPIRES_AT);
        UUID thirdActiveId = givenListing(ListingStatus.ACTIVE, FUTURE_EXPIRES_AT);
        givenListing(ListingStatus.CANCELLED, FUTURE_EXPIRES_AT);
        setCreatedAt(firstActiveId, Instant.parse("2026-01-01T10:00:00Z"));
        setCreatedAt(secondActiveId, Instant.parse("2026-01-02T10:00:00Z"));
        setCreatedAt(thirdActiveId, Instant.parse("2026-01-03T10:00:00Z"));

        // Act & Assert
        mockMvc.perform(get(API_BRANCHES + "/{branchId}/listings/manage", branchId)
                        .param("status", "ACTIVE")
                        .param("page", "1")
                        .param("size", "2")
                        .param("sort", "createdAt,asc")
                        .with(authenticatedAs(USER_ID, ROLE_OWNER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].id").value(thirdActiveId.toString()))
                .andExpect(jsonPath("$.content[0].description").value("Natural yogurt near expiry"))
                .andExpect(jsonPath("$.content[0].initialQuantity").value(10))
                .andExpect(jsonPath("$.content[0].availableQuantity").value(10))
                .andExpect(jsonPath("$.content[0].discountPercent").value(50))
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(2))
                .andExpect(jsonPath("$.totalElements").value(3))
                .andExpect(jsonPath("$.totalPages").value(2));
        verify(merchantServiceClient).canManageBranch(branchId, USER_ID);
    }

    @Test
    void getListingsByBranchForManagement_whenPaginationNotSpecified_shouldUseDefaultSortAndPageable()
            throws Exception {
        // Arrange
        UUID lowId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID highId = UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff");
        UUID newestId = givenListing(ListingStatus.ACTIVE, FUTURE_EXPIRES_AT);
        UUID firstId = givenListing(ListingStatus.EXPIRED, FUTURE_EXPIRES_AT);
        UUID secondId = givenListing(ListingStatus.ACTIVE, FUTURE_EXPIRES_AT);
        jdbcTemplate.update("UPDATE listing SET id = ? WHERE id = ?", lowId, firstId);
        jdbcTemplate.update("UPDATE listing SET id = ? WHERE id = ?", highId, secondId);
        setCreatedAt(lowId, Instant.parse("2026-01-01T10:00:00Z"));
        setCreatedAt(highId, Instant.parse("2026-01-01T10:00:00Z"));
        setCreatedAt(newestId, Instant.parse("2026-01-02T10:00:00Z"));

        // Act & Assert
        mockMvc.perform(get(API_BRANCHES + "/{branchId}/listings/manage", branchId)
                        .with(authenticatedAs(USER_ID, ROLE_STAFF)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(3)))
                .andExpect(jsonPath("$.content[0].id").value(newestId.toString()))
                .andExpect(jsonPath("$.content[1].id").value(lowId.toString()))
                .andExpect(jsonPath("$.content[2].id").value(highId.toString()))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(3));
    }

    @Test
    void getListingsByBranchForManagement_whenAccessDenied_shouldReturnForbidden() throws Exception {
        // Arrange
        doReturn(false).when(merchantServiceClient).canManageBranch(branchId, USER_ID);

        // Act & Assert
        mockMvc.perform(get(API_BRANCHES + "/{branchId}/listings/manage", branchId)
                        .with(authenticatedAs(USER_ID, ROLE_OWNER)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(containsString(branchId.toString())));
    }

    @Test
    void getListingsByBranchForManagement_whenBranchIsMissing_shouldReturnNotFound() throws Exception {
        // Arrange
        UUID missingBranchId = UUID.randomUUID();

        // Act & Assert
        mockMvc.perform(get(API_BRANCHES + "/{branchId}/listings/manage", missingBranchId)
                        .with(authenticatedAs(USER_ID, ROLE_OWNER)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Branch not found: " + missingBranchId));
    }

    @Test
    void getListingsByBranchForManagement_whenStatusIsInvalid_shouldReturnBadRequest() throws Exception {
        // Act & Assert
        mockMvc.perform(get(API_BRANCHES + "/{branchId}/listings/manage", branchId)
                        .param("status", "UNKNOWN")
                        .with(authenticatedAs(USER_ID, ROLE_OWNER)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    @ParameterizedTest
    @ValueSource(strings = {ROLE_OWNER, ROLE_STAFF})
    void createListing_whenRequestIsValid_shouldReturnCreatedListingWithLocation(String role)
            throws Exception {
        // Act
        MvcResult result = mockMvc.perform(post(API_BRANCHES + "/{branchId}/listings", branchId)
                        .with(authenticatedAs(USER_ID, role))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CREATE_REQUEST_BODY))
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.id").isString())
                .andExpect(jsonPath("$.branchId").value(branchId.toString()))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andReturn();

        // Assert
        ListingResponse response = objectMapper.readValue(
                result.getResponse().getContentAsString(), ListingResponse.class);
        assertThat(result.getResponse().getHeader(HttpHeaders.LOCATION))
                .endsWith("/api/v1/listings/" + response.id());
        assertThat(response.title()).isEqualTo("Yogurt");
        assertThat(response.description()).isEqualTo("Natural yogurt near expiry");
        assertThat(response.originalPrice()).isEqualByComparingTo("10.00");
        assertThat(response.discountedPrice()).isEqualByComparingTo("5.00");
        assertThat(response.discountPercent()).isEqualTo(50);
        assertThat(response.initialQuantity()).isEqualTo(10);
        assertThat(response.availableQuantity()).isEqualTo(10);
        assertThat(response.expiresAt()).isEqualTo(REQUEST_EXPIRES_AT);
        Listing stored = listingState(response.id());
        assertThat(stored.getStatus()).isEqualTo(ListingStatus.ACTIVE);
        assertThat(stored.getBranchId()).isEqualTo(branchId);
        List<OutboxEvent> events = outboxEvents();
        assertThat(events).singleElement()
                .extracting(OutboxEvent::getAggregateId)
                .isEqualTo(response.id());
        assertThat(events.getFirst().getEventType()).isEqualTo(ListingEventType.LISTING_CREATED.value());
        verify(merchantServiceClient).canManageBranch(branchId, USER_ID);
    }

    @Test
    void createListing_whenTitleIsBlank_shouldReturnBadRequest() throws Exception {
        // Act & Assert
        mockMvc.perform(post(API_BRANCHES + "/{branchId}/listings", branchId)
                        .with(authenticatedAs(USER_ID, ROLE_OWNER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(INVALID_CREATE_TITLE_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Validation failed"))
                .andExpect(jsonPath("$.errors.title").exists());
        assertThat(allListings()).isEmpty();
        assertThat(outboxEvents()).isEmpty();
    }

    @Test
    void createListing_whenDiscountedPriceEqualsOriginalPrice_shouldReturnValidationError()
            throws Exception {
        // Act & Assert
        mockMvc.perform(post(API_BRANCHES + "/{branchId}/listings", branchId)
                        .with(authenticatedAs(USER_ID, ROLE_OWNER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(INVALID_PRICES_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Validation failed"))
                .andExpect(jsonPath("$.errors.discountedPrice")
                        .value("Discounted price must be lower than original price"))
                .andExpect(jsonPath("$.errors.length()").value(1));
        assertThat(allListings()).isEmpty();
        assertThat(outboxEvents()).isEmpty();
    }

    @Test
    void createListing_whenExpiresAtIsInThePast_shouldReturnValidationError() throws Exception {
        // Act & Assert
        mockMvc.perform(post(API_BRANCHES + "/{branchId}/listings", branchId)
                        .with(authenticatedAs(USER_ID, ROLE_OWNER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(PAST_EXPIRES_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Validation failed"))
                .andExpect(jsonPath("$.errors.expiresAt").exists());
        assertThat(allListings()).isEmpty();
    }

    @Test
    void createListing_whenAccessDenied_shouldReturnForbidden() throws Exception {
        // Arrange
        doReturn(false).when(merchantServiceClient).canManageBranch(branchId, USER_ID);

        // Act & Assert
        mockMvc.perform(post(API_BRANCHES + "/{branchId}/listings", branchId)
                        .with(authenticatedAs(USER_ID, ROLE_OWNER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CREATE_REQUEST_BODY))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(containsString(branchId.toString())));
        assertThat(allListings()).isEmpty();
        assertThat(outboxEvents()).isEmpty();
    }

    @Test
    void createListing_whenBranchIsMissing_shouldReturnNotFound() throws Exception {
        // Arrange
        UUID missingBranchId = UUID.randomUUID();

        // Act & Assert
        mockMvc.perform(post(API_BRANCHES + "/{branchId}/listings", missingBranchId)
                        .with(authenticatedAs(USER_ID, ROLE_OWNER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CREATE_REQUEST_BODY))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Branch not found: " + missingBranchId));
        assertThat(allListings()).isEmpty();
        assertThat(outboxEvents()).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = BranchStatus.class, names = {"CLOSED", "TEMPORARILY_CLOSED"})
    void createListing_whenBranchIsNotAcceptingListings_shouldReturnConflict(BranchStatus status)
            throws Exception {
        // Arrange
        setBranchStatus(status);

        // Act & Assert
        mockMvc.perform(post(API_BRANCHES + "/{branchId}/listings", branchId)
                        .with(authenticatedAs(USER_ID, ROLE_OWNER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CREATE_REQUEST_BODY))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(containsString(branchId.toString())));
        assertThat(allListings()).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(value = MerchantStatus.class, names = {"SUSPENDED", "CLOSED"})
    void createListing_whenMerchantIsNotActive_shouldReturnConflict(MerchantStatus status)
            throws Exception {
        // Arrange
        setMerchantStatus(status);

        // Act & Assert
        mockMvc.perform(post(API_BRANCHES + "/{branchId}/listings", branchId)
                        .with(authenticatedAs(USER_ID, ROLE_OWNER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(CREATE_REQUEST_BODY))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(containsString(merchantId.toString())));
        assertThat(allListings()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {ROLE_OWNER, ROLE_STAFF})
    void updateListing_whenRequestIsValid_shouldReturnUpdatedListing(String role) throws Exception {
        // Arrange
        UUID listingId = givenListing(ListingStatus.ACTIVE, FUTURE_EXPIRES_AT);

        // Act
        MvcResult result = mockMvc.perform(put(API_LISTINGS + "/{listingId}", listingId)
                        .with(authenticatedAs(USER_ID, role))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(UPDATE_REQUEST_BODY))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andReturn();

        // Assert
        ListingResponse response = objectMapper.readValue(
                result.getResponse().getContentAsString(), ListingResponse.class);
        assertThat(response.id()).isEqualTo(listingId);
        assertThat(response.title()).isEqualTo("Yogurt 2");
        assertThat(response.discountedPrice()).isEqualByComparingTo("4.00");
        assertThat(response.discountPercent()).isEqualTo(60);
        assertThat(response.initialQuantity()).isEqualTo(10);
        assertThat(response.availableQuantity()).isEqualTo(10);
        assertThat(response.status()).isEqualTo(ListingStatus.ACTIVE);
        Listing stored = listingState(listingId);
        assertThat(stored.getTitle()).isEqualTo("Yogurt 2");
        assertThat(stored.getDiscountedPrice()).isEqualByComparingTo("4.00");
        assertThat(stored.getInitialQuantity()).isEqualTo(10);
        assertThat(stored.getAvailableQuantity()).isEqualTo(10);
        verify(merchantServiceClient).canManageBranch(branchId, USER_ID);
    }

    @Test
    void updateListing_whenTitleIsBlank_shouldReturnBadRequest() throws Exception {
        // Arrange
        UUID listingId = givenListing(ListingStatus.ACTIVE, FUTURE_EXPIRES_AT);

        // Act & Assert
        mockMvc.perform(put(API_LISTINGS + "/{listingId}", listingId)
                        .with(authenticatedAs(USER_ID, ROLE_OWNER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(INVALID_UPDATE_TITLE_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Validation failed"))
                .andExpect(jsonPath("$.errors.title").exists());
        assertThat(listingState(listingId).getTitle()).isEqualTo("Yogurt");
    }

    @Test
    void updateListing_whenPricesAreInvalid_shouldReturnValidationError() throws Exception {
        // Arrange
        UUID listingId = givenListing(ListingStatus.ACTIVE, FUTURE_EXPIRES_AT);

        // Act & Assert
        mockMvc.perform(put(API_LISTINGS + "/{listingId}", listingId)
                        .with(authenticatedAs(USER_ID, ROLE_OWNER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(INVALID_UPDATE_PRICES_BODY))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Validation failed"))
                .andExpect(jsonPath("$.errors.discountedPrice")
                        .value("Discounted price must be lower than original price"));
        assertThat(listingState(listingId).getDiscountedPrice()).isEqualByComparingTo("5.00");
    }

    @Test
    void updateListing_whenAccessDenied_shouldReturnForbidden() throws Exception {
        // Arrange
        UUID listingId = givenListing(ListingStatus.ACTIVE, FUTURE_EXPIRES_AT);
        doReturn(false).when(merchantServiceClient).canManageBranch(branchId, USER_ID);

        // Act & Assert
        mockMvc.perform(put(API_LISTINGS + "/{listingId}", listingId)
                        .with(authenticatedAs(USER_ID, ROLE_OWNER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(UPDATE_REQUEST_BODY))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(containsString(branchId.toString())));
        assertThat(listingState(listingId).getTitle()).isEqualTo("Yogurt");
    }

    @Test
    void updateListing_whenListingIsMissing_shouldReturnNotFound() throws Exception {
        // Arrange
        UUID listingId = UUID.randomUUID();

        // Act & Assert
        mockMvc.perform(put(API_LISTINGS + "/{listingId}", listingId)
                        .with(authenticatedAs(USER_ID, ROLE_OWNER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(UPDATE_REQUEST_BODY))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Listing not found: " + listingId));
    }

    @ParameterizedTest
    @EnumSource(value = ListingStatus.class, names = {"CANCELLED", "EXPIRED"})
    void updateListing_whenListingStatusIsNotEditable_shouldReturnConflict(ListingStatus status)
            throws Exception {
        // Arrange
        UUID listingId = givenListing(status, FUTURE_EXPIRES_AT);

        // Act & Assert
        mockMvc.perform(put(API_LISTINGS + "/{listingId}", listingId)
                        .with(authenticatedAs(USER_ID, ROLE_OWNER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(UPDATE_REQUEST_BODY))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(containsString(listingId.toString())));
        assertThat(listingState(listingId).getTitle()).isEqualTo("Yogurt");
    }

    @Test
    void updateListing_whenListingIsExpiredByTime_shouldReturnConflict() throws Exception {
        // Arrange
        UUID listingId = givenListing(ListingStatus.ACTIVE, PAST_EXPIRES_AT);

        // Act & Assert
        mockMvc.perform(put(API_LISTINGS + "/{listingId}", listingId)
                        .with(authenticatedAs(USER_ID, ROLE_OWNER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(UPDATE_REQUEST_BODY))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(containsString(listingId.toString())));
    }

    @Test
    void updateListing_whenBranchIsNotOpen_shouldReturnConflict() throws Exception {
        // Arrange
        UUID listingId = givenListing(ListingStatus.ACTIVE, FUTURE_EXPIRES_AT);
        setBranchStatus(BranchStatus.CLOSED);

        // Act & Assert
        mockMvc.perform(put(API_LISTINGS + "/{listingId}", listingId)
                        .with(authenticatedAs(USER_ID, ROLE_OWNER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(UPDATE_REQUEST_BODY))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(containsString(branchId.toString())));
    }

    @Test
    void updateListing_whenMerchantIsNotActive_shouldReturnConflict() throws Exception {
        // Arrange
        UUID listingId = givenListing(ListingStatus.ACTIVE, FUTURE_EXPIRES_AT);
        setMerchantStatus(MerchantStatus.SUSPENDED);

        // Act & Assert
        mockMvc.perform(put(API_LISTINGS + "/{listingId}", listingId)
                        .with(authenticatedAs(USER_ID, ROLE_OWNER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(UPDATE_REQUEST_BODY))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(containsString(merchantId.toString())));
    }

    @ParameterizedTest
    @ValueSource(strings = {ROLE_OWNER, ROLE_STAFF})
    void cancelListing_whenListingIsActive_shouldReturnCancelledListing(String role) throws Exception {
        // Arrange
        UUID listingId = givenListing(ListingStatus.ACTIVE, FUTURE_EXPIRES_AT);

        // Act
        MvcResult result = mockMvc.perform(post(API_LISTINGS + "/{listingId}/cancel", listingId)
                        .with(authenticatedAs(USER_ID, role)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andReturn();

        // Assert
        ListingResponse response = objectMapper.readValue(
                result.getResponse().getContentAsString(), ListingResponse.class);
        assertThat(response.id()).isEqualTo(listingId);
        assertThat(response.status()).isEqualTo(ListingStatus.CANCELLED);
        assertThat(listingState(listingId).getStatus()).isEqualTo(ListingStatus.CANCELLED);
        List<OutboxEvent> events = outboxEvents();
        assertThat(events).singleElement()
                .extracting(OutboxEvent::getAggregateId)
                .isEqualTo(listingId);
        assertThat(events.getFirst().getEventType())
                .isEqualTo(ListingEventType.LISTING_CANCELLED.value());
        verify(merchantServiceClient).canManageBranch(branchId, USER_ID);
    }

    @ParameterizedTest
    @EnumSource(value = ListingStatus.class, names = {"CANCELLED", "EXPIRED"})
    void cancelListing_whenStatusTransitionIsNotAllowed_shouldReturnConflict(ListingStatus status)
            throws Exception {
        // Arrange
        UUID listingId = givenListing(status, FUTURE_EXPIRES_AT);

        // Act & Assert
        mockMvc.perform(post(API_LISTINGS + "/{listingId}/cancel", listingId)
                        .with(authenticatedAs(USER_ID, ROLE_OWNER)))
                .andExpect(status().isConflict())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(containsString(listingId.toString())));
        assertThat(listingState(listingId).getStatus()).isEqualTo(status);
        assertThat(outboxEvents()).isEmpty();
    }

    @Test
    void cancelListing_whenListingIsMissing_shouldReturnNotFound() throws Exception {
        // Arrange
        UUID listingId = UUID.randomUUID();

        // Act & Assert
        mockMvc.perform(post(API_LISTINGS + "/{listingId}/cancel", listingId)
                        .with(authenticatedAs(USER_ID, ROLE_OWNER)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("Listing not found: " + listingId));
    }

    @Test
    void cancelListing_whenAccessDenied_shouldReturnForbidden() throws Exception {
        // Arrange
        UUID listingId = givenListing(ListingStatus.ACTIVE, FUTURE_EXPIRES_AT);
        doReturn(false).when(merchantServiceClient).canManageBranch(branchId, USER_ID);

        // Act & Assert
        mockMvc.perform(post(API_LISTINGS + "/{listingId}/cancel", listingId)
                        .with(authenticatedAs(USER_ID, ROLE_OWNER)))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(containsString(branchId.toString())));
        assertThat(listingState(listingId).getStatus()).isEqualTo(ListingStatus.ACTIVE);
        assertThat(outboxEvents()).isEmpty();
    }

    @Test
    void cancelListing_whenBranchIsClosed_shouldCancelListing() throws Exception {
        // Arrange
        UUID listingId = givenListing(ListingStatus.ACTIVE, FUTURE_EXPIRES_AT);
        setBranchStatus(BranchStatus.CLOSED);

        // Act & Assert
        mockMvc.perform(post(API_LISTINGS + "/{listingId}/cancel", listingId)
                        .with(authenticatedAs(USER_ID, ROLE_OWNER)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(listingState(listingId).getStatus()).isEqualTo(ListingStatus.CANCELLED);
    }

    @Test
    void cancelListing_whenListingIdIsNotUuid_shouldReturnBadRequest() throws Exception {
        // Act & Assert
        mockMvc.perform(post(API_LISTINGS + "/not-a-uuid/cancel")
                        .with(authenticatedAs(USER_ID, ROLE_OWNER)))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
    }

    private MockHttpServletRequestBuilder requestFor(String endpoint) {
        return switch (endpoint) {
            case "getListing" -> get(API_LISTINGS + "/{listingId}", LISTING_ID);
            case "getActiveListings" -> get(API_BRANCHES + "/{branchId}/listings", BRANCH_ID);
            case "manage" -> get(API_BRANCHES + "/{branchId}/listings/manage", BRANCH_ID);
            case "create" -> post(API_BRANCHES + "/{branchId}/listings", BRANCH_ID)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(CREATE_REQUEST_BODY);
            case "update" -> put(API_LISTINGS + "/{listingId}", LISTING_ID)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(UPDATE_REQUEST_BODY);
            case "cancel" -> post(API_LISTINGS + "/{listingId}/cancel", LISTING_ID);
            default -> throw new IllegalArgumentException("Unknown endpoint: " + endpoint);
        };
    }

    private static RequestPostProcessor authenticatedAs(UUID userId, String... roles) {
        return jwt()
                .jwt(builder -> builder
                        .subject(userId.toString())
                        .claim("realm_access", Map.of("roles", List.of(roles))))
                .authorities(new KeycloakJwtConverter());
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

    private UUID givenListing(ListingStatus status, Instant expiresAt) {
        return Objects.requireNonNull(transactionTemplate.execute(tx -> {
            Listing listing = new Listing();
            listing.setBranchId(branchId);
            listing.setTitle("Yogurt");
            listing.setDescription("Natural yogurt near expiry");
            listing.setOriginalPrice(new BigDecimal("10.00"));
            listing.setDiscountedPrice(new BigDecimal("5.00"));
            listing.setInitialQuantity(10);
            listing.setAvailableQuantity(10);
            listing.setExpiresAt(expiresAt);
            listing.setStatus(status);
            return listingRepository.saveAndFlush(listing).getId();
        }));
    }

    private void setCreatedAt(UUID listingId, Instant createdAt) {
        transactionTemplate.executeWithoutResult(tx -> jdbcTemplate.update(
                "UPDATE listing SET created_at = ? WHERE id = ?",
                Timestamp.from(createdAt),
                listingId));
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

    private void cleanDatabase() {
        transactionTemplate.executeWithoutResult(tx -> {
            outboxEventRepository.deleteAll();
            listingRepository.deleteAll();
            branchRepository.deleteAll();
            merchantRepository.deleteAll();
        });
    }
}
