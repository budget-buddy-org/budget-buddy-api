package com.budget.buddy.budget_buddy_api.base.config;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class CacheNames {

  /** Maps {@code (issuer, subject) → localUserId} for the OIDC JIT-provisioning lookup. */
  public static final String LOCAL_USER_IDS = "localUserIds";

  /** Caches JWKS responses so {@code NimbusJwtDecoder} doesn't refetch them on every cycle. */
  public static final String JWKS = "jwks";
}
