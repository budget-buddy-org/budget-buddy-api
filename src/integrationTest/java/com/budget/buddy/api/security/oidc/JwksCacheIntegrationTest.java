package com.budget.buddy.api.security.oidc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.budget.buddy.api.BaseIntegrationTest;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.net.UnknownHostException;
import java.time.Instant;
import java.util.Date;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.JwkSetUriJwtDecoderBuilderCustomizer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

class JwksCacheIntegrationTest extends BaseIntegrationTest {
  private static final String URI = "https://issuer.invalid/keys";
  private RSAKey current;
  private RSAKey next;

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
  }

  @Autowired private JwtDecoder decoder;
  @Autowired private MockRestServiceServer server;
  private String first;

  @AfterEach
  void resetServer() {
    server.reset();
  }

  @BeforeEach
  void warmCache() throws JOSEException {
    // The decoder is shared across tests. Fresh key IDs force one fetch even with a warm set.
    current = new RSAKeyGenerator(2048).keyIDFromThumbprint(true).generate();
    next = new RSAKeyGenerator(2048).keyIDFromThumbprint(true).generate();
    first = token(current, current.getKeyID());
    expectFetch(current);
    assertThat(decoder.decode(first).getSubject()).isEqualTo("alice");
    server.verify();
    server.reset();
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
    @Test
    void should_RefreshOnce_When_NewKeyAppears() throws JOSEException {
      // Given
      var rotated = token(next, next.getKeyID());
      expectFetch(next);

      // When & Then
      assertThat(decoder.decode(first).getSubject()).isEqualTo("alice");
      assertThat(decoder.decode(rotated).getSubject()).isEqualTo("alice");
      assertThat(decoder.decode(rotated).getSubject()).isEqualTo("alice");
      server.verify();
    }

    @Test
    void should_RejectInvalidSignatureAndUnpublishedKey_When_CacheIsWarm() throws JOSEException {
      // Given
      var invalid = token(next, current.getKeyID());
      var unknown = token(next, next.getKeyID());
      expectFetch(current);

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
    @Test
    void should_RequireNetworkOnlyForRefresh_When_DnsFails() throws JOSEException {
      // Given
      var rotated = token(next, next.getKeyID());
      server
          .expect(requestTo(URI))
          .andRespond(withException(new UnknownHostException("issuer.invalid")));

      // When & Then
      assertThat(decoder.decode(first).getSubject()).isEqualTo("alice");
      assertThatThrownBy(() -> decoder.decode(rotated))
          .isInstanceOf(JwtException.class)
          .hasRootCauseInstanceOf(UnknownHostException.class);
      server.verify();
      server.reset();

      // A failed refresh leaves the previous unexpired key available without another fetch.
      assertThat(decoder.decode(first).getSubject()).isEqualTo("alice");
      expectFetch(next);
      assertThat(decoder.decode(rotated).getSubject()).isEqualTo("alice");
      server.verify();
    }
  }
}
