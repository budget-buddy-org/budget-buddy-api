package com.budget.buddy.api.security.oidc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpHeaders.WWW_AUTHENTICATE;

import com.budget.buddy.api.BaseMvcIntegrationTest;
import com.budget.buddy.api.user.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.client.RestTestClient;

// A real servlet container performs the ERROR dispatch that MockMvc omits.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OidcProvisioningFailureIntegrationTest extends BaseMvcIntegrationTest {

  @MockitoBean private UserService userService;

  @Test
  void should_RequireAuthentication_When_ErrorEndpointIsRequestedDirectly() {
    assertThat(mvc.get().uri("/error")).hasStatus(HttpStatus.UNAUTHORIZED);
  }

  @Test
  void should_ReturnServerErrorWithoutBearerChallenge_When_ProvisioningFails(
      @LocalServerPort int port) {
    // Given
    var subject = createTestUser();
    var failure = new DataAccessResourceFailureException("private database failure");
    when(userService.findOrCreateByOidcSubject(subject, TEST_ISSUER)).thenThrow(failure);
    var client = RestTestClient.bindToServer().baseUrl("http://localhost:" + port).build();
    var token = signedJwt(claimsForUser(subject));

    // When
    var result =
        client
            .get()
            .uri("/v1/categories")
            .headers(headers -> headers.setBearerAuth(token))
            .exchange()
            .returnResult(String.class);

    // Then
    assertThat(result.getStatus()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    assertThat(result.getResponseHeaders().containsHeader(WWW_AUTHENTICATE)).isFalse();
    assertThat(result.getResponseBody()).doesNotContain(failure.getMessage(), subject, token);
    verify(userService).findOrCreateByOidcSubject(subject, TEST_ISSUER);
  }
}
