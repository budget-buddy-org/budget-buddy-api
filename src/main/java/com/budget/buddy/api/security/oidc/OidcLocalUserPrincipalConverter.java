package com.budget.buddy.api.security.oidc;

import com.budget.buddy.api.user.UserService;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.oauth2.core.OAuth2AuthenticatedPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

/** Resolves the local user after the resource-server decoder validates the JWT. */
@RequiredArgsConstructor
public class OidcLocalUserPrincipalConverter
    implements Converter<Jwt, OAuth2AuthenticatedPrincipal> {

  private final UserService userService;

  @Override
  public OAuth2AuthenticatedPrincipal convert(Jwt jwt) {
    var subject = Objects.requireNonNull(jwt.getSubject());
    var issuer = Objects.requireNonNull(jwt.getIssuer());
    var localUserId = userService.findOrCreateByOidcSubject(subject, issuer.toString());
    return new LocalUserPrincipal(localUserId, subject, jwt.getClaims());
  }
}
