package com.budget.buddy.budget_buddy_api.security;

import static org.springframework.http.HttpMethod.GET;
import static org.springframework.security.authorization.AuthenticatedAuthorizationManager.authenticated;
import static org.springframework.security.authorization.AuthorizationManagers.allOf;

import com.budget.buddy.budget_buddy_api.base.config.CacheConfig;
import com.budget.buddy.budget_buddy_api.security.oidc.OidcUserProvisioningFilter;
import com.budget.buddy.budget_buddy_api.user.UserService;
import com.budget.buddy.budget_buddy_contracts.generated.api.CategoriesApi;
import com.budget.buddy.budget_buddy_contracts.generated.api.TransactionsApi;
import java.util.Objects;
import java.util.Optional;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.JwkSetUriJwtDecoderBuilderCustomizer;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authorization.AuthenticatedAuthorizationManager;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.web.cors.CorsConfigurationSource;

/**
 * Security configuration for the application. The API is a stateless OIDC resource server — all
 * authentication is handled by the external OIDC provider. JWTs are validated against the
 * configured issuer.
 */
@Configuration
@EnableWebSecurity
@ConfigurationPropertiesScan
public class SecurityConfig {

  @Bean
  SecurityFilterChain securityFilterChain(
      HttpSecurity http,
      CorsConfigurationSource corsConfigurationSource,
      UserService userService,
      Optional<McpReadAccess> delegation) {
    http.cors(cors -> cors.configurationSource(corsConfigurationSource))
        .authorizeHttpRequests(auth ->
            auth.requestMatchers(
                    "/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness")
                .permitAll()
                .requestMatchers(
                    GET,
                    CategoriesApi.PATH_LIST_CATEGORIES,
                    CategoriesApi.PATH_GET_CATEGORIES_SUMMARY,
                    CategoriesApi.PATH_GET_CATEGORY,
                    TransactionsApi.PATH_LIST_TRANSACTIONS,
                    TransactionsApi.PATH_GET_TRANSACTIONS_SUMMARY,
                    TransactionsApi.PATH_GET_TRANSACTIONS_SUMMARY_TREND,
                    TransactionsApi.PATH_GET_TRANSACTION)
                .authenticated()
                .anyRequest()
                .access(
                    delegation
                        .map(SecurityConfig::regularApiAccess)
                        .orElseGet(AuthenticatedAuthorizationManager::authenticated)))
        .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()))
        .addFilterAfter(
            new OidcUserProvisioningFilter(userService), BearerTokenAuthenticationFilter.class)
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .httpBasic(AbstractHttpConfigurer::disable)
        .csrf(csrf -> csrf.ignoringRequestMatchers("/v1/**", "/actuator/**"))
        .formLogin(AbstractHttpConfigurer::disable);

    return http.build();
  }

  private static AuthorizationManager<RequestAuthorizationContext> regularApiAccess(
      McpReadAccess delegation) {
    return allOf(
        authenticated(),
        (authentication, request) -> {
          var jwt = (JwtAuthenticationToken) authentication.get();
          return new AuthorizationDecision(!delegation.isDelegated(jwt.getToken()));
        });
  }

  /**
   * Attaches the {@link CacheConfig#JWKS} cache to the auto-configured {@code NimbusJwtDecoder}.
   */
  @Bean
  JwkSetUriJwtDecoderBuilderCustomizer jwkSetUriJwtDecoderBuilderCustomizer(
      CacheManager cacheManager) {
    var cache = Objects.requireNonNull(cacheManager.getCache(CacheConfig.JWKS));
    return builder -> builder.cache(cache);
  }
}
