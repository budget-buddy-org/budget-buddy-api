package com.budget.buddy.api.base;

import com.budget.buddy.api.base.exception.ValidationException;
import com.budget.buddy.api.base.validation.FieldErrorFactory;
import com.budget.buddy.contracts.generated.model.FieldError;
import jakarta.validation.ConstraintViolationException;
import java.net.URI;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.NoSuchElementException;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.TypeMismatchException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import tools.jackson.databind.exc.MismatchedInputException;
import tools.jackson.databind.exc.UnrecognizedPropertyException;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

  private static final URI ABOUT_BLANK = URI.create("about:blank");

  @Override
  protected ResponseEntity<Object> createResponseEntity(
      @Nullable Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
    var problem = body instanceof ProblemDetail detail ? detail : ProblemDetail.forStatus(status);
    // Spring 7.1 leaves type and instance unset. Keep the existing API representation.
    if (problem.getType() == null) {
      problem.setType(ABOUT_BLANK);
    }
    if (problem.getTitle() == null) {
      problem.setTitle("HTTP " + status.value());
    }
    if (request instanceof ServletWebRequest servlet) {
      problem.setInstance(URI.create(servlet.getRequest().getRequestURI()));
    }
    if (status.equals(HttpStatus.INTERNAL_SERVER_ERROR)) {
      problem.setDetail("An unexpected error occurred");
    }
    return super.createResponseEntity(problem, headers, status, request);
  }

  @Override
  protected @Nullable ResponseEntity<Object> handleTypeMismatch(
      TypeMismatchException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
    // The default conversion detail echoes the rejected input.
    var problem = ProblemDetail.forStatusAndDetail(status, "Invalid request parameter");
    return handleExceptionInternal(ex, problem, headers, status, request);
  }

  @Override
  protected @Nullable ResponseEntity<Object> handleMethodArgumentNotValid(
      MethodArgumentNotValidException ex,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    var errors =
        ex.getBindingResult().getFieldErrors().stream().map(FieldErrorFactory::from).toList();
    return handleExceptionInternal(ex, validationProblem(errors), headers, status, request);
  }

  @Override
  protected @Nullable ResponseEntity<Object> handleHttpMessageNotReadable(
      HttpMessageNotReadableException ex,
      HttpHeaders headers,
      HttpStatusCode status,
      WebRequest request) {
    var error =
        switch (ex.getCause()) {
          case UnrecognizedPropertyException unknown ->
              new FieldError(unknown.getPropertyName(), "unknown field");
          case MismatchedInputException mismatch ->
              new FieldError(jsonPath(mismatch), "invalid value");
          case null, default -> null;
        };
    if (error == null) {
      return super.handleHttpMessageNotReadable(ex, headers, status, request);
    }
    return handleExceptionInternal(ex, validationProblem(List.of(error)), headers, status, request);
  }

  private static String jsonPath(MismatchedInputException ex) {
    return ex.getPath().stream()
        .map(ref ->
            ref.getPropertyName() != null ? ref.getPropertyName() : "[" + ref.getIndex() + "]")
        .reduce((a, b) -> a + "." + b)
        .orElse("null");
  }

  private static ProblemDetail validationProblem(List<FieldError> errors) {
    var problem =
        ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "One or more fields are invalid");
    if (!errors.isEmpty()) {
      problem.setProperty("errors", errors);
    }
    return problem;
  }

  @ExceptionHandler(ConstraintViolationException.class)
  ResponseEntity<Object> handleConstraintViolation(
      ConstraintViolationException ex, WebRequest request) {
    var errors = ex.getConstraintViolations().stream().map(FieldErrorFactory::from).toList();
    return createResponseEntity(
        validationProblem(errors), HttpHeaders.EMPTY, HttpStatus.BAD_REQUEST, request);
  }

  private ResponseEntity<Object> problemResponse(
      HttpStatus status, @Nullable String detail, WebRequest request) {
    return createResponseEntity(
        ProblemDetail.forStatusAndDetail(status, detail), HttpHeaders.EMPTY, status, request);
  }

  @ExceptionHandler(NoSuchElementException.class)
  ResponseEntity<Object> handleNotFound(NoSuchElementException ex, WebRequest request) {
    log.debug("Entity not found: {}", ex.getMessage());
    return problemResponse(HttpStatus.NOT_FOUND, "Resource not found", request);
  }

  @ExceptionHandler(AccessDeniedException.class)
  ResponseEntity<Object> handleAccessDenied(AccessDeniedException ex, WebRequest request) {
    log.warn("Access denied: {}", ex.getClass().getSimpleName());
    return problemResponse(HttpStatus.FORBIDDEN, "Access denied", request);
  }

  @ExceptionHandler(AuthenticationException.class)
  ResponseEntity<Object> handleAuthentication(AuthenticationException ex, WebRequest request) {
    log.warn("Authentication failed: {}", ex.getClass().getSimpleName());
    return problemResponse(HttpStatus.UNAUTHORIZED, "Authentication failed", request);
  }

  @ExceptionHandler(DataIntegrityViolationException.class)
  ResponseEntity<Object> handleDataIntegrity(
      DataIntegrityViolationException ex, WebRequest request) {
    log.warn("Data integrity violation: {}", ex.getMostSpecificCause().getClass().getSimpleName());
    return problemResponse(HttpStatus.CONFLICT, "A data conflict occurred", request);
  }

  @ExceptionHandler(ValidationException.class)
  ResponseEntity<Object> handleValidation(ValidationException ex, WebRequest request) {
    return problemResponse(HttpStatus.BAD_REQUEST, ex.getMessage(), request);
  }

  @ExceptionHandler(DateTimeParseException.class)
  ResponseEntity<Object> handleDateTimeParse(DateTimeParseException ex, WebRequest request) {
    log.debug("Invalid date at index {}", ex.getErrorIndex());
    return problemResponse(HttpStatus.BAD_REQUEST, "Invalid date or time value", request);
  }

  @ExceptionHandler(UnsupportedOperationException.class)
  ResponseEntity<Object> handleUnsupported(UnsupportedOperationException ex, WebRequest request) {
    log.warn("Unsupported operation: {}", ex.getClass().getSimpleName());
    return problemResponse(HttpStatus.NOT_IMPLEMENTED, "Operation not supported", request);
  }

  @ExceptionHandler(Exception.class)
  @Nullable ResponseEntity<Object> handleUnexpected(Exception ex, WebRequest request) {
    // Keep the failure location without copying sensitive messages, causes or suppressed errors.
    var diagnostic = new Exception();
    diagnostic.setStackTrace(ex.getStackTrace());
    log.error("Unhandled exception: {}", ex.getClass().getName(), diagnostic);
    return handleExceptionInternal(
        ex, null, HttpHeaders.EMPTY, HttpStatus.INTERNAL_SERVER_ERROR, request);
  }
}
