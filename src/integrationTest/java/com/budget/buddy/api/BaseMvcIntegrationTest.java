package com.budget.buddy.api;

import static org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames.CLIENT_ID;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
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

  protected static final String TEST_ISSUER = "https://test-issuer.example.com";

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
    return bearerToken(signedJwt(claimsForUser(oidcSubject)));
  }

  protected JwtClaimsSet.Builder claimsForUser(String subject) {
    var now = Instant.now();
    return JwtClaimsSet.builder()
        .issuer(TEST_ISSUER)
        .subject(subject)
        .issuedAt(now)
        .expiresAt(now.plusSeconds(300))
        .audience(List.of("budget-buddy-api"))
        .claim(CLIENT_ID, "web")
        .claim("scope", "read write");
  }

  protected String signedJwt(JwtClaimsSet.Builder claims) {
    return jwtEncoder.encode(JwtEncoderParameters.from(claims.build())).getTokenValue();
  }

  protected RequestPostProcessor bearerToken(String token) {
    return request -> {
      request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token);
      return request;
    };
  }
}
