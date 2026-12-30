package com.budget.buddy.api;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.proc.SingleKeyJWSKeySelector;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.JwkSetUriJwtDecoderBuilderCustomizer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

@TestConfiguration(proxyBeanMethods = false)
public class TestJwtConfiguration {

  @Bean
  RSAKey integrationTestRsaKey() throws JOSEException {
    return new RSAKeyGenerator(2048).generate();
  }

  @Bean
  JwtEncoder integrationTestJwtEncoder(RSAKey key) throws JOSEException {
    return NimbusJwtEncoder.withKeyPair(key.toRSAPublicKey(), key.toRSAPrivateKey()).build();
  }

  // Supply only the verification key so Boot still configures the decoder and all validators.
  @Bean
  JwkSetUriJwtDecoderBuilderCustomizer testSigningKey(RSAKey key) throws JOSEException {
    var selector = new SingleKeyJWSKeySelector<>(JWSAlgorithm.RS256, key.toRSAPublicKey());
    return builder ->
        builder.jwtProcessorCustomizer(processor -> processor.setJWSKeySelector(selector));
  }
}
