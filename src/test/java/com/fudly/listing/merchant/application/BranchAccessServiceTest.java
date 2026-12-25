package com.fudly.listing.merchant.application;

import com.fudly.listing.merchant.domain.exception.BranchAccessDeniedException;
import com.fudly.listing.merchant.domain.exception.MerchantServiceBadResponseException;
import com.fudly.listing.merchant.domain.exception.MerchantServiceUnavailableException;
import com.fudly.listing.merchant.infrastructure.client.MerchantServiceClient;
import feign.FeignException;
import feign.Request;
import feign.RetryableException;
import feign.codec.DecodeException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class BranchAccessServiceTest {
    private static final UUID BRANCH_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();

    @Mock
    private MerchantServiceClient merchantServiceClient;

    @InjectMocks
    private BranchAccessService branchAccessService;

    @Test
    void assertCanManageBranch_whenAccessGranted_shouldNotThrow() {
        // Arrange
        doReturn(true).when(merchantServiceClient).canManageBranch(BRANCH_ID, USER_ID);

        // Act & Assert
        assertThatCode(() -> branchAccessService.assertCanManageBranch(BRANCH_ID, USER_ID))
                .doesNotThrowAnyException();
        verify(merchantServiceClient).canManageBranch(BRANCH_ID, USER_ID);
    }

    @Test
    void assertCanManageBranch_whenAccessDenied_shouldThrowBranchAccessDeniedException() {
        // Arrange
        doReturn(false).when(merchantServiceClient).canManageBranch(BRANCH_ID, USER_ID);

        // Act & Assert
        assertThatThrownBy(() -> branchAccessService.assertCanManageBranch(BRANCH_ID, USER_ID))
                .isInstanceOf(BranchAccessDeniedException.class)
                .hasMessageContaining(BRANCH_ID.toString())
                .hasMessageContaining(USER_ID.toString());
    }

    @Test
    void assertCanManageBranch_whenMerchantServiceTimesOut_shouldThrowMerchantServiceUnavailableException() {
        // Arrange
        RetryableException error = new RetryableException(
                -1, "Read timed out", Request.HttpMethod.GET, null, (Long) null, request());
        doThrow(error).when(merchantServiceClient).canManageBranch(BRANCH_ID, USER_ID);

        // Act & Assert
        assertThatThrownBy(() -> branchAccessService.assertCanManageBranch(BRANCH_ID, USER_ID))
                .isInstanceOf(MerchantServiceUnavailableException.class)
                .hasCause(error)
                .hasMessageContaining(BRANCH_ID.toString())
                .hasMessageContaining(USER_ID.toString());
    }

    @Test
    void assertCanManageBranch_whenMerchantServiceReturnsServerError_shouldThrowMerchantServiceUnavailableException() {
        // Arrange
        FeignException error = new FeignException.FeignServerException(
                500, "Internal Server Error", request(), null, Map.of());
        doThrow(error).when(merchantServiceClient).canManageBranch(BRANCH_ID, USER_ID);

        // Act & Assert
        assertThatThrownBy(() -> branchAccessService.assertCanManageBranch(BRANCH_ID, USER_ID))
                .isInstanceOf(MerchantServiceUnavailableException.class)
                .hasCause(error)
                .hasMessageContaining(BRANCH_ID.toString())
                .hasMessageContaining(USER_ID.toString());
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 499})
    void assertCanManageBranch_whenMerchantServiceReturnsClientError_shouldThrowMerchantServiceBadResponseException(
            int status) {
        // Arrange
        FeignException error = new FeignException.FeignClientException(status, "Client Error", request(), null, Map.of());
        doThrow(error).when(merchantServiceClient).canManageBranch(BRANCH_ID, USER_ID);

        // Act & Assert
        assertThatThrownBy(() -> branchAccessService.assertCanManageBranch(BRANCH_ID, USER_ID))
                .isInstanceOf(MerchantServiceBadResponseException.class)
                .hasCause(error)
                .hasMessageContaining(BRANCH_ID.toString())
                .hasMessageContaining(USER_ID.toString());
    }

    @Test
    void assertCanManageBranch_whenMerchantServiceReturnsStatusBelowClientErrorRange_shouldThrowMerchantServiceUnavailableException() {
        // Arrange
        FeignException error = new FeignException.FeignClientException(
                399, "Unexpected status", request(), null, Map.of());
        doThrow(error).when(merchantServiceClient).canManageBranch(BRANCH_ID, USER_ID);

        // Act & Assert
        assertThatThrownBy(() -> branchAccessService.assertCanManageBranch(BRANCH_ID, USER_ID))
                .isInstanceOf(MerchantServiceUnavailableException.class)
                .hasCause(error)
                .hasMessageContaining(BRANCH_ID.toString())
                .hasMessageContaining(USER_ID.toString());
    }

    @Test
    void assertCanManageBranch_whenMerchantServiceResponseCannotBeDecoded_shouldThrowMerchantServiceBadResponseException() {
        // Arrange
        DecodeException error = new DecodeException(
                200, "Cannot decode response", request(), new IllegalStateException("decode failed"));
        doThrow(error).when(merchantServiceClient).canManageBranch(BRANCH_ID, USER_ID);

        // Act & Assert
        assertThatThrownBy(() -> branchAccessService.assertCanManageBranch(BRANCH_ID, USER_ID))
                .isInstanceOf(MerchantServiceBadResponseException.class)
                .hasCause(error)
                .hasMessageContaining(BRANCH_ID.toString())
                .hasMessageContaining(USER_ID.toString());
    }

    @Test
    void assertCanManageBranch_whenClientThrowsUnexpectedException_shouldPropagateItUnchanged() {
        // Arrange
        IllegalStateException error = new IllegalStateException("Unexpected failure");
        doThrow(error).when(merchantServiceClient).canManageBranch(BRANCH_ID, USER_ID);

        // Act & Assert
        assertThatThrownBy(() -> branchAccessService.assertCanManageBranch(BRANCH_ID, USER_ID))
                .isSameAs(error);
    }

    private Request request() {
        return Request.create(
                Request.HttpMethod.GET,
                "/api/v1/internal/branches/" + BRANCH_ID + "/access",
                Map.of(),
                new byte[0],
                StandardCharsets.UTF_8,
                null);
    }
}
