package com.budget.buddy.api.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;

import com.budget.buddy.api.BaseMvcIntegrationTest;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

class ClientAccessIntegrationTest extends BaseMvcIntegrationTest {
  private final String subject = createTestUser();

  private String bearer(String clientId) {
    return signedJwt(
        subject, "https://test-issuer.example.com", List.of("budget-buddy-api"), clientId);
  }

  @ParameterizedTest
  @ValueSource(strings = {"web", "partner"})
  void acceptsEachApprovedClient(String client) {
    var token = "Bearer " + bearer(client);
    assertThat(mvc.get().uri("/v1/categories").header(AUTHORIZATION, token)).hasStatusOk();
    assertThat(
            mvc.post()
                .uri("/v1/categories")
                .header(AUTHORIZATION, token)
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Travel\"}"))
        .hasStatus(201);
  }

  @Test
  void rejectsInvalidTokensBeforeProvisioning(@Autowired JdbcClient jdbc) {
    for (var token :
        List.of(
            signedJwt(
                subject, "https://test-issuer.example.com", List.of("budget-buddy-api"), null),
            signedJwt(
                subject,
                "https://test-issuer.example.com",
                List.of("budget-buddy-api"),
                "unlisted"),
            signedJwt(subject, "https://test-issuer.example.com", List.of("other"), "web"),
            signedJwt(subject, "https://other.invalid", List.of("budget-buddy-api"), "partner"))) {
      assertThat(mvc.get().uri("/v1/categories").header(AUTHORIZATION, "Bearer " + token))
          .hasStatus(401);
    }
    assertThat(
            jdbc.sql("SELECT count(*) FROM users WHERE oidc_subject = ?")
                .param(subject)
                .query(Long.class)
                .single())
        .isZero();
  }
}
