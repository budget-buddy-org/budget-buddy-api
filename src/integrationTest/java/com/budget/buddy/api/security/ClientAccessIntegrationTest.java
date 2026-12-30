package com.budget.buddy.api.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames.CLIENT_ID;

import com.budget.buddy.api.BaseMvcIntegrationTest;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;

class ClientAccessIntegrationTest extends BaseMvcIntegrationTest {

  @ParameterizedTest
  @ValueSource(strings = {"web", "partner"})
  void should_AllowReadsAndWrites_When_ClientIsApproved(String client) {
    // Given
    var token = bearerToken(signedJwt(claimsForUser(createTestUser()).claim(CLIENT_ID, client)));

    // When & Then
    assertThat(mvc.get().uri("/v1/categories").with(token)).hasStatusOk();
    assertThat(
            mvc.post()
                .uri("/v1/categories")
                .with(token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Travel\"}"))
        .hasStatus(HttpStatus.CREATED);
  }

  @ParameterizedTest
  @NullSource
  @MethodSource("invalidClients")
  void should_RejectBeforeProvisioning_When_ClientIsInvalid(
      Object client, @Autowired JdbcClient jdbc) {
    // Given
    var subject = createTestUser();
    var claims = claimsForUser(subject);
    if (client == null) {
      claims.claims(values -> values.remove(CLIENT_ID));
    } else {
      claims.claim(CLIENT_ID, client);
    }

    // When
    var result = mvc.get().uri("/v1/categories").with(bearerToken(signedJwt(claims))).exchange();

    // Then
    assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    assertThat(
            jdbc.sql("SELECT count(*) FROM users WHERE oidc_subject = ?")
                .param(subject)
                .query(Long.class)
                .single())
        .isZero();
  }

  static Stream<Object> invalidClients() {
    return Stream.of("unlisted", List.of("web"));
  }
}
