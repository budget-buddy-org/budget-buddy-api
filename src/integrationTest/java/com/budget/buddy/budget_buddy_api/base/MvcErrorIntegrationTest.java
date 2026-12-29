package com.budget.buddy.budget_buddy_api.base;

import static org.assertj.core.api.Assertions.assertThat;

import com.budget.buddy.budget_buddy_api.BaseMvcIntegrationTest;
import com.budget.buddy.budget_buddy_contracts.generated.model.Problem;
import java.net.URI;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

class MvcErrorIntegrationTest extends BaseMvcIntegrationTest {
  private static final String CATEGORIES = "/v1/categories";

  private void assertProblem(MvcTestResult result, HttpStatus status, String path)
      throws Exception {
    assertThat(result).hasStatus(status).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    assertThat(parseBody(result, Problem.class))
        .as("MVC errors expose the request path and standard reason without rejected input")
        .returns(URI.create("about:blank"), Problem::type)
        .returns(status.value(), Problem::status)
        .returns(status.getReasonPhrase(), Problem::title)
        .returns(status.getReasonPhrase(), Problem::detail)
        .returns(URI.create(path), Problem::instance);
  }

  @Nested
  class ParameterConversion {
    @ParameterizedTest
    @ValueSource(strings = {"/v1/categories/invalid", "/v1/categories?page=invalid"})
    void should_Return400_When_ParameterHasInvalidType(URI uri) throws Exception {
      // Given
      var user = jwtForUser(createTestUser());

      // When
      var result = mvc.get().uri(uri).with(user).exchange();

      // Then
      assertProblem(result, HttpStatus.BAD_REQUEST, uri.getPath());
    }
  }

  @Nested
  class UnsupportedMethod {
    @Test
    void should_Return405WithAllowedMethods_When_PatchIsUnsupported() throws Exception {
      // Given
      var user = jwtForUser(createTestUser());

      // When
      var result = mvc.patch().uri(CATEGORIES).with(user).exchange();

      // Then
      assertProblem(result, HttpStatus.METHOD_NOT_ALLOWED, CATEGORIES);
      assertThat(result.getResponse().getHeader(HttpHeaders.ALLOW))
          .contains("GET", "POST")
          .doesNotContain("PATCH");
    }
  }

  @Nested
  class UnsupportedMediaType {
    @Test
    void should_Return415_When_PostContainsPlainText() throws Exception {
      // Given
      var user = jwtForUser(createTestUser());

      // When
      var result =
          mvc.post()
              .uri(CATEGORIES)
              .with(user)
              .contentType(MediaType.TEXT_PLAIN)
              .content("text")
              .exchange();

      // Then
      assertProblem(result, HttpStatus.UNSUPPORTED_MEDIA_TYPE, CATEGORIES);
    }
  }
}
