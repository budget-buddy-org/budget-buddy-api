package com.budget.buddy.api.security.oidc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

import com.budget.buddy.api.BaseMvcIntegrationTest;
import com.budget.buddy.api.user.UserEntity;
import com.budget.buddy.api.user.UserRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

@DisplayName("OIDC User Provisioning Integration Tests")
class OidcUserProvisioningIntegrationTest extends BaseMvcIntegrationTest {

  @Autowired private JdbcClient jdbcClient;
  @MockitoSpyBean private UserRepository users;

  @Test
  @DisplayName("should provision a new user on first authenticated request")
  void shouldProvisionNewUserOnFirstRequest() {
    var oidcSubject = "test-sub-" + UUID.randomUUID();

    // First request — user does not exist yet
    assertThat(findByOidcSubject(oidcSubject)).isEmpty();

    var result = mvc.get().uri("/v1/categories").with(jwtForUser(oidcSubject)).exchange();

    assertThat(result.getResponse().getStatus()).isEqualTo(HttpStatus.OK.value());
    assertThat(result.getResponse().getCookie("JSESSIONID")).isNull();

    // User should now exist in the database
    var user = findByOidcSubject(oidcSubject);
    assertThat(user).isPresent();
    assertThat(user.get().getOidcSubject()).isEqualTo(oidcSubject);
  }

  @Nested
  class CachedIdentity {
    @Test
    void should_UpsertOnlyOnce_When_SubjectAndIssuerRepeat() {
      // Given
      var subject = createTestUser();

      // When
      var first = mvc.get().uri("/v1/categories").with(jwtForUser(subject)).exchange();
      var second = mvc.get().uri("/v1/categories").with(jwtForUser(subject)).exchange();

      // Then
      assertThat(first).hasStatus(HttpStatus.OK);
      assertThat(second).hasStatus(HttpStatus.OK);
      verify(users).upsert(any(), eq(subject), any());
    }

    @Test
    void should_ProvisionNewIdentity_When_DeletedUserReturns() {
      // Given
      var subject = createTestUser();
      assertThat(mvc.get().uri("/v1/categories").with(jwtForUser(subject)).exchange())
          .hasStatus(HttpStatus.OK);
      var originalId = findByOidcSubject(subject).orElseThrow().getId();

      // When
      var deletion = mvc.delete().uri("/v1/users/me").with(jwtForUser(subject)).exchange();
      var subsequent = mvc.get().uri("/v1/categories").with(jwtForUser(subject)).exchange();

      // Then
      assertThat(deletion).hasStatus(HttpStatus.NO_CONTENT);
      assertThat(subsequent).hasStatus(HttpStatus.OK);
      assertThat(findByOidcSubject(subject).orElseThrow().getId()).isNotEqualTo(originalId);
    }
  }

  @Test
  @DisplayName("should reject unauthenticated requests")
  void shouldRejectUnauthenticatedRequests() {
    var result = mvc.get().uri("/v1/categories").exchange();

    assertThat(result)
        .extracting(MvcTestResult::getResponse)
        .extracting(MockHttpServletResponse::getStatus)
        .isEqualTo(HttpStatus.UNAUTHORIZED.value());
  }

  @Test
  @DisplayName("should isolate data between different OIDC subjects")
  void shouldIsolateDataBetweenDifferentSubjects() {
    var subject1 = "test-sub-" + UUID.randomUUID();
    var subject2 = "test-sub-" + UUID.randomUUID();

    // Both make requests
    mvc.get().uri("/v1/categories").with(jwtForUser(subject1)).exchange();
    mvc.get().uri("/v1/categories").with(jwtForUser(subject2)).exchange();

    // Both should have separate user records
    var user1 = findByOidcSubject(subject1);
    var user2 = findByOidcSubject(subject2);

    assertThat(user1).isPresent();
    assertThat(user2).isPresent();
    assertThat(user1.get().getId()).isNotEqualTo(user2.get().getId());
  }

  @Test
  @DisplayName("should create separate users for the same subject from different issuers")
  void shouldCreateSeparateUsersForDifferentIssuers() {
    var sharedSubject = "test-sub-" + UUID.randomUUID();
    var issuer1 = "https://issuer-one.example.com";
    var issuer2 = "https://issuer-two.example.com";

    // Request from issuer 1
    var first = mvc.get().uri("/v1/categories").with(jwtForUser(sharedSubject, issuer1)).exchange();

    // Request from issuer 2 (same subject, different issuer)
    var second =
        mvc.get().uri("/v1/categories").with(jwtForUser(sharedSubject, issuer2)).exchange();

    // Should have two distinct user records
    var users = findAllByOidcSubject(sharedSubject);
    assertThat(first).hasStatus(HttpStatus.OK);
    assertThat(second).hasStatus(HttpStatus.OK);
    assertThat(users).hasSize(2);
    assertThat(users.get(0).getOidcIssuer()).isNotEqualTo(users.get(1).getOidcIssuer());
    assertThat(users.get(0).getId()).isNotEqualTo(users.get(1).getId());
  }

  @Test
  @DisplayName("should reuse user when same subject and issuer make repeated requests")
  void shouldReuseSameUserForSameSubjectAndIssuer() {
    var oidcSubject = "test-sub-" + UUID.randomUUID();
    var issuer = "https://consistent-issuer.example.com";

    var jwtPost = jwtForUser(oidcSubject, issuer);

    mvc.get().uri("/v1/categories").with(jwtPost).exchange();
    var firstUser = findAllByOidcSubject(oidcSubject);
    assertThat(firstUser).hasSize(1);

    mvc.get().uri("/v1/categories").with(jwtPost).exchange();
    var secondLookup = findAllByOidcSubject(oidcSubject);
    assertThat(secondLookup).hasSize(1);
    assertThat(secondLookup.getFirst().getId()).isEqualTo(firstUser.getFirst().getId());
  }

  @Nested
  class InvalidTokens {

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidTokens")
    void should_RejectInvalidJwtBeforeProvisioning(
        String scenario, String subject, String issuer, List<String> audiences, String clientId) {
      // Given
      var token = signedJwt(subject, issuer, audiences, clientId);

      // When
      var result = mvc.get().uri("/v1/categories").with(bearerToken(token)).exchange();

      // Then
      assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
      if (subject != null) {
        assertThat(findByOidcSubject(subject)).isEmpty();
      }
    }

    static Stream<Arguments> invalidTokens() {
      return Stream.of(
          Arguments.of(
              "unknown issuer",
              "invalid-issuer-" + UUID.randomUUID(),
              "https://untrusted.example.com",
              List.of("budget-buddy-api"),
              "web"),
          Arguments.of(
              "wrong audience",
              "invalid-audience-" + UUID.randomUUID(),
              "https://test-issuer.example.com",
              List.of("other-api"),
              "web"),
          Arguments.of(
              "wrong client",
              "invalid-client-" + UUID.randomUUID(),
              "https://test-issuer.example.com",
              List.of("budget-buddy-api"),
              "untrusted-client"),
          Arguments.of(
              "missing subject",
              null,
              "https://test-issuer.example.com",
              List.of("budget-buddy-api"),
              "web"),
          Arguments.of(
              "blank subject",
              " ",
              "https://test-issuer.example.com",
              List.of("budget-buddy-api"),
              "web"));
    }
  }

  @Test
  void should_UpsertOnlyOneUser_When_ConcurrentFirstRequestsArrive() throws Exception {
    // Given
    var subject = "concurrent-sub-" + UUID.randomUUID();
    var start = new CountDownLatch(1);
    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
      var requests =
          IntStream.range(0, 8)
              .mapToObj(index ->
                  executor.submit(() -> {
                    start.await();
                    return mvc.get().uri("/v1/categories").with(jwtForUser(subject)).exchange();
                  }))
              .toList();

      // When
      start.countDown();

      // Then
      for (var request : requests) {
        assertThat(request.get(20, TimeUnit.SECONDS)).hasStatus(HttpStatus.OK);
      }
    }
    assertThat(findAllByOidcSubject(subject)).hasSize(1);
  }

  private Optional<UserEntity> findByOidcSubject(String oidcSubject) {
    return jdbcClient
        .sql("SELECT * FROM users WHERE oidc_subject = ?")
        .param(oidcSubject)
        .query(UserEntity.class)
        .optional();
  }

  private List<UserEntity> findAllByOidcSubject(String oidcSubject) {
    return jdbcClient
        .sql("SELECT * FROM users WHERE oidc_subject = ?")
        .param(oidcSubject)
        .query(UserEntity.class)
        .list();
  }
}
