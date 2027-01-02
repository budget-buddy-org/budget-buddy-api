package com.budget.buddy.api.base;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.budget.buddy.api.base.exception.ValidationException;
import com.budget.buddy.contracts.generated.model.FieldError;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Path;
import java.net.URI;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;

@ExtendWith(MockitoExtension.class)
class GlobalExceptionHandlerTest {
  private static final URI INSTANCE = URI.create("/v1/categories");
  private final ServletWebRequest request =
      new ServletWebRequest(new MockHttpServletRequest("GET", INSTANCE.getPath()));
  @InjectMocks private GlobalExceptionHandler handler;

  @Test
  @ExtendWith(OutputCaptureExtension.class)
  void should_LogFailureLocationsWithoutPrivateDetails(CapturedOutput output) {
    var failure = new IllegalArgumentException("private-input", new Exception("private-cause"));
    failure.addSuppressed(new Exception("private-suppressed"));
    failure.setStackTrace(
        new StackTraceElement[] {
          new StackTraceElement("ExampleService", "save", "ExampleService.java", 42)
        });

    handler.handleAccessDenied(new AccessDeniedException("private-access"), request);
    handler.handleAuthentication(new BadCredentialsException("private-token"), request);
    handler.handleUnsupported(new UnsupportedOperationException("private-operation"), request);
    handler.handleUnexpected(failure, request);

    assertThat(output.getAll())
        .contains(
            "Access denied: AccessDeniedException",
            "Authentication failed: BadCredentialsException",
            "Unsupported operation: UnsupportedOperationException",
            "Unhandled exception: java.lang.IllegalArgumentException",
            "ExampleService.save(ExampleService.java:42)")
        .doesNotContain("private-");
  }

  private static ProblemDetail assertProblem(ResponseEntity<Object> response, HttpStatus status) {
    assertThat(response).isNotNull();
    assertThat(response.getStatusCode()).isEqualTo(status);
    assertThat(response.getBody()).isInstanceOf(ProblemDetail.class);
    var problem = (ProblemDetail) response.getBody();
    assertThat(problem)
        .returns(URI.create("about:blank"), ProblemDetail::getType)
        .returns(status.value(), ProblemDetail::getStatus)
        .returns(status.getReasonPhrase(), ProblemDetail::getTitle)
        .returns(INSTANCE, ProblemDetail::getInstance);
    return problem;
  }

  @Nested
  class Validation {
    @Test
    void should_ReturnFieldErrors_When_RequestBodyIsInvalid(
        @Mock MethodArgumentNotValidException ex) {
      // Given
      var binding = new BeanPropertyBindingResult(new Object(), "body");
      binding.addError(new org.springframework.validation.FieldError("body", "name", "required"));
      when(ex.getBindingResult()).thenReturn(binding);

      // When
      var response =
          handler.handleMethodArgumentNotValid(
              ex, HttpHeaders.EMPTY, HttpStatus.BAD_REQUEST, request);

      // Then
      assertThat(assertProblem(response, HttpStatus.BAD_REQUEST).getProperties())
          .containsEntry("errors", List.of(new FieldError("name", "required")));
    }

    @Test
    void should_ReportAllViolations_When_ConstraintsFail(
        @Mock ConstraintViolation<?> first, @Mock ConstraintViolation<?> second, @Mock Path path) {
      // Given
      when(first.getPropertyPath()).thenReturn(path);
      when(path.toString()).thenReturn("size");
      when(first.getMessage()).thenReturn("too large");
      when(second.getMessage()).thenReturn("invalid");
      var ex = new ConstraintViolationException(Set.of(first, second));

      // When
      var response = handler.handleConstraintViolation(ex, request);

      // Then
      assertThat(assertProblem(response, HttpStatus.BAD_REQUEST).getProperties().get("errors"))
          .asInstanceOf(InstanceOfAssertFactories.list(FieldError.class))
          .containsExactlyInAnyOrder(
              new FieldError("size", "too large"), new FieldError("null", "invalid"));
    }

    @Test
    void should_OmitErrors_When_NoFieldIsAffected() {
      // Given
      var ex = new ConstraintViolationException(Set.of());

      // When
      var response = handler.handleConstraintViolation(ex, request);

      // Then
      assertThat(assertProblem(response, HttpStatus.BAD_REQUEST).getProperties()).isNull();
    }

    @Test
    void should_ExposeSafeDetail_When_DomainValidationFails() {
      // Given
      var ex = new ValidationException("Unknown category");

      // When
      var response = handler.handleValidation(ex, request);

      // Then
      assertThat(assertProblem(response, HttpStatus.BAD_REQUEST).getDetail())
          .isEqualTo("Unknown category");
    }

    @Test
    void should_Return400_When_DateCannotBeParsed() {
      // Given
      var ex = new DateTimeParseException("parse failed", "private input", 0);

      // When
      var response = handler.handleDateTimeParse(ex, request);

      // Then
      assertThat(assertProblem(response, HttpStatus.BAD_REQUEST).getDetail())
          .isEqualTo("Invalid date or time value");
    }
  }

  @Nested
  class ReadRequestBody {
    private HttpMessageNotReadableException unreadable(Throwable cause) {
      return new HttpMessageNotReadableException(
          "private input", cause, new MockHttpInputMessage(new byte[0]));
    }

    @Test
    void should_IdentifyUnknownField_When_PropertyIsUnrecognized(
        @Mock UnrecognizedPropertyException cause) throws Exception {
      // Given
      when(cause.getPropertyName()).thenReturn("extra");
      var ex = unreadable(cause);

      // When
      var response = handler.handleException(ex, request);

      // Then
      assertThat(assertProblem(response, HttpStatus.BAD_REQUEST).getProperties())
          .containsEntry("errors", List.of(new FieldError("extra", "unknown field")));
    }

    @Test
    void should_IncludeArrayIndex_When_NestedValueIsInvalid(@Mock MismatchedInputException cause)
        throws Exception {
      // Given
      when(cause.getPath())
          .thenReturn(
              List.of(
                  new JacksonException.Reference(String.class, "amount"),
                  new JacksonException.Reference(String.class, 0)));
      var ex = unreadable(cause);

      // When
      var response = handler.handleException(ex, request);

      // Then
      assertThat(assertProblem(response, HttpStatus.BAD_REQUEST).getProperties())
          .containsEntry("errors", List.of(new FieldError("amount.[0]", "invalid value")));
    }

    @Test
    void should_UseFallbackField_When_PathIsEmpty(@Mock MismatchedInputException cause)
        throws Exception {
      // Given
      var ex = unreadable(cause);

      // When
      var response = handler.handleException(ex, request);

      // Then
      assertThat(assertProblem(response, HttpStatus.BAD_REQUEST).getProperties())
          .containsEntry("errors", List.of(new FieldError("null", "invalid value")));
    }

    @Test
    void should_UseMvcDetail_When_JsonIsMalformed() throws Exception {
      // Given
      var ex =
          new HttpMessageNotReadableException(
              "private input", new MockHttpInputMessage(new byte[0]));

      // When
      var response = handler.handleException(ex, request);

      // Then
      var problem = assertProblem(response, HttpStatus.BAD_REQUEST);
      assertThat(problem.getDetail()).isNotBlank().doesNotContain("private input");
      assertThat(problem.getProperties()).isNull();
    }
  }

  @Nested
  class DomainErrors {
    @Test
    void should_Return404_When_EntityIsMissing() {
      // Given
      var ex = new NoSuchElementException("internal id");

      // When
      var response = handler.handleNotFound(ex, request);

      // Then
      assertThat(assertProblem(response, HttpStatus.NOT_FOUND).getDetail())
          .isEqualTo("Resource not found");
    }

    @Test
    void should_Return409_When_DataIntegrityIsViolated() {
      // Given
      var ex = new DataIntegrityViolationException("database detail");

      // When
      var response = handler.handleDataIntegrity(ex, request);

      // Then
      assertThat(assertProblem(response, HttpStatus.CONFLICT).getDetail())
          .isEqualTo("A data conflict occurred");
    }

    @Test
    void should_Return501_When_OperationIsUnsupported() {
      // Given
      var ex = new UnsupportedOperationException("private detail");

      // When
      var response = handler.handleUnsupported(ex, request);

      // Then
      assertThat(assertProblem(response, HttpStatus.NOT_IMPLEMENTED).getDetail())
          .isEqualTo("Operation not supported");
    }
  }

  @Nested
  class Security {
    @Test
    void should_Return401_When_AuthenticationFails() {
      // Given
      var ex = new BadCredentialsException("internal reason");

      // When
      var response = handler.handleAuthentication(ex, request);

      // Then
      assertThat(assertProblem(response, HttpStatus.UNAUTHORIZED).getDetail())
          .isEqualTo("Authentication failed");
    }

    @Test
    void should_Return403_When_AccessIsDenied() {
      // Given
      var ex = new AccessDeniedException("internal reason");

      // When
      var response = handler.handleAccessDenied(ex, request);

      // Then
      assertThat(assertProblem(response, HttpStatus.FORBIDDEN).getDetail())
          .isEqualTo("Access denied");
    }
  }

  @Nested
  class Fallback {
    @Test
    void should_PreserveCustomTypeAndSupplyTitle_When_StatusIsNonStandard(
        @Mock WebRequest nonServlet) {
      // Given
      var problem = ProblemDetail.forStatus(499);
      var type = URI.create("urn:test:custom");
      problem.setType(type);

      // When
      var response =
          handler.createResponseEntity(
              problem, HttpHeaders.EMPTY, HttpStatusCode.valueOf(499), nonServlet);

      // Then
      assertThat(response.getStatusCode().value()).isEqualTo(499);
      assertThat(problem)
          .returns(type, ProblemDetail::getType)
          .returns("HTTP 499", ProblemDetail::getTitle)
          .returns(null, ProblemDetail::getInstance);
    }

    @ParameterizedTest
    @ValueSource(strings = {"private argument", "database connection failed"})
    void should_ReturnSanitized500_When_UnexpectedArgumentErrorOccurs(String message) {
      // Given
      var ex = new IllegalArgumentException(message);

      // When
      var response = handler.handleUnexpected(ex, request);

      // Then
      assertThat(assertProblem(response, HttpStatus.INTERNAL_SERVER_ERROR).getDetail())
          .isEqualTo("An unexpected error occurred");
    }
  }
}
