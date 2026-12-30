package com.budget.buddy.api;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

@TestConfiguration(proxyBeanMethods = false)
public class TestJwtConfiguration {

  private static final String TEST_KEY_ID = "integration-test-key";
  private static final String TEST_AUDIENCE = "budget-buddy-api";
  // Extra trusted issuers exercise the composite (issuer, subject) identity key over HTTP.
  private static final Set<String> TRUSTED_TEST_ISSUERS =
      Set.of(
          "https://test-issuer.example.com",
          "https://issuer-one.example.com",
          "https://issuer-two.example.com",
          "https://consistent-issuer.example.com");

  @Bean
  RSAKey integrationTestRsaKey() throws JOSEException {
    return new RSAKeyGenerator(2048).keyID(TEST_KEY_ID).generate();
  }

  @Bean
  JwtEncoder integrationTestJwtEncoder(
      @Qualifier("integrationTestRsaKey") RSAKey integrationTestRsaKey) {
    JWKSource<SecurityContext> jwkSource = new ImmutableJWKSet<>(new JWKSet(integrationTestRsaKey));
    return new NimbusJwtEncoder(jwkSource);
  }

  @Bean
  JwtDecoder integrationTestJwtDecoder(
      @Qualifier("integrationTestRsaKey") RSAKey integrationTestRsaKey,
      @Qualifier("allowedClient") OAuth2TokenValidator<Jwt> allowedClient,
      @Qualifier("nonBlankSubject") OAuth2TokenValidator<Jwt> nonBlankSubject)
      throws JOSEException {
    var decoder = NimbusJwtDecoder.withPublicKey(integrationTestRsaKey.toRSAPublicKey()).build();
    var issuerValidator =
        new JwtClaimValidator<String>(JwtClaimNames.ISS, TRUSTED_TEST_ISSUERS::contains);
    var audienceValidator =
        new JwtClaimValidator<List<String>>(
            JwtClaimNames.AUD, audiences -> audiences != null && audiences.contains(TEST_AUDIENCE));
    decoder.setJwtValidator(
        new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefault(),
            issuerValidator,
            audienceValidator,
            allowedClient,
            nonBlankSubject));
    return decoder;
  }
}
