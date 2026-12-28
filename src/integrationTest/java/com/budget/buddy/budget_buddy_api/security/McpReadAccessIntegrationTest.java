package com.budget.buddy.budget_buddy_api.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpHeaders.AUTHORIZATION;
import static org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames.CLIENT_ID;

import com.budget.buddy.budget_buddy_api.BaseMvcIntegrationTest;
import com.budget.buddy.budget_buddy_contracts.generated.model.Category;
import com.budget.buddy.budget_buddy_contracts.generated.model.CategoryWrite;
import com.budget.buddy.budget_buddy_contracts.generated.model.Transaction;
import com.budget.buddy.budget_buddy_contracts.generated.model.TransactionType;
import com.budget.buddy.budget_buddy_contracts.generated.model.TransactionWrite;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.proc.SingleKeyJWSKeySelector;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.JwkSetUriJwtDecoderBuilderCustomizer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

@ActiveProfiles("mcp-read")
@TestPropertySource(
    properties = {
      "OIDC_AUDIENCES=budget-buddy-api",
      "MCP_OIDC_AUDIENCE=mcp",
      "MCP_EXCHANGE_CLIENT_ID=exchange",
      "MCP_CALLER_CLIENT_ID=chatgpt",
      "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=https://test-issuer.example.com/keys"
    })
class McpReadAccessIntegrationTest extends BaseMvcIntegrationTest {
  private static final String CATEGORIES = "/v1/categories";
  private static final String TRANSACTIONS = "/v1/transactions";
  private final String subject = createTestUser();

  @Autowired private RSAKey key;

  @TestConfiguration(proxyBeanMethods = false)
  static class SigningKeys {
    @Bean
    RSAKey signingKey() throws Exception {
      return new RSAKeyGenerator(2048).generate();
    }

    @Bean
    JwkSetUriJwtDecoderBuilderCustomizer localKeys(RSAKey key) throws Exception {
      var publicKey = key.toRSAPublicKey();
      return builder ->
          builder.jwtProcessorCustomizer(processor ->
              processor.setJWSKeySelector(
                  new SingleKeyJWSKeySelector<>(JWSAlgorithm.RS256, publicKey)));
    }
  }

  private String bearer(String client, String... audiences) throws Exception {
    return bearerFor(subject, Date.from(Instant.now().plusSeconds(120)), client, audiences);
  }

  private String bearerFor(
      String user, @Nullable Date expiration, String client, String... audiences) throws Exception {
    var claims =
        new JWTClaimsSet.Builder()
            .subject(user)
            .issuer("https://test-issuer.example.com")
            .claim(CLIENT_ID, client)
            .audience(List.of(audiences))
            .expirationTime(expiration)
            .build();
    var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
    jwt.sign(new RSASSASigner(key));
    return "Bearer " + jwt.serialize();
  }

  @Test
  void should_ReadOnlyTheDelegatingUsersCategoriesAndTransactions() throws Exception {
    // Given
    var regular = bearer("web", "web-project", "budget-buddy-api");
    var category =
        mvc.post()
            .uri(CATEGORIES)
            .header(AUTHORIZATION, regular)
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(new CategoryWrite("Food", 5000L)))
            .exchange();
    assertThat(category).hasStatus(HttpStatus.CREATED);
    var categoryId = parseBody(category, Category.class).id();
    var transaction =
        mvc.post()
            .uri(TRANSACTIONS)
            .header(AUTHORIZATION, regular)
            .contentType(MediaType.APPLICATION_JSON)
            .content(
                json(
                    new TransactionWrite(
                        categoryId,
                        1299L,
                        TransactionType.EXPENSE,
                        "EUR",
                        LocalDate.of(2026, 3, 5),
                        null)))
            .exchange();
    assertThat(transaction).hasStatus(HttpStatus.CREATED);
    var transactionId = parseBody(transaction, Transaction.class).id();
    var delegated = bearer("exchange", "mcp");
    var other =
        bearerFor(createTestUser(), Date.from(Instant.now().plusSeconds(120)), "exchange", "mcp");

    // When & Then
    for (var path : List.of(CATEGORIES + "/" + categoryId, TRANSACTIONS + "/" + transactionId)) {
      assertThat(mvc.get().uri(path).header(AUTHORIZATION, delegated).exchange())
          .hasStatus(HttpStatus.OK);
      assertThat(mvc.get().uri(path).header(AUTHORIZATION, other).exchange())
          .hasStatus(HttpStatus.NOT_FOUND);
    }
    for (var path : List.of(CATEGORIES, TRANSACTIONS)) {
      assertThat(mvc.get().uri(path).header(AUTHORIZATION, delegated).exchange())
          .hasStatus(HttpStatus.OK)
          .bodyJson()
          .extractingPath("$.meta.total")
          .isEqualTo(1);
      assertThat(mvc.get().uri(path).header(AUTHORIZATION, other).exchange())
          .hasStatus(HttpStatus.OK)
          .bodyJson()
          .extractingPath("$.items")
          .asArray()
          .isEmpty();
    }
    var month = "/summary?month=2026-03&currency=EUR";
    var trend = "/summary/trend?from=2026-03&to=2026-03&currency=EUR";
    assertThat(mvc.get().uri(CATEGORIES + month).header(AUTHORIZATION, delegated).exchange())
        .hasStatus(HttpStatus.OK)
        .bodyJson()
        .extractingPath("$.items[0].spent")
        .isEqualTo(1299);
    assertThat(mvc.get().uri(CATEGORIES + month).header(AUTHORIZATION, other).exchange())
        .hasStatus(HttpStatus.OK)
        .bodyJson()
        .extractingPath("$.items")
        .asArray()
        .isEmpty();
    for (var token : List.of(delegated, other)) {
      int expected = token.equals(delegated) ? 1299 : 0;
      assertThat(mvc.get().uri(TRANSACTIONS + month).header(AUTHORIZATION, token).exchange())
          .hasStatus(HttpStatus.OK)
          .bodyJson()
          .extractingPath("$.expense")
          .isEqualTo(expected);
      assertThat(mvc.get().uri(TRANSACTIONS + trend).header(AUTHORIZATION, token).exchange())
          .hasStatus(HttpStatus.OK)
          .bodyJson()
          .extractingPath("$[0].expense")
          .isEqualTo(expected);
    }
  }

  @Test
  void should_DenyOtherRoutesAndMethods() throws Exception {
    var token = bearer("exchange", "mcp");
    for (var path :
        List.of(
            "/v1/users/me",
            "/v1/users/me/preferences",
            "/v1/users/me/settings",
            "/v1/users/me/settings/web",
            "/v1/transactions/summary/other")) {
      assertThat(mvc.get().uri(path).header(AUTHORIZATION, token).exchange())
          .hasStatus(HttpStatus.FORBIDDEN);
    }
    for (var path : List.of(TRANSACTIONS, CATEGORIES)) {
      var item = path + "/" + UUID.randomUUID();
      assertThat(mvc.post().uri(path).header(AUTHORIZATION, token).exchange())
          .hasStatus(HttpStatus.FORBIDDEN);
      assertThat(mvc.put().uri(item).header(AUTHORIZATION, token).exchange())
          .hasStatus(HttpStatus.FORBIDDEN);
      assertThat(mvc.delete().uri(item).header(AUTHORIZATION, token).exchange())
          .hasStatus(HttpStatus.FORBIDDEN);
      assertThat(mvc.get().uri(path).exchange()).hasStatus(HttpStatus.UNAUTHORIZED);
    }
  }

  @Test
  void should_RejectOriginalAndOverprivilegedTokens() throws Exception {
    for (var token :
        List.of(
            bearer("chatgpt", "mcp", "budget-buddy-api"),
            bearer("chatgpt", "mcp"),
            bearer("chatgpt", "budget-buddy-api"),
            bearer("other", "mcp"),
            bearer("web", "web-project", "budget-buddy-api", "mcp"),
            bearer("web", "web-project"),
            bearerFor(" ", new Date(), "exchange", "mcp"),
            bearerFor(subject, null, "exchange", "mcp"),
            bearer("exchange", "mcp", "budget-buddy-api"),
            bearer("exchange", "budget-buddy-api"),
            bearer("web", "unrelated"),
            bearer("web"))) {
      assertThat(mvc.get().uri(TRANSACTIONS).header(AUTHORIZATION, token).exchange())
          .hasStatus(HttpStatus.UNAUTHORIZED);
    }
  }
}
