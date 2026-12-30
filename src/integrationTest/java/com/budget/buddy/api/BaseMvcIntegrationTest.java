package com.budget.buddy.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.ObjectMapper;

@AutoConfigureMockMvc
@Import(TestJwtConfiguration.class)
public abstract class BaseMvcIntegrationTest extends BaseIntegrationTest {

  private static final String TEST_ISSUER = "https://test-issuer.example.com";
  private static final String TEST_AUDIENCE = "budget-buddy-api";
  private static final String TEST_KEY_ID = "integration-test-key";

  @Autowired protected ObjectMapper objectMapper;

  @Autowired protected MockMvcTester mvc;

  @Autowired private JwtEncoder jwtEncoder;

  protected String json(Object obj) {
    return objectMapper.writeValueAsString(obj);
  }

  protected <T> T parseBody(MvcTestResult result, Class<T> type) throws Exception {
    return objectMapper.readValue(result.getResponse().getContentAsString(), type);
  }

  /**
   * Creates a unique OIDC subject for test isolation. The JWT converter provisions a local user on
   * the first request.
   */
  protected String createTestUser() {
    return "test-sub-" + UUID.randomUUID();
  }

  /** Returns a signed bearer-token request post-processor for the given OIDC identity. */
  protected RequestPostProcessor jwtForUser(String oidcSubject) {
    return jwtForUser(oidcSubject, TEST_ISSUER);
  }

  protected RequestPostProcessor jwtForUser(String oidcSubject, String issuer) {
    return bearerToken(signedJwt(oidcSubject, issuer, List.of(TEST_AUDIENCE), "web"));
  }

  protected String signedJwt(
      @Nullable String subject, String issuer, List<String> audiences, @Nullable String clientId) {
    var claimsBuilder =
        JwtClaimsSet.builder()
            .issuer(issuer)
            .issuedAt(Instant.now().minusSeconds(10))
            .expiresAt(Instant.now().plusSeconds(300))
            .claim("aud", audiences)
            .claim("scope", "read write");
    if (subject != null) {
      claimsBuilder.subject(subject);
    }
    if (clientId != null) {
      claimsBuilder.claim("client_id", clientId);
    }
    var headers = JwsHeader.with(SignatureAlgorithm.RS256).keyId(TEST_KEY_ID).build();
    var claims = claimsBuilder.build();
    return jwtEncoder.encode(JwtEncoderParameters.from(headers, claims)).getTokenValue();
  }

  protected RequestPostProcessor bearerToken(String token) {
    return request -> {
      request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token);
      return request;
    };
  }
}
