package com.budget.buddy.api.security.oidc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

@DisplayName("OidcOwnerIdProvider Unit Tests")
class OidcOwnerIdProviderTest {

  private final OidcOwnerIdProvider provider = new OidcOwnerIdProvider();

  @AfterEach
  void clearSecurityContext() {
    SecurityContextHolder.clearContext();
  }

  @Nested
  class Get {

    @Test
    void should_ReturnLocalUserId_When_LocalUserPrincipalIsPresent() {
      // Given
      var userId = UUID.randomUUID();
      var jwt =
          Jwt.withTokenValue("test-token")
              .header("alg", "RS256")
              .subject("test-subject")
              .issuer("https://issuer.example.com")
              .issuedAt(Instant.parse("2026-06-13T10:00:00Z"))
              .expiresAt(Instant.parse("2026-06-13T10:05:00Z"))
              .build();
      var principal = new LocalUserPrincipal(userId, jwt.getSubject(), jwt.getClaims());
      var auth = new JwtAuthenticationToken(jwt, principal, List.of());
      SecurityContextHolder.getContext().setAuthentication(auth);

      // When
      var result = provider.get();

      // Then
      assertThat(result).isEqualTo(userId);
    }

    @Test
    void should_ThrowInvalidBearerTokenException_When_AuthenticationIsNotLocalUser() {
      // Given
      var auth =
          new AnonymousAuthenticationToken(
              "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"));
      SecurityContextHolder.getContext().setAuthentication(auth);

      // When / Then
      assertThatThrownBy(provider::get)
          .isInstanceOf(InvalidBearerTokenException.class)
          .hasMessage("Current user is not authenticated.");
    }

    @Test
    void should_ThrowInvalidBearerTokenException_When_NoAuthenticationInContext() {
      // Given — security context has no authentication (null)
      SecurityContextHolder.clearContext();

      // When / Then
      assertThatThrownBy(provider::get)
          .isInstanceOf(InvalidBearerTokenException.class)
          .hasMessage("Current user is not authenticated.");
    }
  }
}
