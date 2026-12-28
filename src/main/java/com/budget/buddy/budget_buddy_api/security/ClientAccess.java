package com.budget.buddy.budget_buddy_api.security;

import static org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames.CLIENT_ID;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("security.clients")
record ClientAccess(
    @NotEmpty Set<@NotBlank String> fullAccess, @NotNull Set<@NotBlank String> readOnly) {

  static final String FULL_ACCESS = "full_access";
  static final String READ_FINANCES = "read_finances";

  @AssertTrue(message = "A client cannot have both full and read-only access")
  boolean isDisjoint() {
    return Collections.disjoint(fullAccess, readOnly);
  }

  Collection<GrantedAuthority> authorities(Jwt jwt) {
    var client = jwt.getClaims().getOrDefault(CLIENT_ID, "");
    if (fullAccess.contains(client)) {
      return AuthorityUtils.createAuthorityList(FULL_ACCESS, READ_FINANCES);
    }
    if (readOnly.contains(client)) {
      return AuthorityUtils.createAuthorityList(READ_FINANCES);
    }
    return List.of();
  }
}
