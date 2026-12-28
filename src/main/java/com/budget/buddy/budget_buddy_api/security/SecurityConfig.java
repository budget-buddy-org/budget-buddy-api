package com.budget.buddy.budget_buddy_api.security;

import static com.budget.buddy.budget_buddy_contracts.generated.api.CategoriesApi.PATH_GET_CATEGORIES_SUMMARY;
import static com.budget.buddy.budget_buddy_contracts.generated.api.CategoriesApi.PATH_GET_CATEGORY;
import static com.budget.buddy.budget_buddy_contracts.generated.api.CategoriesApi.PATH_LIST_CATEGORIES;
import static com.budget.buddy.budget_buddy_contracts.generated.api.TransactionsApi.PATH_GET_TRANSACTION;
import static com.budget.buddy.budget_buddy_contracts.generated.api.TransactionsApi.PATH_GET_TRANSACTIONS_SUMMARY;
import static com.budget.buddy.budget_buddy_contracts.generated.api.TransactionsApi.PATH_GET_TRANSACTIONS_SUMMARY_TREND;
import static com.budget.buddy.budget_buddy_contracts.generated.api.TransactionsApi.PATH_LIST_TRANSACTIONS;
import static org.springframework.http.HttpMethod.GET;

import com.budget.buddy.budget_buddy_api.base.config.CacheConfig;
import com.budget.buddy.budget_buddy_api.security.oidc.OidcUserProvisioningFilter;
import com.budget.buddy.budget_buddy_api.user.UserService;
import java.util.Objects;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.health.actuate.endpoint.HealthEndpoint;
import org.springframework.boot.security.autoconfigure.actuate.web.servlet.EndpointRequest;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.JwkSetUriJwtDecoderBuilderCustomizer;
import org.springframework.cache.CacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;

/**
 * Security configuration for the application. The API is a stateless OIDC resource server — all
 * authentication is handled by the external OIDC provider. JWTs are validated against the
 * configured issuer.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ClientAccess.class)
public class SecurityConfig {

  @Bean
  JwtAuthenticationConverter jwtAuthenticationConverter(ClientAccess access) {
    var converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(access::authorities);
    return converter;
  }

  @Bean
  SecurityFilterChain securityFilterChain(HttpSecurity http, UserService userService) {
    http.authorizeHttpRequests(auth ->
            auth.requestMatchers(EndpointRequest.to(HealthEndpoint.class))
                .permitAll()
                .requestMatchers(
                    GET,
                    PATH_LIST_CATEGORIES,
                    PATH_GET_CATEGORY,
                    PATH_GET_CATEGORIES_SUMMARY,
                    PATH_LIST_TRANSACTIONS,
                    PATH_GET_TRANSACTION,
                    PATH_GET_TRANSACTIONS_SUMMARY,
                    PATH_GET_TRANSACTIONS_SUMMARY_TREND)
                .hasAuthority(ClientAccess.READ_FINANCES)
                .anyRequest()
                .hasAuthority(ClientAccess.FULL_ACCESS))
        .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()))
        .addFilterAfter(new OidcUserProvisioningFilter(userService), AuthorizationFilter.class)
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .csrf(csrf -> csrf.ignoringRequestMatchers("/v1/**"));

    return http.build();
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
