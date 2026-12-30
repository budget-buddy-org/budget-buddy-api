package com.budget.buddy.api.security;

import static org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames.CLIENT_ID;

import com.budget.buddy.api.base.config.CacheNames;
import com.budget.buddy.api.security.oidc.OidcLocalUserPrincipalConverter;
import com.budget.buddy.api.security.oidc.OidcUserMdcFilter;
import com.budget.buddy.api.user.UserService;
import jakarta.servlet.DispatcherType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.Objects;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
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
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.util.StringUtils;
import org.springframework.validation.annotation.Validated;

/**
 * Security configuration for the application. The API is a stateless OIDC resource server — all
 * authentication is handled by the external OIDC provider. JWTs are validated against the
 * configured issuer.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SecurityConfig.Clients.class)
public class SecurityConfig {

  @Validated
  @ConfigurationProperties("security")
  record Clients(@NotEmpty Set<@NotBlank String> allowedClientIds) {}

  @Bean
  OAuth2TokenValidator<Jwt> allowedClient(Clients clients) {
    return new JwtClaimValidator<>(CLIENT_ID, clients.allowedClientIds()::contains);
  }

  @Bean
  OAuth2TokenValidator<Jwt> nonBlankSubject() {
    return new JwtClaimValidator<String>(JwtClaimNames.SUB, StringUtils::hasText);
  }

  @Bean
  JwtAuthenticationConverter jwtAuthenticationConverter(UserService userService) {
    var converter = new JwtAuthenticationConverter();
    converter.setJwtPrincipalConverter(new OidcLocalUserPrincipalConverter(userService));
    return converter;
  }

  @Bean
  SecurityFilterChain securityFilterChain(HttpSecurity http) {
    http.authorizeHttpRequests(auth ->
            auth.dispatcherTypeMatchers(DispatcherType.ERROR)
                .permitAll()
                .requestMatchers(EndpointRequest.to(HealthEndpoint.class))
                .permitAll()
                .anyRequest()
                .authenticated())
        .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()))
        .addFilterAfter(new OidcUserMdcFilter(), BearerTokenAuthenticationFilter.class)
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .csrf(csrf -> csrf.ignoringRequestMatchers("/v1/**"));

    return http.build();
  }

  /** Attaches the {@link CacheNames#JWKS} cache to the auto-configured {@code NimbusJwtDecoder}. */
  @Bean
  JwkSetUriJwtDecoderBuilderCustomizer jwkSetUriJwtDecoderBuilderCustomizer(
      CacheManager cacheManager) {
    var cache = Objects.requireNonNull(cacheManager.getCache(CacheNames.JWKS));
    return builder -> builder.cache(cache);
  }
}
