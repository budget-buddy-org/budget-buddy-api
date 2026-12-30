package com.budget.buddy.api.security.oidc;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.core.OAuth2AuthenticatedPrincipal;

/**
 * OIDC principal retaining the JWT claims and the local user identity resolved during conversion.
 */
public record LocalUserPrincipal(UUID localUserId, String name, Map<String, Object> attributes)
    implements OAuth2AuthenticatedPrincipal {

  @Override
  public String getName() {
    return name;
  }

  @Override
  public Map<String, Object> getAttributes() {
    return attributes;
  }

  @Override
  public Collection<? extends GrantedAuthority> getAuthorities() {
    return List.of();
  }

  // Spring Security includes the principal when logging successful authentication.
  @Override
  public String toString() {
    return "LocalUserPrincipal[localUserId=" + localUserId + "]";
  }
}
