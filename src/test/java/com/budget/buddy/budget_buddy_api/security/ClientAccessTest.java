package com.budget.buddy.budget_buddy_api.security;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.validation.BindValidationException;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class ClientAccessTest {
  @Configuration(proxyBeanMethods = false)
  @EnableConfigurationProperties(ClientAccess.class)
  static class Config {}

  private final ApplicationContextRunner context =
      new ApplicationContextRunner().withUserConfiguration(Config.class);

  @ParameterizedTest
  @ValueSource(strings = {"", "web,reader", "web,,mobile"})
  void rejectsMissingBlankOrOverlappingClients(String fullAccess) {
    context
        .withPropertyValues(
            "security.clients.full-access=" + fullAccess, "security.clients.read-only=reader")
        .run(ctx ->
            assertThat(ctx.getStartupFailure())
                .hasRootCauseInstanceOf(BindValidationException.class));
  }

  @Test
  void readOnlyClientsAreOptional() {
    context
        .withPropertyValues(
            "security.clients.full-access=web,mobile", "security.clients.read-only=")
        .run(ctx -> {
          var clients = ctx.getBean(ClientAccess.class);
          assertThat(clients.fullAccess()).containsExactlyInAnyOrder("web", "mobile");
          assertThat(clients.readOnly()).isEmpty();
        });
  }
}
