package com.budget.buddy.api.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.validation.BindValidationException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;

class ClientAccessTest {
  @Configuration(proxyBeanMethods = false)
  @EnableConfigurationProperties(SecurityConfig.Clients.class)
  static class Config {}

  @ParameterizedTest
  @ValueSource(strings = {"", "web,,partner", "   "})
  void rejectsEmptyListsAndBlankEntries(String clients) {
    new ApplicationContextRunner()
        .withUserConfiguration(Config.class)
        .withPropertyValues("security.allowed-client-ids=" + clients)
        .run(ctx ->
            assertThat(ctx.getStartupFailure())
                .hasRootCauseInstanceOf(BindValidationException.class));
  }

  @Nested
  class SubjectValidation {

    private final OAuth2TokenValidator<Jwt> validator = new SecurityConfig().nonBlankSubject();

    @Test
    void should_AcceptNonBlankSubject() {
      assertThat(validator.validate(jwt("user-123")).hasErrors()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "\t"})
    void should_RejectBlankSubject(String subject) {
      assertThat(validator.validate(jwt(subject)).hasErrors()).isTrue();
    }

    @Test
    void should_RejectMissingSubject() {
      var jwt =
          Jwt.withTokenValue("test-token")
              .header("alg", "RS256")
              .issuer("https://issuer.example.com")
              .build();

      assertThat(validator.validate(jwt).hasErrors()).isTrue();
    }

    private Jwt jwt(String subject) {
      return Jwt.withTokenValue("test-token").header("alg", "RS256").subject(subject).build();
    }
  }
}
