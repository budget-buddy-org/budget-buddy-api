package com.budget.buddy.api.security.oidc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.budget.buddy.api.user.UserService;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.Jwt.Builder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;

@DisplayName("OIDC Local User Principal Converter Unit Tests")
@ExtendWith(MockitoExtension.class)
class OidcLocalUserPrincipalConverterTest {

  @Mock private UserService userService;

  private JwtAuthenticationConverter converter;

  @BeforeEach
  void setUp() {
    converter = new JwtAuthenticationConverter();
    converter.setJwtPrincipalConverter(new OidcLocalUserPrincipalConverter(userService));
  }

  @Nested
  class Convert {

    @Test
    void should_CreateLocalPrincipalAndKeepClaimsAndAuthorities_When_JwtIsValid() {
      // Given
      var subject = "user-123";
      var issuer = "https://issuer.example.com";
      var localUserId = UUID.randomUUID();
      var jwt =
          JwtTestData.jwt(subject, issuer)
              .claim("scope", "read write")
              .claim("custom_claim", "retained")
              .build();
      when(userService.findOrCreateByOidcSubject(subject, issuer)).thenReturn(localUserId);

      // When
      var authentication = converter.convert(jwt);

      // Then
      assertThat(authentication.getName()).isEqualTo(subject);
      assertThat(authentication.getPrincipal()).isInstanceOf(LocalUserPrincipal.class);
      var principal = (LocalUserPrincipal) authentication.getPrincipal();
      assertThat(principal.localUserId()).isEqualTo(localUserId);
      assertThat(principal.name()).isEqualTo(subject);
      assertThat(principal.getAttributes())
          .containsEntry("sub", subject)
          .containsEntry("iss", issuer)
          .containsEntry("custom_claim", "retained");
      assertThat(authentication.getAuthorities())
          .extracting("authority")
          .contains("SCOPE_read", "SCOPE_write");
      verify(userService).findOrCreateByOidcSubject(subject, issuer);
    }

    @Test
    void should_OmitSubjectAndClaims_When_AuthenticationIsLogged() {
      // Given
      var subject = "private-subject";
      var issuer = "https://issuer.example.com";
      var jwt = JwtTestData.jwt(subject, issuer).claim("email", "private@example.com").build();
      when(userService.findOrCreateByOidcSubject(subject, issuer)).thenReturn(UUID.randomUUID());

      // When
      var authentication = converter.convert(jwt);

      // Then
      assertThat(authentication.toString()).doesNotContain(subject, "private@example.com");
    }

    @Test
    void should_PropagateProvisioningFailureWithoutTreatingItAsInvalidToken() {
      // Given
      var subject = "user-123";
      var issuer = "https://issuer.example.com";
      var jwt = JwtTestData.jwt(subject, issuer).build();
      var failure = new DataAccessResourceFailureException("database unavailable");
      when(userService.findOrCreateByOidcSubject(subject, issuer)).thenThrow(failure);

      // When / Then
      assertThatThrownBy(() -> converter.convert(jwt)).isSameAs(failure);
      verify(userService).findOrCreateByOidcSubject(subject, issuer);
    }
  }

  private static final class JwtTestData {

    private static Builder jwt(String subject, String issuer) {
      return Jwt.withTokenValue("test-token")
          .header("alg", "RS256")
          .subject(subject)
          .issuer(issuer)
          .issuedAt(Instant.parse("2026-06-13T10:00:00Z"))
          .expiresAt(Instant.parse("2026-06-13T10:05:00Z"));
    }
  }
}
