package com.fudly.listing.branch.application;

import com.fudly.common.merchant.BranchStatus;
import com.fudly.common.merchant.BranchUpsertedEvent;
import com.fudly.listing.branch.application.dto.BranchDetailsQuery;
import com.fudly.listing.branch.application.dto.BranchDetailsResponse;
import com.fudly.listing.branch.application.dto.NearbyBranchResponse;
import com.fudly.listing.branch.application.dto.NearbyBranchesQuery;
import com.fudly.listing.branch.application.mapper.BranchMapper;
import com.fudly.listing.branch.domain.exception.BranchNotFoundException;
import com.fudly.listing.branch.domain.model.Branch;
import com.fudly.listing.branch.domain.model.WeeklyOpeningSchedule.OpeningState;
import com.fudly.listing.branch.domain.repository.BranchRepository;
import com.fudly.listing.branch.domain.repository.projection.BranchDetailsProjection;
import com.fudly.listing.branch.domain.repository.projection.NearbyBranchProjection;
import com.fudly.listing.branch.infrastructure.kafka.mapper.BranchEventMapper;
import com.fudly.listing.config.AppProperties;
import com.fudly.listing.merchant.domain.model.Merchant;
import com.fudly.listing.merchant.domain.repository.MerchantRepository;
import com.fudly.listing.shared.dto.PageResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class BranchServiceTest {
    private static final UUID BRANCH_ID = UUID.randomUUID();
    private static final UUID MERCHANT_ID = UUID.randomUUID();
    private static final double LATITUDE = 41.311;
    private static final double LONGITUDE = 69.24;
    private static final int CONFIGURED_DEFAULT_RADIUS_METERS = 4_321;
    private static final int RADIUS_METERS = 5_000;
    private static final Instant NOW = Instant.parse("2026-12-19T12:00:00Z");
    private static final String TIMEZONE = "Asia/Tashkent";
    private static final String OPEN_SATURDAY_HOURS_JSON = """
            [{"dayOfWeek":"SATURDAY","opensAt":"08:00","closesAt":"18:00"}]
            """;
    private static final String CLOSED_SATURDAY_HOURS_JSON = """
            [{"dayOfWeek":"SATURDAY","opensAt":"08:00","closesAt":"12:00"}]
            """;
    private static final OffsetDateTime SATURDAY_CLOSING = OffsetDateTime.parse("2026-12-19T18:00:00+05:00");

    @Mock
    private BranchRepository branchRepository;
    @Mock
    private MerchantRepository merchantRepository;
    @Mock
    private BranchEventMapper branchEventMapper;
    @Mock
    private BranchMapper branchMapper;
    @Mock
    private Clock clock;
    @Mock
    private AppProperties appProperties;
    @Spy
    private ObjectMapper objectMapper = JsonMapper.builder().build();

    @InjectMocks
    private BranchService branchService;

    @Test
    void upsert_whenBranchIsNew_shouldCreateBranchWithMerchantAndSave() {
        // Arrange
        BranchUpsertedEvent event = branchEvent("123 Main Street");
        Merchant merchant = merchant();
        doReturn(Optional.empty()).when(branchRepository).findById(BRANCH_ID);
        doReturn(merchant).when(merchantRepository).getReferenceById(MERCHANT_ID);
        doAnswer(invocation -> {
            Branch branch = invocation.getArgument(1);
            branch.setId(event.branchId());
            branch.setAddress(event.address());
            return null;
        }).when(branchEventMapper).updateEntity(eq(event), any(Branch.class));

        // Act
        branchService.upsert(event);

        // Assert
        ArgumentCaptor<Branch> updatedCaptor = ArgumentCaptor.forClass(Branch.class);
        verify(branchEventMapper).updateEntity(eq(event), updatedCaptor.capture());
        ArgumentCaptor<Branch> savedCaptor = ArgumentCaptor.forClass(Branch.class);
        verify(branchRepository).save(savedCaptor.capture());
        verify(branchRepository).findById(BRANCH_ID);
        verify(merchantRepository).getReferenceById(MERCHANT_ID);
        assertThat(savedCaptor.getValue()).isSameAs(updatedCaptor.getValue());
        assertThat(savedCaptor.getValue().getId()).isEqualTo(BRANCH_ID);
        assertThat(savedCaptor.getValue().getAddress()).isEqualTo("123 Main Street");
        assertThat(savedCaptor.getValue().getMerchant()).isSameAs(merchant);
    }

    @Test
    void upsert_whenBranchExists_shouldUpdateExistingBranchAndSave() {
        // Arrange
        BranchUpsertedEvent event = branchEvent("456 Oak Avenue");
        Branch existing = new Branch();
        existing.setId(BRANCH_ID);
        existing.setAddress("123 Main Street");
        Merchant merchant = merchant();
        doReturn(Optional.of(existing)).when(branchRepository).findById(BRANCH_ID);
        doReturn(merchant).when(merchantRepository).getReferenceById(MERCHANT_ID);
        doAnswer(invocation -> {
            Branch branch = invocation.getArgument(1);
            branch.setAddress(event.address());
            return null;
        }).when(branchEventMapper).updateEntity(eq(event), any(Branch.class));

        // Act
        branchService.upsert(event);

        // Assert
        ArgumentCaptor<Branch> updatedCaptor = ArgumentCaptor.forClass(Branch.class);
        verify(branchEventMapper).updateEntity(eq(event), updatedCaptor.capture());
        ArgumentCaptor<Branch> savedCaptor = ArgumentCaptor.forClass(Branch.class);
        verify(branchRepository).save(savedCaptor.capture());
        verify(branchRepository).findById(BRANCH_ID);
        verify(merchantRepository).getReferenceById(MERCHANT_ID);
        assertThat(updatedCaptor.getValue()).isSameAs(existing);
        assertThat(savedCaptor.getValue()).isSameAs(existing);
        assertThat(savedCaptor.getValue().getAddress()).isEqualTo("456 Oak Avenue");
        assertThat(savedCaptor.getValue().getMerchant()).isSameAs(merchant);
    }

    @Test
    void getNearbyBranches_whenRadiusNotSpecified_shouldUseDefaultRadiusFromPropertiesAndCurrentTime() {
        // Arrange
        Pageable pageable = PageRequest.of(0, 20);
        doReturn(NOW).when(clock).instant();
        doReturn(new AppProperties.Branch(new AppProperties.Branch.Nearby(CONFIGURED_DEFAULT_RADIUS_METERS)))
                .when(appProperties).branch();
        Page<NearbyBranchProjection> emptyPage = new PageImpl<>(List.of(), pageable, 0);
        doReturn(emptyPage)
                .when(branchRepository)
                .findNearby(LATITUDE, LONGITUDE, CONFIGURED_DEFAULT_RADIUS_METERS, NOW, pageable);

        // Act
        PageResponse<NearbyBranchResponse> response = branchService.getNearbyBranches(query(null), pageable);

        // Assert
        verify(branchRepository).findNearby(LATITUDE, LONGITUDE, CONFIGURED_DEFAULT_RADIUS_METERS, NOW, pageable);
        verify(appProperties).branch();
        verifyNoInteractions(branchMapper);
        assertThat(response.content()).isEmpty();
        assertThat(response.page()).isZero();
        assertThat(response.size()).isEqualTo(20);
        assertThat(response.totalElements()).isZero();
        assertThat(response.totalPages()).isZero();
    }

    @Test
    void getNearbyBranches_whenRadiusSpecified_shouldUseGivenRadiusWithoutDefault() {
        // Arrange
        Pageable pageable = PageRequest.of(0, 20);
        int radiusMeters = 10_000;
        doReturn(NOW).when(clock).instant();
        Page<NearbyBranchProjection> emptyPage = new PageImpl<>(List.of(), pageable, 0);
        doReturn(emptyPage).when(branchRepository).findNearby(LATITUDE, LONGITUDE, radiusMeters, NOW, pageable);

        // Act
        PageResponse<NearbyBranchResponse> response = branchService.getNearbyBranches(query(radiusMeters), pageable);

        // Assert
        verify(branchRepository).findNearby(LATITUDE, LONGITUDE, radiusMeters, NOW, pageable);
        verifyNoInteractions(appProperties);
        assertThat(response.content()).isEmpty();
    }

    @Test
    void getNearbyBranches_whenBranchesFound_shouldMapEachRowAndReturnPageMetadata() {
        // Arrange
        UUID secondBranchId = UUID.randomUUID();
        Pageable pageable = PageRequest.of(0, 2);
        doReturn(NOW).when(clock).instant();
        NearbyBranchProjection firstProjection = nearbyProjection(BRANCH_ID, true, null);
        NearbyBranchProjection secondProjection = nearbyProjection(secondBranchId, true, null);
        NearbyBranchResponse firstResponse = nearbyResponse(BRANCH_ID);
        NearbyBranchResponse secondResponse = nearbyResponse(secondBranchId);
        Page<NearbyBranchProjection> page =
                new PageImpl<>(List.of(firstProjection, secondProjection), pageable, 5);
        doReturn(page).when(branchRepository).findNearby(LATITUDE, LONGITUDE, RADIUS_METERS, NOW, pageable);
        doReturn(firstResponse).when(branchMapper).toNearbyResponse(eq(firstProjection), any(OpeningState.class));
        doReturn(secondResponse).when(branchMapper).toNearbyResponse(eq(secondProjection), any(OpeningState.class));

        // Act
        PageResponse<NearbyBranchResponse> response = branchService.getNearbyBranches(query(RADIUS_METERS), pageable);

        // Assert
        assertThat(response.content()).containsExactly(firstResponse, secondResponse);
        assertThat(response.page()).isZero();
        assertThat(response.size()).isEqualTo(2);
        assertThat(response.totalElements()).isEqualTo(5);
        assertThat(response.totalPages()).isEqualTo(3);
        ArgumentCaptor<NearbyBranchProjection> projectionCaptor = ArgumentCaptor.forClass(NearbyBranchProjection.class);
        verify(branchMapper, times(2))
                .toNearbyResponse(projectionCaptor.capture(), any(OpeningState.class));
        assertThat(projectionCaptor.getAllValues()).containsExactly(firstProjection, secondProjection);
    }

    @Test
    void getNearbyBranches_whenScheduleIsOpenNow_shouldPassOpenStateWithClosingTimeToMapper() {
        // Arrange
        doReturn(NOW).when(clock).instant();
        NearbyBranchProjection projection = nearbyProjection(BRANCH_ID, false, OPEN_SATURDAY_HOURS_JSON);
        Pageable pageable = PageRequest.of(0, 20);
        Page<NearbyBranchProjection> page = new PageImpl<>(List.of(projection), pageable, 1);
        doReturn(page)
                .when(branchRepository)
                .findNearby(LATITUDE, LONGITUDE, RADIUS_METERS, NOW, pageable);
        NearbyBranchResponse expectedResponse = nearbyResponse(BRANCH_ID);
        doReturn(expectedResponse).when(branchMapper).toNearbyResponse(eq(projection), any(OpeningState.class));

        // Act
        PageResponse<NearbyBranchResponse> response = branchService.getNearbyBranches(query(RADIUS_METERS), pageable);

        // Assert
        assertThat(response.content()).containsExactly(expectedResponse);
        ArgumentCaptor<OpeningState> stateCaptor = ArgumentCaptor.forClass(OpeningState.class);
        verify(branchMapper).toNearbyResponse(eq(projection), stateCaptor.capture());
        assertThat(stateCaptor.getValue()).isEqualTo(new OpeningState(true, SATURDAY_CLOSING));
    }

    @Test
    void getNearbyBranches_whenScheduleIsClosedNow_shouldPassClosedStateToMapper() {
        // Arrange
        doReturn(NOW).when(clock).instant();
        NearbyBranchProjection projection =
                nearbyProjection(BRANCH_ID, false, CLOSED_SATURDAY_HOURS_JSON);
        Pageable pageable = PageRequest.of(0, 20);
        Page<NearbyBranchProjection> page = new PageImpl<>(List.of(projection), pageable, 1);
        doReturn(page).when(branchRepository).findNearby(LATITUDE, LONGITUDE, RADIUS_METERS, NOW, pageable);
        NearbyBranchResponse expectedResponse = nearbyResponse(BRANCH_ID);
        doReturn(expectedResponse).when(branchMapper).toNearbyResponse(eq(projection), any(OpeningState.class));

        // Act
        PageResponse<NearbyBranchResponse> response = branchService.getNearbyBranches(query(RADIUS_METERS), pageable);

        // Assert
        assertThat(response.content()).containsExactly(expectedResponse);
        ArgumentCaptor<OpeningState> stateCaptor = ArgumentCaptor.forClass(OpeningState.class);
        verify(branchMapper).toNearbyResponse(eq(projection), stateCaptor.capture());
        assertThat(stateCaptor.getValue()).isEqualTo(new OpeningState(false, null));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "[]")
    void getNearbyBranches_whenScheduleIsUnknown_shouldPassUndefinedOpeningStateToMapper(
            String openingHoursJson) {
        // Arrange
        doReturn(NOW).when(clock).instant();
        NearbyBranchProjection projection = nearbyProjection(BRANCH_ID, false, openingHoursJson);
        Pageable pageable = PageRequest.of(0, 20);
        Page<NearbyBranchProjection> page = new PageImpl<>(List.of(projection), pageable, 1);
        doReturn(page)
                .when(branchRepository)
                .findNearby(LATITUDE, LONGITUDE, RADIUS_METERS, NOW, pageable);
        NearbyBranchResponse expectedResponse = nearbyResponse(BRANCH_ID);
        doReturn(expectedResponse).when(branchMapper).toNearbyResponse(eq(projection), any(OpeningState.class));

        // Act
        PageResponse<NearbyBranchResponse> response = branchService.getNearbyBranches(query(RADIUS_METERS), pageable);

        // Assert
        assertThat(response.content()).containsExactly(expectedResponse);
        ArgumentCaptor<OpeningState> stateCaptor = ArgumentCaptor.forClass(OpeningState.class);
        verify(branchMapper).toNearbyResponse(eq(projection), stateCaptor.capture());
        assertThat(stateCaptor.getValue()).isEqualTo(new OpeningState(null, null));
    }

    @Test
    void getNearbyBranches_whenOpen24x7_shouldPassAlwaysOpenStateWithoutClosingTimeToMapper() {
        // Arrange
        doReturn(NOW).when(clock).instant();
        NearbyBranchProjection projection = nearbyProjection(BRANCH_ID, true, null);
        Pageable pageable = PageRequest.of(0, 20);
        Page<NearbyBranchProjection> page = new PageImpl<>(List.of(projection), pageable, 1);
        doReturn(page).when(branchRepository).findNearby(LATITUDE, LONGITUDE, RADIUS_METERS, NOW, pageable);
        NearbyBranchResponse expectedResponse = nearbyResponse(BRANCH_ID);
        doReturn(expectedResponse).when(branchMapper).toNearbyResponse(eq(projection), any(OpeningState.class));

        // Act
        PageResponse<NearbyBranchResponse> response = branchService.getNearbyBranches(query(RADIUS_METERS), pageable);

        // Assert
        assertThat(response.content()).containsExactly(expectedResponse);
        ArgumentCaptor<OpeningState> stateCaptor = ArgumentCaptor.forClass(OpeningState.class);
        verify(branchMapper).toNearbyResponse(eq(projection), stateCaptor.capture());
        assertThat(stateCaptor.getValue()).isEqualTo(new OpeningState(true, null));
    }

    @Test
    void getBranchById_whenBranchIsVisible_shouldReturnMappedDetailsWithDistanceAndOpenState() {
        // Arrange
        doReturn(NOW).when(clock).instant();
        BranchDetailsQuery query = detailsQuery(LATITUDE, LONGITUDE);
        BranchDetailsProjection projection = new BranchDetailsProjection(
                BRANCH_ID, "Starbucks", "123 Main Street", 120L, false, TIMEZONE,
                OPEN_SATURDAY_HOURS_JSON);
        BranchDetailsResponse expectedResponse = detailsResponse(120L);
        doReturn(Optional.of(projection)).when(branchRepository).findVisibleDetailsById(BRANCH_ID, LATITUDE, LONGITUDE);
        doReturn(expectedResponse).when(branchMapper).toDetailsResponse(eq(projection), any(OpeningState.class));

        // Act
        BranchDetailsResponse response = branchService.getBranchById(BRANCH_ID, query);

        // Assert
        assertThat(response).isSameAs(expectedResponse);
        ArgumentCaptor<OpeningState> stateCaptor = ArgumentCaptor.forClass(OpeningState.class);
        verify(branchMapper).toDetailsResponse(eq(projection), stateCaptor.capture());
        assertThat(stateCaptor.getValue()).isEqualTo(new OpeningState(true, SATURDAY_CLOSING));
        verify(branchRepository).findVisibleDetailsById(BRANCH_ID, LATITUDE, LONGITUDE);
    }

    @Test
    void getBranchById_whenCoordinatesAreMissing_shouldReturnDetailsWithNullDistanceAndOpenState() {
        // Arrange
        doReturn(NOW).when(clock).instant();
        BranchDetailsQuery query = detailsQuery(null, null);
        BranchDetailsProjection projection = new BranchDetailsProjection(
                BRANCH_ID, "Starbucks", "123 Main Street", null, true, TIMEZONE, null);
        BranchDetailsResponse expectedResponse = detailsResponse(null);
        doReturn(Optional.of(projection)).when(branchRepository).findVisibleDetailsById(BRANCH_ID, null, null);
        doReturn(expectedResponse).when(branchMapper).toDetailsResponse(eq(projection), any(OpeningState.class));

        // Act
        BranchDetailsResponse response = branchService.getBranchById(BRANCH_ID, query);

        // Assert
        assertThat(response).isSameAs(expectedResponse);
        assertThat(response.distanceMeters()).isNull();
        ArgumentCaptor<OpeningState> stateCaptor = ArgumentCaptor.forClass(OpeningState.class);
        verify(branchMapper).toDetailsResponse(eq(projection), stateCaptor.capture());
        assertThat(stateCaptor.getValue()).isEqualTo(new OpeningState(true, null));
        verify(branchRepository).findVisibleDetailsById(BRANCH_ID, null, null);
    }

    @Test
    void getBranchById_whenScheduleIsClosedNow_shouldPassClosedStateToMapper() {
        // Arrange
        doReturn(NOW).when(clock).instant();
        BranchDetailsQuery query = detailsQuery(null, null);
        BranchDetailsProjection projection = new BranchDetailsProjection(
                BRANCH_ID, "Starbucks", "123 Main Street", 120L, false, TIMEZONE,
                CLOSED_SATURDAY_HOURS_JSON);
        BranchDetailsResponse expectedResponse = detailsResponse(120L);
        doReturn(Optional.of(projection)).when(branchRepository).findVisibleDetailsById(BRANCH_ID, null, null);
        doReturn(expectedResponse).when(branchMapper).toDetailsResponse(eq(projection), any(OpeningState.class));

        // Act
        BranchDetailsResponse response = branchService.getBranchById(BRANCH_ID, query);

        // Assert
        assertThat(response).isSameAs(expectedResponse);
        ArgumentCaptor<OpeningState> stateCaptor = ArgumentCaptor.forClass(OpeningState.class);
        verify(branchMapper).toDetailsResponse(eq(projection), stateCaptor.capture());
        assertThat(stateCaptor.getValue()).isEqualTo(new OpeningState(false, null));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "[]")
    void getBranchById_whenScheduleIsUnknown_shouldPassUndefinedOpeningStateToMapper(
            String openingHoursJson) {
        // Arrange
        doReturn(NOW).when(clock).instant();
        BranchDetailsQuery query = detailsQuery(null, null);
        BranchDetailsProjection projection = new BranchDetailsProjection(
                BRANCH_ID, "Starbucks", "123 Main Street", 120L, false, TIMEZONE, openingHoursJson);
        BranchDetailsResponse expectedResponse = detailsResponse(120L);
        doReturn(Optional.of(projection)).when(branchRepository).findVisibleDetailsById(BRANCH_ID, null, null);
        doReturn(expectedResponse).when(branchMapper).toDetailsResponse(eq(projection), any(OpeningState.class));

        // Act
        BranchDetailsResponse response = branchService.getBranchById(BRANCH_ID, query);

        // Assert
        assertThat(response).isSameAs(expectedResponse);
        ArgumentCaptor<OpeningState> stateCaptor = ArgumentCaptor.forClass(OpeningState.class);
        verify(branchMapper).toDetailsResponse(eq(projection), stateCaptor.capture());
        assertThat(stateCaptor.getValue()).isEqualTo(new OpeningState(null, null));
    }

    @Test
    void getBranchById_whenOpen24x7_shouldPassAlwaysOpenStateWithoutClosingTimeToMapper() {
        // Arrange
        doReturn(NOW).when(clock).instant();
        BranchDetailsQuery query = detailsQuery(null, null);
        BranchDetailsProjection projection = new BranchDetailsProjection(
                BRANCH_ID, "Starbucks", "123 Main Street", 120L, true, TIMEZONE, null);
        BranchDetailsResponse expectedResponse = detailsResponse(120L);
        doReturn(Optional.of(projection)).when(branchRepository).findVisibleDetailsById(BRANCH_ID, null, null);
        doReturn(expectedResponse).when(branchMapper).toDetailsResponse(eq(projection), any(OpeningState.class));

        // Act
        BranchDetailsResponse response = branchService.getBranchById(BRANCH_ID, query);

        // Assert
        assertThat(response).isSameAs(expectedResponse);
        ArgumentCaptor<OpeningState> stateCaptor = ArgumentCaptor.forClass(OpeningState.class);
        verify(branchMapper).toDetailsResponse(eq(projection), stateCaptor.capture());
        assertThat(stateCaptor.getValue()).isEqualTo(new OpeningState(true, null));
    }

    @Test
    void getBranchById_whenBranchIsNotVisible_shouldThrowBranchNotFoundException() {
        // Arrange
        BranchDetailsQuery query = detailsQuery(null, null);
        doReturn(Optional.empty())
                .when(branchRepository)
                .findVisibleDetailsById(BRANCH_ID, null, null);

        // Act & Assert
        assertThatThrownBy(() -> branchService.getBranchById(BRANCH_ID, query))
                .isInstanceOf(BranchNotFoundException.class)
                .hasMessageContaining(BRANCH_ID.toString());
        verify(branchRepository).findVisibleDetailsById(BRANCH_ID, null, null);
        verifyNoInteractions(branchMapper);
    }

    private static BranchUpsertedEvent branchEvent(String address) {
        return new BranchUpsertedEvent(
                BRANCH_ID, MERCHANT_ID, address, LATITUDE, LONGITUDE, TIMEZONE, false, List.of(),
                BranchStatus.OPEN);
    }

    private static Merchant merchant() {
        Merchant merchant = new Merchant();
        merchant.setId(MERCHANT_ID);
        merchant.setName("Starbucks");
        return merchant;
    }

    private static BranchDetailsQuery detailsQuery(Double lat, Double lng) {
        BranchDetailsQuery query = new BranchDetailsQuery();
        query.setLat(lat);
        query.setLng(lng);
        return query;
    }

    private static NearbyBranchesQuery query(Integer radiusMeters) {
        NearbyBranchesQuery query = new NearbyBranchesQuery();
        query.setLat(LATITUDE);
        query.setLng(LONGITUDE);
        query.setRadiusMeters(radiusMeters);
        return query;
    }

    private static NearbyBranchProjection nearbyProjection(
            UUID branchId, boolean open24x7, String openingHoursJson) {
        return new NearbyBranchProjection(
                branchId, "Starbucks", "123 Main Street", LATITUDE, LONGITUDE, 120L, 3L, 50,
                open24x7, TIMEZONE, openingHoursJson);
    }

    private static NearbyBranchResponse nearbyResponse(UUID branchId) {
        return new NearbyBranchResponse(
                branchId, "Starbucks", "123 Main Street", LATITUDE, LONGITUDE, 120L, 3L, 50,
                false, true, SATURDAY_CLOSING);
    }

    private static BranchDetailsResponse detailsResponse(Long distanceMeters) {
        return new BranchDetailsResponse(
                BRANCH_ID, "Starbucks", "123 Main Street", distanceMeters, false, true,
                SATURDAY_CLOSING);
    }
}
