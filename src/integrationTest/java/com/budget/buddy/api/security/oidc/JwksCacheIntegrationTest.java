package com.budget.buddy.api.security.oidc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.budget.buddy.api.BaseIntegrationTest;
import com.budget.buddy.api.base.config.CacheNames;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.net.UnknownHostException;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.JwkSetUriJwtDecoderBuilderCustomizer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

class JwksCacheIntegrationTest extends BaseIntegrationTest {
  private static final String URI = "https://issuer.invalid/keys";
  private static RSAKey current;
  private static RSAKey next;

  // NimbusJwtDecoder still exposes only RestOperations for its HTTP transport.
  @SuppressWarnings("removal")
  @TestConfiguration(proxyBeanMethods = false)
  static class Transport {
    private final RestTemplate client = new RestTemplate();

    @Bean
    MockRestServiceServer jwksServer() {
      return MockRestServiceServer.bindTo(client).build();
    }

    @Bean
    JwkSetUriJwtDecoderBuilderCustomizer stubTransport() {
      return builder -> builder.restOperations(client);
    }

    JwtDecoder defaultDecoder() {
      return NimbusJwtDecoder.withJwkSetUri(URI).restOperations(client).build();
    }
  }

  enum Policy {
    CAFFEINE,
    DEFAULT
  }

  @Autowired private JwtDecoder bootDecoder;
  @Autowired private Transport transport;
  @Autowired private CacheManager caches;
  @Autowired private MockRestServiceServer server;
  private CaffeineCache cache;

  @BeforeAll
  static void generateKeys() throws JOSEException {
    current = new RSAKeyGenerator(2048).keyID("current").generate();
    next = new RSAKeyGenerator(2048).keyID("next").generate();
  }

  @BeforeEach
  void resetEndpoint() {
    cache = (CaffeineCache) caches.getCache(CacheNames.JWKS);
    cache.clear();
    server.reset();
  }

  private JwtDecoder decoder(Policy policy) {
    return switch (policy) {
      case CAFFEINE -> bootDecoder;
      case DEFAULT -> transport.defaultDecoder();
    };
  }

  private void expectFetch(RSAKey key) {
    server
        .expect(requestTo(URI))
        .andRespond(
            withSuccess(new JWKSet(key.toPublicJWK()).toString(), MediaType.APPLICATION_JSON));
  }

  private String token(RSAKey signer, String kid) throws JOSEException {
    var claims =
        new JWTClaimsSet.Builder()
            .issuer("https://test-issuer.example.com")
            .subject("alice")
            .audience("budget-buddy-api")
            .claim("client_id", "web")
            .expirationTime(Date.from(Instant.now().plusSeconds(300)))
            .build();
    var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(kid).build(), claims);
    jwt.sign(new RSASSASigner(signer));
    return jwt.serialize();
  }

  @Nested
  class Rotation {
    @ParameterizedTest
    @EnumSource(Policy.class)
    void should_RefreshOnce_When_NewKeyAppears(Policy policy) throws JOSEException {
      // Given
      var decoder = decoder(policy);
      var first = token(current, current.getKeyID());
      var rotated = token(next, next.getKeyID());
      expectFetch(current);
      expectFetch(next);

      // When & Then
      assertThat(decoder.decode(first).getSubject()).isEqualTo("alice");
      assertThat(decoder.decode(first).getSubject()).isEqualTo("alice");
      assertThat(decoder.decode(rotated).getSubject()).isEqualTo("alice");
      assertThat(decoder.decode(rotated).getSubject()).isEqualTo("alice");
      server.verify();
    }

    @ParameterizedTest
    @EnumSource(Policy.class)
    void should_RejectInvalidSignatureAndUnpublishedKey_When_CacheIsWarm(Policy policy)
        throws JOSEException {
      // Given
      var decoder = decoder(policy);
      var invalid = token(next, current.getKeyID());
      var unknown = token(next, next.getKeyID());
      expectFetch(current);
      expectFetch(current);
      decoder.decode(token(current, current.getKeyID()));

      // When & Then
      assertThatThrownBy(() -> decoder.decode(invalid))
          .isInstanceOf(BadJwtException.class)
          .hasMessageContaining("Invalid signature");
      assertThatThrownBy(() -> decoder.decode(unknown))
          .isInstanceOf(BadJwtException.class)
          .hasMessageContaining("no matching key");
      server.verify();
    }
  }

  @Nested
  class Availability {
    @ParameterizedTest
    @EnumSource(Policy.class)
    void should_RequireNetworkOnlyForRefresh_When_DnsFails(Policy policy) throws JOSEException {
      // Given
      var decoder = decoder(policy);
      var first = token(current, current.getKeyID());
      var rotated = token(next, next.getKeyID());
      expectFetch(current);
      server
          .expect(requestTo(URI))
          .andRespond(withException(new UnknownHostException("issuer.invalid")));
      decoder.decode(first);

      // When & Then
      assertThat(decoder.decode(first).getSubject()).isEqualTo("alice");
      assertThatThrownBy(() -> decoder.decode(rotated))
          .isInstanceOf(JwtException.class)
          .hasRootCauseInstanceOf(UnknownHostException.class);
      server.verify();
      server.reset();

      // Spring invalidates the external cache before the failed fetch. Nimbus retains its set.
      if (policy == Policy.CAFFEINE) {
        expectFetch(current);
      }
      expectFetch(next);
      assertThat(decoder.decode(first).getSubject()).isEqualTo("alice");
      assertThat(decoder.decode(rotated).getSubject()).isEqualTo("alice");
      server.verify();
    }

    @Test
    void should_RefetchKnownKey_When_CaffeineEntryExpires() throws JOSEException {
      // Given
      var expiry = cache.getNativeCache().policy().expireAfterWrite().orElseThrow();
      var lifetime = expiry.getExpiresAfter();
      assertThat(Duration.ofMillis(JWKSourceBuilder.DEFAULT_CACHE_TIME_TO_LIVE))
          .isEqualTo(Duration.ofMinutes(5));
      var first = token(current, current.getKeyID());
      expectFetch(current);
      expectFetch(current);
      bootDecoder.decode(first);

      // When
      try {
        expiry.setExpiresAfter(Duration.ZERO);
        bootDecoder.decode(first);
      } finally {
        expiry.setExpiresAfter(lifetime);
      }

      // Then
      server.verify();
    }
  }
}
