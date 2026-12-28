package com.budget.buddy.budget_buddy_api.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;

import com.budget.buddy.budget_buddy_api.BaseMvcIntegrationTest;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

class ClientAccessIntegrationTest extends BaseMvcIntegrationTest {
  @MockitoBean JwtDecoder decoder;
  @Autowired JdbcClient jdbc;

  private final String subject = createTestUser();

  private Jwt.Builder token() {
    return Jwt.withTokenValue("test")
        .header("alg", "RS256")
        .subject(subject)
        .issuer("https://test-issuer.example.com")
        .audience(List.of("budget-buddy-api"))
        .claim("scope", "full_access read_finances");
  }

  @ParameterizedTest
  @CsvSource({
    "/v1/categories,200",
    "/v1/categories/summary?month=2026-03&currency=EUR,200",
    "/v1/categories/236ae016-bf10-4543-8308-9d1731851642,404",
    "/v1/transactions,200",
    "/v1/transactions/summary?month=2026-03&currency=EUR,200",
    "/v1/transactions/summary/trend?from=2026-01&to=2026-03&currency=EUR,200",
    "/v1/transactions/236ae016-bf10-4543-8308-9d1731851642,404"
  })
  void readerCanReachFinancialGetRoutes(String uri, int status) {
    when(decoder.decode("test")).thenReturn(token().claim("client_id", "reader").build());
    assertThat(mvc.get().uri(uri).header(AUTHORIZATION, "Bearer test")).hasStatus(status);
  }

  @ParameterizedTest
  @CsvSource({
    "POST,/v1/categories",
    "PUT,/v1/categories/236ae016-bf10-4543-8308-9d1731851642",
    "POST,/v1/transactions",
    "PATCH,/v1/transactions/236ae016-bf10-4543-8308-9d1731851642",
    "DELETE,/v1/transactions/236ae016-bf10-4543-8308-9d1731851642",
    "GET,/v1/users/me/preferences",
    "DELETE,/v1/users/me/data",
    "DELETE,/v1/users/me"
  })
  void readerCannotWriteOrAccessAccounts(String method, String path) {
    when(decoder.decode("test")).thenReturn(token().claim("client_id", "reader").build());
    assertThat(
            mvc.method(HttpMethod.valueOf(method)).uri(path).header(AUTHORIZATION, "Bearer test"))
        .hasStatus(403);
  }

  @Test
  void rejectsUnlistedOrMissingClientBeforeProvisioningEvenWithAnApiAudience() {
    for (var jwt :
        List.of(
            token().build(),
            token()
                .claim("client_id", "unlisted")
                .audience(List.of("other", "budget-buddy-api"))
                .build(),
            token().claim("client_id", List.of("web")).build())) {
      when(decoder.decode("test")).thenReturn(jwt);
      assertThat(mvc.get().uri("/v1/categories").header(AUTHORIZATION, "Bearer test"))
          .hasStatus(403);
    }
    assertThat(
            jdbc.sql("SELECT count(*) FROM users WHERE oidc_subject = ?")
                .param(subject)
                .query(Long.class)
                .single())
        .isZero();
  }

  @Test
  void fullClientRetainsAccountAccess() {
    when(decoder.decode("test")).thenReturn(token().claim("client_id", "web").build());
    assertThat(mvc.get().uri("/v1/users/me/preferences").header(AUTHORIZATION, "Bearer test"))
        .hasStatus(200);
  }
}
