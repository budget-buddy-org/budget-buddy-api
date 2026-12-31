package com.budget.buddy.api.security.oidc;

import static org.assertj.core.api.Assertions.assertThat;

import com.budget.buddy.api.BaseIntegrationTest;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.core.env.Environment;

/**
 * Verifies that JWT validation properties are correctly loaded.
 *
 * <p>Signed request tests cover issuer, audience and subject validation in {@link
 * OidcUserProvisioningIntegrationTest} and client validation in ClientAccessIntegrationTest.
 */
@DisplayName("JWT Validation Configuration Tests")
class JwtValidationConfigIntegrationTest extends BaseIntegrationTest {

  @Autowired private Environment environment;

  @Autowired private CacheManager cacheManager;

  @Test
  @DisplayName("should have audience validation configured")
  void shouldHaveAudienceValidationConfigured() {
    var audience =
        environment.getProperty("spring.security.oauth2.resourceserver.jwt.audiences[0]");
    assertThat(audience)
        .as("audiences property must be set for Spring Boot to auto-configure audience validation")
        .isEqualTo("budget-buddy-api");
  }

  @Test
  @DisplayName("should have issuer URI configured")
  void shouldHaveIssuerUriConfigured() {
    var issuerUri = environment.getProperty("spring.security.oauth2.resourceserver.jwt.issuer-uri");
    assertThat(issuerUri)
        .as("issuer-uri must be set for JWT signature and issuer validation")
        .isNotBlank();
  }

  @Test
  void should_UseFiveMinuteNimbusDefault() {
    // When & Then
    assertThat(Duration.ofMillis(JWKSourceBuilder.DEFAULT_CACHE_TIME_TO_LIVE))
        .isEqualTo(Duration.ofMinutes(5));
  }

  @Test
  void should_ExpireLocalUserIdsAfterOneHour() {
    // Given
    var cache = (CaffeineCache) cacheManager.getCache("localUserIds");

    // When
    var policy = cache.getNativeCache().policy().expireAfterWrite();

    // Then
    assertThat(policy.orElseThrow().getExpiresAfter()).isEqualTo(Duration.ofHours(1));
  }
}
