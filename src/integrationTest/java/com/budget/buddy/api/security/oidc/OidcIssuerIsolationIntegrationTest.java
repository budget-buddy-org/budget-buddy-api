package com.budget.buddy.api.security.oidc;

import static org.assertj.core.api.Assertions.assertThat;

import com.budget.buddy.api.BaseMvcIntegrationTest;
import com.budget.buddy.contracts.generated.model.Category;
import com.budget.buddy.contracts.generated.model.CategoryWrite;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.test.context.TestPropertySource;

// Replace Boot's single issuer constraint only in this context.
@TestPropertySource(properties = "spring.security.oauth2.resourceserver.jwt.issuer-uri=")
class OidcIssuerIsolationIntegrationTest extends BaseMvcIntegrationTest {

  private static final String SECOND_ISSUER = "https://second-issuer.example.com";

  @TestConfiguration(proxyBeanMethods = false)
  static class TrustedIssuers {
    @Bean
    OAuth2TokenValidator<Jwt> trustedIssuer() {
      return new JwtClaimValidator<>(
          JwtClaimNames.ISS, Set.of(TEST_ISSUER, SECOND_ISSUER)::contains);
    }
  }

  @Test
  void should_IsolateOwners_When_IssuersShareASubject(@Autowired JdbcClient jdbc) throws Exception {
    // Given
    var subject = createTestUser();
    var created =
        mvc.post()
            .uri("/v1/categories")
            .with(jwtForUser(subject))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(new CategoryWrite("Travel", null)))
            .exchange();
    assertThat(created).hasStatus(HttpStatus.CREATED);
    var category = parseBody(created, Category.class);
    var otherIssuer = signedJwt(claimsForUser(subject).issuer(SECOND_ISSUER));

    // When
    var result =
        mvc.get()
            .uri("/v1/categories/{id}", category.id())
            .with(bearerToken(otherIssuer))
            .exchange();

    // Then
    assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    assertThat(
            jdbc.sql("SELECT oidc_issuer FROM users WHERE oidc_subject = ?")
                .param(subject)
                .query(String.class)
                .list())
        .containsExactlyInAnyOrder(TEST_ISSUER, SECOND_ISSUER);
  }

  @Test
  void should_RejectIssuersOutsideTheTrustedPair() {
    // Given
    var token = signedJwt(claimsForUser(createTestUser()).issuer("https://untrusted.example.com"));

    // When & Then
    assertThat(mvc.get().uri("/v1/categories").with(bearerToken(token)))
        .hasStatus(HttpStatus.UNAUTHORIZED);
  }
}
