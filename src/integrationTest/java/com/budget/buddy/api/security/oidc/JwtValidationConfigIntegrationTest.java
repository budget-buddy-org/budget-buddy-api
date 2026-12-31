package com.budget.buddy.api.security.oidc;

import static org.assertj.core.api.Assertions.assertThat;

import com.budget.buddy.api.BaseIntegrationTest;
import com.budget.buddy.api.base.config.CacheNames;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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

  @Nested
  class Caching {
    @ParameterizedTest
    @ValueSource(strings = {CacheNames.LOCAL_USER_IDS, CacheNames.JWKS})
    void should_ExpireAfterOneHour_When_CacheIsConfigured(String name) {
      // Given
      var cache = cacheManager.getCache(name);

      // When
      var policy = ((CaffeineCache) cache).getNativeCache().policy().expireAfterWrite();

      // Then
      assertThat(policy.orElseThrow().getExpiresAfter()).isEqualTo(Duration.ofHours(1));
    }
  }
}
