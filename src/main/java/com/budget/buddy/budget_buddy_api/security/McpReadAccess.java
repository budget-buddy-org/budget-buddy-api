package com.budget.buddy.budget_buddy_api.security;

import static org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames.CLIENT_ID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.BearerTokenErrors;
import org.springframework.util.StringUtils;
import org.springframework.validation.annotation.Validated;

/** Boot applies this check alongside its issuer, signature, time and audience checks. */
@Profile("mcp-read")
@Validated
@ConfigurationProperties("security.mcp")
record McpReadAccess(
    @NotBlank @Pattern(regexp = "[^,\\s]+") String audience,
    @NotBlank String callerClientId,
    @NotBlank String exchangeClientId)
    implements OAuth2TokenValidator<Jwt> {

  boolean isDelegated(Jwt jwt) {
    return exchangeClientId.equals(jwt.getClaimAsString(CLIENT_ID));
  }

  @Override
  public OAuth2TokenValidatorResult validate(Jwt jwt) {
    if (accepts(jwt)) {
      return OAuth2TokenValidatorResult.success();
    }
    return OAuth2TokenValidatorResult.failure(BearerTokenErrors.invalidToken("Invalid delegation"));
  }

  private boolean accepts(Jwt jwt) {
    if (callerClientId.equals(jwt.getClaimAsString(CLIENT_ID))) {
      return false;
    }
    var audiences = jwt.getAudience();
    if (isDelegated(jwt)) {
      return List.of(audience).equals(audiences)
          && StringUtils.hasText(jwt.getSubject())
          && jwt.getExpiresAt() != null;
    }
    return audiences != null && !audiences.contains(audience);
  }
}
