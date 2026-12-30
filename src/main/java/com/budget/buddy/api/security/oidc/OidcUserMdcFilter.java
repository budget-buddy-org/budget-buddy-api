package com.budget.buddy.api.security.oidc;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.slf4j.MDC;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

/** Adds the authenticated local user ID to request logs and always clears it after the request. */
public class OidcUserMdcFilter extends OncePerRequestFilter {

  private static final String USER_ID_MDC_KEY = "userId";

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    var authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication instanceof JwtAuthenticationToken jwtAuthentication
        && jwtAuthentication.getPrincipal() instanceof LocalUserPrincipal principal) {
      MDC.put(USER_ID_MDC_KEY, principal.localUserId().toString());
    }

    try {
      filterChain.doFilter(request, response);
    } finally {
      MDC.remove(USER_ID_MDC_KEY);
    }
  }
}
