package com.budget.buddy.budget_buddy_api.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.http.HttpHeaders.SET_COOKIE;
import static org.springframework.http.HttpHeaders.WWW_AUTHENTICATE;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;

import com.budget.buddy.budget_buddy_api.BaseMvcIntegrationTest;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

class CsrfIntegrationTest extends BaseMvcIntegrationTest {

  @MockitoBean JwtDecoder decoder;

  @Test
  void shouldChallengeWritesWithoutAnExplicitBearerToken() {
    assertChallenge(mvc.post().uri("/v1/categories").exchange());
    assertChallenge(
        mvc.post()
            .uri("/v1/categories")
            .cookie(new Cookie("access_token", "access-token"), new Cookie("JSESSIONID", "session"))
            .exchange());
    assertChallenge(mvc.post().uri("/v1/categories").with(httpBasic("user", "test")).exchange());
    verifyNoInteractions(decoder);
  }

  private static void assertChallenge(MvcTestResult result) {
    assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    assertThat(result.getResponse().getHeader(WWW_AUTHENTICATE)).startsWith("Bearer");
    assertStateless(result);
  }

  @Test
  void shouldAcceptBearerWritesWithoutACsrfToken() {
    when(decoder.decode("access-token"))
        .thenReturn(
            Jwt.withTokenValue("access-token")
                .header("alg", "RS256")
                .issuer("https://test-issuer.example.com")
                .subject(createTestUser())
                .build());

    var result =
        mvc.post()
            .uri("/v1/categories")
            .header(AUTHORIZATION, "Bearer access-token")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"name\":\"Groceries\"}")
            .exchange();

    assertThat(result).hasStatus(HttpStatus.CREATED);
    assertStateless(result);
  }

  private static void assertStateless(MvcTestResult result) {
    assertThat(result.getRequest().getSession(false)).isNull();
    assertThat(result.getResponse().containsHeader(SET_COOKIE)).isFalse();
  }

  @Test
  void shouldKeepCsrfProtectionOutsideTheApi() {
    assertThat(mvc.post().uri("/actuator/health")).hasStatus(HttpStatus.FORBIDDEN);
  }
}
