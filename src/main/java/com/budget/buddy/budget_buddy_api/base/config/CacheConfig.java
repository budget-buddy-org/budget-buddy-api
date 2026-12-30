package com.budget.buddy.budget_buddy_api.base.config;

import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableCaching
public class CacheConfig {

  /** Maps {@code (issuer, subject) → localUserId} for the OIDC JIT-provisioning lookup. */
  public static final String LOCAL_USER_IDS = "localUserIds";

  /** Caches JWKS responses so {@code NimbusJwtDecoder} doesn't refetch them on every cycle. */
  public static final String JWKS = "jwks";
}
