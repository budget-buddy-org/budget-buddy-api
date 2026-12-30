package com.budget.buddy.api.security.oidc;

import com.budget.buddy.api.user.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.oauth2.core.OAuth2AuthenticatedPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

/** Resolves the local user after the resource-server decoder validates the JWT. */
@RequiredArgsConstructor
public class OidcLocalUserPrincipalConverter
    implements Converter<Jwt, OAuth2AuthenticatedPrincipal> {

  private final UserService userService;

  @Override
  public OAuth2AuthenticatedPrincipal convert(Jwt jwt) {
    var subject = jwt.getSubject();
    var issuer = jwt.getIssuer();
    if (subject == null || subject.isBlank() || issuer == null) {
      throw new InvalidBearerTokenException("JWT must contain non-blank 'sub' and 'iss' claims");
    }

    var localUserId = userService.findOrCreateByOidcSubject(subject, issuer.toString());
    return new LocalUserPrincipal(localUserId, subject, jwt.getClaims());
  }
}
