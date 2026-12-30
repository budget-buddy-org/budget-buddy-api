package com.budget.buddy.budget_buddy_api;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.filter.ForwardedHeaderFilter;

@ActiveProfiles("prod")
class ForwardedHeadersIntegrationTest extends BaseIntegrationTest {
  @Nested
  class TrustedProxy {
    @Test
    void should_ResolvePublicUrl_When_ProxyForwardsSchemeAndHost(
        @Autowired FilterRegistrationBean<ForwardedHeaderFilter> registration) throws Exception {
      // Given
      var request = new MockHttpServletRequest("GET", "/v1/categories");
      request.setServerName("api");
      request.setServerPort(8080);
      request.addHeader("X-Forwarded-Proto", "https");
      request.addHeader("X-Forwarded-Host", "budget.example.org");
      var chain = new MockFilterChain();

      // When
      registration.getFilter().doFilter(request, new MockHttpServletResponse(), chain);

      // Then
      assertThat(chain.getRequest())
          .isInstanceOfSatisfying(
              HttpServletRequest.class,
              forwarded ->
                  assertThat(forwarded.getRequestURL().toString())
                      .isEqualTo("https://budget.example.org/v1/categories"));
    }
  }
}
