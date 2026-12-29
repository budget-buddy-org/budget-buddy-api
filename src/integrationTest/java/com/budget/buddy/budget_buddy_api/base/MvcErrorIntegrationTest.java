package com.budget.buddy.budget_buddy_api.base;

import static org.assertj.core.api.Assertions.assertThat;

import com.budget.buddy.budget_buddy_api.BaseMvcIntegrationTest;
import com.budget.buddy.budget_buddy_contracts.generated.model.Problem;
import java.net.URI;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

class MvcErrorIntegrationTest extends BaseMvcIntegrationTest {

  @ParameterizedTest
  @CsvSource({
    "GET, /v1/categories/invalid, BAD_REQUEST",
    "GET, /v1/categories?page=invalid, BAD_REQUEST",
    "PATCH, /v1/categories, METHOD_NOT_ALLOWED",
    "POST, /v1/categories, UNSUPPORTED_MEDIA_TYPE"
  })
  void preservesMvcStatusAndHeaders(String method, URI uri, HttpStatus expected) throws Exception {
    var request =
        mvc.method(HttpMethod.valueOf(method)).uri(uri).with(jwtForUser(createTestUser()));
    if (expected == HttpStatus.UNSUPPORTED_MEDIA_TYPE) {
      request.contentType(MediaType.TEXT_PLAIN).content("text");
    }
    var result = request.exchange();
    assertThat(result).hasStatus(expected).hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
    var problem = parseBody(result, Problem.class);
    assertThat(problem.status()).isEqualTo(expected.value());
    assertThat(problem.title()).isEqualTo(expected.getReasonPhrase());
    assertThat(problem.type()).isEqualTo(URI.create("about:blank"));
    assertThat(problem.instance()).isEqualTo(URI.create(uri.getPath()));
    assertThat(problem.detail()).isNotBlank().doesNotContain("invalid");
    if (expected == HttpStatus.METHOD_NOT_ALLOWED) {
      assertThat(result.getResponse().getHeader(HttpHeaders.ALLOW))
          .contains("GET", "POST")
          .doesNotContain("PATCH");
    }
  }
}
