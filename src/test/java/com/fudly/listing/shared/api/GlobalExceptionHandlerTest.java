package com.fudly.listing.shared.api;

import com.fudly.listing.merchant.domain.exception.MerchantServiceBadResponseException;
import com.fudly.listing.merchant.domain.exception.MerchantServiceUnavailableException;
import com.fudly.listing.shared.exception.BadRequestException;
import com.fudly.listing.shared.exception.ConflictException;
import com.fudly.listing.shared.exception.ForbiddenException;
import com.fudly.listing.shared.exception.NotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.context.request.WebRequest;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class GlobalExceptionHandlerTest {
    private static final UUID BRANCH_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void handleBadRequest_whenBadRequestException_shouldReturnBadRequestProblem() {
        // Arrange
        BadRequestException exception = new BadRequestException("Invalid date range") {};

        // Act
        ProblemDetail problem = handler.handleBadRequest(exception);

        // Assert
        assertProblem(problem, HttpStatus.BAD_REQUEST, "Invalid date range");
    }

    @Test
    void handleForbidden_whenForbiddenException_shouldReturnForbiddenProblem() {
        // Arrange
        ForbiddenException exception = new ForbiddenException("Access denied") {};

        // Act
        ProblemDetail problem = handler.handleForbidden(exception);

        // Assert
        assertProblem(problem, HttpStatus.FORBIDDEN, "Access denied");
    }

    @Test
    void handleNotFound_whenNotFoundException_shouldReturnNotFoundProblem() {
        // Arrange
        NotFoundException exception = new NotFoundException("Resource not found") {};

        // Act
        ProblemDetail problem = handler.handleNotFound(exception);

        // Assert
        assertProblem(problem, HttpStatus.NOT_FOUND, "Resource not found");
    }

    @Test
    void handleConflict_whenConflictException_shouldReturnConflictProblem() {
        // Arrange
        ConflictException exception = new ConflictException("Resource already exists") {};

        // Act
        ProblemDetail problem = handler.handleConflict(exception);

        // Assert
        assertProblem(problem, HttpStatus.CONFLICT, "Resource already exists");
    }

    @Test
    void handleMerchantServiceUnavailable_whenException_shouldReturnServiceUnavailableProblem() {
        // Arrange
        MerchantServiceUnavailableException exception = new MerchantServiceUnavailableException(
                BRANCH_ID, USER_ID, new RuntimeException("connection refused"));

        // Act
        ProblemDetail problem = handler.handleMerchantServiceUnavailable(exception);

        // Assert
        assertProblem(problem, HttpStatus.SERVICE_UNAVAILABLE, exception.getMessage());
    }

    @Test
    void handleMerchantServiceBadResponse_whenException_shouldReturnBadGatewayProblem() {
        // Arrange
        MerchantServiceBadResponseException exception = new MerchantServiceBadResponseException(
                BRANCH_ID, USER_ID, new RuntimeException("invalid response"));

        // Act
        ProblemDetail problem = handler.handleMerchantServiceBadResponse(exception);

        // Assert
        assertProblem(problem, HttpStatus.BAD_GATEWAY, exception.getMessage());
    }

    @Test
    void handleOptimisticLock_whenException_shouldReturnConflictProblemWithRetryMessage() {
        // Arrange
        OptimisticLockingFailureException exception = new OptimisticLockingFailureException("version conflict");

        // Act
        ProblemDetail problem = handler.handleOptimisticLock(exception);

        // Assert
        assertProblem(problem, HttpStatus.CONFLICT, "Resource was modified concurrently, retry the request");
    }

    @Test
    void handleAccessDenied_whenAccessDeniedException_shouldRethrowItUnchanged() {
        // Arrange
        AccessDeniedException exception = new AccessDeniedException("Access denied");

        // Act & Assert
        assertThatThrownBy(() -> handler.handleAccessDenied(exception))
                .isSameAs(exception);
    }

    @Test
    void handleAuthentication_whenAuthenticationException_shouldRethrowItUnchanged() {
        // Arrange
        AuthenticationException exception = new BadCredentialsException("Bad credentials");

        // Act & Assert
        assertThatThrownBy(() -> handler.handleAuthentication(exception))
                .isSameAs(exception);
    }

    @Test
    void handleUnexpected_whenUnexpectedException_shouldReturnInternalServerErrorWithoutDetails() {
        // Arrange
        IllegalStateException exception = new IllegalStateException("Database password leaked");

        // Act
        ProblemDetail problem = handler.handleUnexpected(exception);

        // Assert
        assertProblem(problem, HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error");
    }

    @Test
    void handleMethodArgumentNotValid_whenFieldErrorsExist_shouldReturnValidationProblemWithUniqueFieldErrors()
            throws Exception {
        // Arrange
        BindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "query");
        bindingResult.addError(new FieldError("query", "lat", "must not be null"));
        bindingResult.addError(new FieldError("query", "lat", "duplicate message"));
        bindingResult.addError(new FieldError("query", "lng", "must be between -180 and 180"));
        MethodParameter parameter = new MethodParameter(
                String.class.getMethod("substring", int.class, int.class), 0);
        MethodArgumentNotValidException exception =
                new MethodArgumentNotValidException(parameter, bindingResult);
        HttpHeaders headers = new HttpHeaders();
        headers.add("X-Trace-Id", "trace-123");

        // Act
        ResponseEntity<Object> response = handler.handleMethodArgumentNotValid(
                exception, headers, HttpStatus.BAD_REQUEST, mock(WebRequest.class));

        // Assert
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getHeaders().getFirst("X-Trace-Id")).isEqualTo("trace-123");
        ProblemDetail problem = (ProblemDetail) response.getBody();
        assertThat(problem).isNotNull();
        assertProblem(problem, HttpStatus.BAD_REQUEST, "Validation failed");
        assertThat(problem.getProperties()).containsEntry("errors", Map.of(
                "lat", "must not be null",
                "lng", "must be between -180 and 180"));
    }

    private static void assertProblem(ProblemDetail problem, HttpStatus status, String detail) {
        assertThat(problem.getStatus()).isEqualTo(status.value());
        assertThat(problem.getTitle()).isEqualTo(status.getReasonPhrase());
        assertThat(problem.getDetail()).isEqualTo(detail);
    }
}
