package com.budget.buddy.budget_buddy_api.base;

import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Handles MVC errors and unexpected failures after the API's specific handlers. */
@Slf4j
@RestControllerAdvice
class MvcExceptionHandler extends ResponseEntityExceptionHandler {

  @Override
  protected ResponseEntity<Object> createResponseEntity(
      @Nullable Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
    // MVC details may contain rejected input. Keep the framework status and protocol headers.
    var title =
        statusCode instanceof HttpStatus status
            ? status.getReasonPhrase()
            : "HTTP " + statusCode.value();
    var detail = statusCode.is5xxServerError() ? "An unexpected error occurred" : title;
    return ResponseEntity.status(statusCode)
        .headers(headers)
        .contentType(MediaType.APPLICATION_PROBLEM_JSON)
        .body(GlobalExceptionHandler.problem(statusCode, title, detail, request, List.of()));
  }

  @ExceptionHandler(Exception.class)
  @Nullable ResponseEntity<Object> handleUnexpected(Exception ex, WebRequest request) {
    log.error("Unhandled exception", ex);
    return handleExceptionInternal(
        ex, null, HttpHeaders.EMPTY, HttpStatus.INTERNAL_SERVER_ERROR, request);
  }
}
