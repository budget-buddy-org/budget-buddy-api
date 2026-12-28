package com.budget.buddy.budget_buddy_api.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames.CLIENT_ID;

import com.budget.buddy.budget_buddy_api.BaseMvcIntegrationTest;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.proc.SingleKeyJWSKeySelector;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.JwkSetUriJwtDecoderBuilderCustomizer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(
    properties =
        "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=https://issuer.invalid/keys")
class ClientAccessIntegrationTest extends BaseMvcIntegrationTest {
  @TestConfiguration(proxyBeanMethods = false)
  static class SigningKeys {
    @Bean
    RSAKey signingKey() throws Exception {
      return new RSAKeyGenerator(2048).generate();
    }

    @Bean
    JwkSetUriJwtDecoderBuilderCustomizer testKeys(RSAKey key) throws Exception {
      var selector = new SingleKeyJWSKeySelector<>(JWSAlgorithm.RS256, key.toRSAPublicKey());
      return builder ->
          builder.jwtProcessorCustomizer(processor -> processor.setJWSKeySelector(selector));
    }
  }

  @Autowired RSAKey key;
  private final String subject = createTestUser();

  private JWTClaimsSet.Builder claims() {
    return new JWTClaimsSet.Builder()
        .subject(subject)
        .issuer("https://test-issuer.example.com")
        .audience("budget-buddy-api")
        .expirationTime(Date.from(Instant.now().plusSeconds(120)));
  }

  private String bearer(JWTClaimsSet.Builder claims) throws Exception {
    var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims.build());
    jwt.sign(new RSASSASigner(key));
    return "Bearer " + jwt.serialize();
  }

  @ParameterizedTest
  @ValueSource(strings = {"web", "partner"})
  void acceptsEachApprovedClient(String client) throws Exception {
    var token = bearer(claims().claim(CLIENT_ID, client));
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
  void rejectsInvalidTokensBeforeProvisioning(@Autowired JdbcClient jdbc) throws Exception {
    for (var claims :
        List.of(
            claims(),
            claims().claim(CLIENT_ID, List.of("web")),
            claims().claim(CLIENT_ID, "unlisted").audience(List.of("other", "budget-buddy-api")),
            claims().claim(CLIENT_ID, "web").audience("other"),
            claims().claim(CLIENT_ID, "partner").issuer("https://other.invalid"))) {
      assertThat(mvc.get().uri("/v1/categories").header(AUTHORIZATION, bearer(claims)))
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
