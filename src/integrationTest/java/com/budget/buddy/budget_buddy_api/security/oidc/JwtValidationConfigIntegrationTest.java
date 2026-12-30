package com.budget.buddy.budget_buddy_api.security.oidc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.budget.buddy.budget_buddy_api.BaseIntegrationTest;
import com.budget.buddy.budget_buddy_api.base.config.CacheConfig;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.JwkSetUriJwtDecoderBuilderCustomizer;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.core.env.Environment;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder.JwkSetUriJwtDecoderBuilder;

/**
 * Verifies that JWT validation properties are correctly loaded.
 *
 * <p>Note: MockMvc's {@code jwt()} post-processor bypasses the real {@code JwtDecoder}, so
 * audience/issuer rejection cannot be tested at the HTTP level with mock JWTs. These tests verify
 * the configuration is present so that Spring Boot's auto-configured audience validator is active
 * at runtime.
 */
@DisplayName("JWT Validation Configuration Tests")
class JwtValidationConfigIntegrationTest extends BaseIntegrationTest {

  @Autowired private Environment environment;

  @Autowired private CacheManager cacheManager;

  @Autowired private JwkSetUriJwtDecoderBuilderCustomizer jwkSetUriJwtDecoderBuilderCustomizer;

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
    @ValueSource(strings = {CacheConfig.LOCAL_USER_IDS, CacheConfig.JWKS})
    void should_ExpireAfterOneHour_When_CacheIsConfigured(String name) {
      // Given
      var cache = cacheManager.getCache(name);

      // When
      var policy = ((CaffeineCache) cache).getNativeCache().policy().expireAfterWrite();

      // Then
      assertThat(policy.orElseThrow().getExpiresAfter()).isEqualTo(Duration.ofHours(1));
    }

    @Test
    void should_AttachJwksCache_When_CustomizingDecoder() {
      // Given
      var builder = mock(JwkSetUriJwtDecoderBuilder.class);

      // When
      jwkSetUriJwtDecoderBuilderCustomizer.customize(builder);

      // Then
      verify(builder).cache(cacheManager.getCache(CacheConfig.JWKS));
    }
  }
}
