package com.budget.buddy.budget_buddy_api.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.budget.buddy.budget_buddy_api.BaseMvcIntegrationTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.actuate.endpoint.HealthEndpointGroups;
import org.springframework.http.HttpStatus;

class ActuatorIntegrationTest extends BaseMvcIntegrationTest {

  @ParameterizedTest
  @ValueSource(
      strings = {"/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness"})
  void shouldReturnHealthWithoutComponentDetails(String path) {
    var body = assertThat(mvc.get().uri(path)).hasStatusOk().bodyJson();
    body.extractingPath("$.status").isEqualTo("UP");
    body.doesNotHavePath("$.components");
    body.doesNotHavePath("$.details");
  }

  @Test
  void shouldHideIndividualHealthComponents() {
    assertThat(mvc.get().uri("/actuator/health/db")).hasStatus(HttpStatus.NOT_FOUND);
  }

  @Test
  void shouldCheckDatabaseOnlyForReadiness(@Autowired HealthEndpointGroups groups) {
    assertThat(groups.get("readiness").isMember("db")).isTrue();
    assertThat(groups.get("readiness").isMember("readinessState")).isTrue();
    assertThat(groups.get("liveness").isMember("db")).isFalse();
    assertThat(groups.get("liveness").isMember("livenessState")).isTrue();
  }

  @Test
  void shouldRequireAuthenticationForActuatorDiscovery() {
    assertThat(mvc.get().uri("/actuator")).hasStatus(HttpStatus.UNAUTHORIZED);
  }

  @Test
  void shouldNotExposeEnvironmentEvenToAuthenticatedUsers() {
    assertThat(mvc.get().uri("/actuator/env").with(jwtForUser(createTestUser())))
        .hasStatus(HttpStatus.NOT_FOUND);
  }
}
