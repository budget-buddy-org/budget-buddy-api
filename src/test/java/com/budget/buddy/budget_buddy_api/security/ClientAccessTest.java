package com.budget.buddy.budget_buddy_api.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.validation.BindValidationException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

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
}
