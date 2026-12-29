package com.budget.buddy.budget_buddy_api.base;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.budget.buddy.budget_buddy_contracts.generated.model.Problem;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.web.context.request.ServletWebRequest;

@ExtendWith(MockitoExtension.class)
class MvcExceptionHandlerTest {
  private static final URI INSTANCE = URI.create("/v1/categories");
  private static final URI TYPE = URI.create("about:blank");

  @Mock private HttpServletRequest request;
  @InjectMocks private MvcExceptionHandler handler;

  @BeforeEach
  void setUp() {
    when(request.getRequestURI()).thenReturn(INSTANCE.getPath());
  }

  @Nested
  class CreateResponseEntity {
    @Test
    void should_PreserveStatusCode_When_StatusIsNonStandard() {
      // Given
      var status = HttpStatusCode.valueOf(499);
      var webRequest = new ServletWebRequest(request);

      // When
      var response = handler.createResponseEntity(null, HttpHeaders.EMPTY, status, webRequest);

      // Then
      assertThat(response.getStatusCode()).isEqualTo(status);
      assertThat(response.getHeaders().getContentType())
          .isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
      assertThat(response.getBody())
          .isEqualTo(new Problem(TYPE, "HTTP 499", 499, "HTTP 499", INSTANCE, List.of()));
    }
  }

  @Nested
  class HandleUnexpected {
    @Test
    void should_ReturnSanitized500_When_ArgumentErrorEscapesValidation() {
      // Given
      var exception = new IllegalArgumentException("private detail");
      var webRequest = new ServletWebRequest(request);

      // When
      var response = handler.handleUnexpected(exception, webRequest);

      // Then
      assertThat(response).isNotNull();
      assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
      assertThat(response.getHeaders().getContentType())
          .isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
      assertThat(response.getBody())
          .as("Internal argument errors must not expose the exception message")
          .isEqualTo(
              new Problem(
                  TYPE,
                  "Internal Server Error",
                  500,
                  "An unexpected error occurred",
                  INSTANCE,
                  List.of()));
    }
  }
}
