package com.budget.buddy.api.security.oidc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

@DisplayName("OIDC User MDC Filter Unit Tests")
class OidcUserMdcFilterTest {

  private final OidcUserMdcFilter filter = new OidcUserMdcFilter();
  private final MockHttpServletRequest request = new MockHttpServletRequest();
  private final MockHttpServletResponse response = new MockHttpServletResponse();

  @BeforeEach
  void setUp() {
    SecurityContextHolder.clearContext();
    MDC.clear();
  }

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
    MDC.remove("userId");
  }

  @Test
  void should_SetLocalUserIdDuringRequestAndClearItAfterwards()
      throws ServletException, IOException {
    // Given
    var localUserId = UUID.randomUUID();
    setAuthenticationWithLocalPrincipal(localUserId);
    FilterChain filterChain =
        (servletRequest, servletResponse) ->
            assertThat(MDC.get("userId")).isEqualTo(localUserId.toString());

    // When
    filter.doFilterInternal(request, response, filterChain);

    // Then
    assertThat(MDC.get("userId")).isNull();
  }

  @Test
  void should_ClearLocalUserIdWhenDownstreamFilterFails() {
    // Given
    setAuthenticationWithLocalPrincipal(UUID.randomUUID());

    // When / Then
    assertThatThrownBy(() ->
            filter.doFilterInternal(
                request,
                response,
                (servletRequest, servletResponse) -> {
                  assertThat(MDC.get("userId")).isNotNull();
                  throw new ServletException("downstream failure");
                }))
        .isInstanceOf(ServletException.class)
        .hasMessage("downstream failure");
    assertThat(MDC.get("userId")).isNull();
  }

  @Test
  void should_ClearUserIdWhenAuthenticationHasNoLocalPrincipal()
      throws ServletException, IOException {
    // Given
    MDC.put("userId", "stale-id");
    FilterChain filterChain =
        (servletRequest, servletResponse) -> assertThat(MDC.get("userId")).isEqualTo("stale-id");

    // When
    filter.doFilterInternal(request, response, filterChain);

    // Then
    assertThat(MDC.get("userId")).isNull();
  }

  @Test
  void should_NotSetLocalUserIdWhenJwtPrincipalIsNotLocal() throws ServletException, IOException {
    // Given
    var jwt =
        Jwt.withTokenValue("test-token")
            .header("alg", "RS256")
            .subject("test-subject")
            .issuer("https://issuer.example.com")
            .issuedAt(Instant.parse("2026-06-13T10:00:00Z"))
            .expiresAt(Instant.parse("2026-06-13T10:05:00Z"))
            .build();
    SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    FilterChain filterChain =
        (servletRequest, servletResponse) -> assertThat(MDC.get("userId")).isNull();

    // When
    filter.doFilterInternal(request, response, filterChain);

    // Then
    assertThat(MDC.get("userId")).isNull();
  }

  private void setAuthenticationWithLocalPrincipal(UUID localUserId) {
    var jwt =
        Jwt.withTokenValue("test-token")
            .header("alg", "RS256")
            .subject("test-subject")
            .issuer("https://issuer.example.com")
            .issuedAt(Instant.parse("2026-06-13T10:00:00Z"))
            .expiresAt(Instant.parse("2026-06-13T10:05:00Z"))
            .build();
    var principal = new LocalUserPrincipal(localUserId, jwt.getSubject(), jwt.getClaims());
    SecurityContextHolder.getContext()
        .setAuthentication(new JwtAuthenticationToken(jwt, principal, List.of()));
  }
}
