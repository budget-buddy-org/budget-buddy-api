package com.budget.buddy.budget_buddy_api.transaction;

import static org.assertj.core.api.Assertions.assertThat;

import com.budget.buddy.budget_buddy_api.BaseMvcIntegrationTest;
import com.budget.buddy.budget_buddy_contracts.generated.model.Category;
import com.budget.buddy.budget_buddy_contracts.generated.model.CategoryWrite;
import com.budget.buddy.budget_buddy_contracts.generated.model.FieldError;
import com.budget.buddy.budget_buddy_contracts.generated.model.PaginatedTransactions;
import com.budget.buddy.budget_buddy_contracts.generated.model.Problem;
import com.budget.buddy.budget_buddy_contracts.generated.model.Transaction;
import com.budget.buddy.budget_buddy_contracts.generated.model.TransactionType;
import com.budget.buddy.budget_buddy_contracts.generated.model.TransactionWrite;
import java.time.LocalDate;
import java.time.Month;
import java.util.Currency;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

class TransactionIntegrationTest extends BaseMvcIntegrationTest {
  private static final Currency EUR = Currency.getInstance("EUR");

  private String userId;
  private String otherUserId;
  private UUID userCategoryId;
  private UUID otherUserCategoryId;

  private UUID createCategory(String ownerId, String name) throws Exception {
    var result =
        mvc.post()
            .uri("/v1/categories")
            .with(jwtForUser(ownerId))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(new CategoryWrite(name, null)))
            .exchange();

    return parseBody(result, Category.class).id();
  }

  private Transaction createTransaction(String ownerId, UUID categoryId) throws Exception {
    return createTransaction(ownerId, categoryId, null);
  }

  private Transaction createTransaction(String ownerId, UUID categoryId, String description)
      throws Exception {
    return createTransaction(
        ownerId, categoryId, description, 1000L, LocalDate.of(2026, Month.MARCH, 1));
  }

  private Transaction createTransaction(
      String ownerId, UUID categoryId, String description, long amount, LocalDate date)
      throws Exception {
    var body =
        new TransactionWrite(categoryId, amount, TransactionType.EXPENSE, EUR, date, description);

    var result =
        mvc.post()
            .uri("/v1/transactions")
            .with(jwtForUser(ownerId))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(body))
            .exchange();

    return parseBody(result, Transaction.class);
  }

  @BeforeEach
  void setUp() throws Exception {
    userId = createTestUser();
    otherUserId = createTestUser();
    userCategoryId = createCategory(userId, "Food");
    otherUserCategoryId = createCategory(otherUserId, "Other Food");
  }

  // ── tests ──────────────────────────────────────────────────────────────────

  @Nested
  class Create {
    @Test
    void should_Return400_When_CurrencyCodeIsUnknown() throws Exception {
      // Given
      var body =
          Map.of(
              "categoryId",
              userCategoryId,
              "amount",
              500L,
              "type",
              "INCOME",
              "currency",
              "ZZZ",
              "date",
              "2026-03-01");

      // When
      var result =
          mvc.post()
              .uri("/v1/transactions")
              .with(jwtForUser(userId))
              .contentType(MediaType.APPLICATION_JSON)
              .content(json(body))
              .exchange();

      // Then
      assertThat(result)
          .hasStatus(HttpStatus.BAD_REQUEST)
          .hasContentType(MediaType.APPLICATION_PROBLEM_JSON);
      assertThat(parseBody(result, Problem.class).errors())
          .containsExactly(new FieldError("currency", "invalid value"));
    }

    @Test
    void should_CreateTransaction_When_ValidRequest() throws Exception {
      var transaction = createTransaction(userId, userCategoryId);

      assertThat(transaction.id()).isNotNull();
      assertThat(transaction.amount()).isEqualTo(1000);
      assertThat(transaction.currency()).isEqualTo(EUR);
      assertThat(transaction.type()).isEqualTo(TransactionType.EXPENSE);
    }

    @Test
    void should_ReturnLocationHeader_When_Created() {
      var result =
          mvc.post()
              .uri("/v1/transactions")
              .with(jwtForUser(userId))
              .contentType(MediaType.APPLICATION_JSON)
              .content(
                  json(
                      new TransactionWrite(
                          userCategoryId,
                          500L,
                          TransactionType.INCOME,
                          EUR,
                          LocalDate.of(2026, Month.MARCH, 1),
                          null)))
              .exchange();

      assertThat(result).hasStatus(HttpStatus.CREATED).containsHeader("Location");
    }

    @Test
    void should_Return400_When_CategoryBelongsToOtherUser() {
      var result =
          mvc.post()
              .uri("/v1/transactions")
              .with(jwtForUser(userId))
              .contentType(MediaType.APPLICATION_JSON)
              .content(
                  json(
                      new TransactionWrite(
                          otherUserCategoryId,
                          1000L,
                          TransactionType.EXPENSE,
                          EUR,
                          LocalDate.of(2026, Month.MARCH, 1),
                          null)))
              .exchange();

      assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void should_Return400_When_CategoryDoesNotExist() {
      var result =
          mvc.post()
              .uri("/v1/transactions")
              .with(jwtForUser(userId))
              .contentType(MediaType.APPLICATION_JSON)
              .content(
                  json(
                      new TransactionWrite(
                          UUID.randomUUID(),
                          1000L,
                          TransactionType.EXPENSE,
                          EUR,
                          LocalDate.of(2026, Month.MARCH, 1),
                          null)))
              .exchange();

      assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void should_Return401_When_NotAuthenticated() {
      var result =
          mvc.post()
              .uri("/v1/transactions")
              .contentType(MediaType.APPLICATION_JSON)
              .content(
                  json(
                      new TransactionWrite(
                          userCategoryId,
                          1000L,
                          TransactionType.EXPENSE,
                          EUR,
                          LocalDate.of(2026, Month.MARCH, 1),
                          null)))
              .exchange();

      assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }
  }

  @Nested
  class Read {

    @Test
    void should_ReturnTransaction_When_Owner() throws Exception {
      var created = createTransaction(userId, userCategoryId);

      var result =
          mvc.get().uri("/v1/transactions/{id}", created.id()).with(jwtForUser(userId)).exchange();

      assertThat(result).hasStatus(HttpStatus.OK);
      var transaction = parseBody(result, Transaction.class);
      assertThat(transaction.id()).isEqualTo(created.id());
      assertThat(transaction.amount()).isEqualTo(1000);
    }

    @Test
    void should_Return404_When_TransactionBelongsToOtherUser() throws Exception {
      var created = createTransaction(otherUserId, otherUserCategoryId);

      var result =
          mvc.get().uri("/v1/transactions/{id}", created.id()).with(jwtForUser(userId)).exchange();

      assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void should_Return404_When_TransactionNotFound() {
      var result =
          mvc.get()
              .uri("/v1/transactions/{id}", UUID.randomUUID())
              .with(jwtForUser(userId))
              .exchange();

      assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void should_Return401_When_NotAuthenticated() throws Exception {
      var created = createTransaction(userId, userCategoryId);

      var result = mvc.get().uri("/v1/transactions/{id}", created.id()).exchange();

      assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }
  }

  @Nested
  class Update {
    @Test
    void should_KeepStoredCurrency_When_CurrencyCodeIsUnknown() throws Exception {
      // Given
      var created = createTransaction(userId, userCategoryId);
      var body =
          Map.of(
              "categoryId",
              userCategoryId,
              "amount",
              500L,
              "type",
              "INCOME",
              "currency",
              "ZZZ",
              "date",
              "2026-03-01");
      var path = "/v1/transactions/" + created.id();

      // When
      var result =
          mvc.put()
              .uri(path)
              .with(jwtForUser(userId))
              .contentType(MediaType.APPLICATION_JSON)
              .content(json(body))
              .exchange();

      // Then
      assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
      assertThat(parseBody(result, Problem.class).errors())
          .containsExactly(new FieldError("currency", "invalid value"));
      var stored = mvc.get().uri(path).with(jwtForUser(userId)).exchange();
      assertThat(parseBody(stored, Transaction.class).currency()).isEqualTo(EUR);
    }

    @Test
    void should_UpdateTransaction_When_Owner() throws Exception {
      var created = createTransaction(userId, userCategoryId, "original");

      var updateBody =
          new TransactionWrite(
              userCategoryId,
              5000L,
              TransactionType.INCOME,
              Currency.getInstance("USD"),
              LocalDate.of(2026, Month.JUNE, 1),
              null);

      var result =
          mvc.put()
              .uri("/v1/transactions/{id}", created.id())
              .with(jwtForUser(userId))
              .contentType(MediaType.APPLICATION_JSON)
              .content(json(updateBody))
              .exchange();

      assertThat(result).hasStatus(HttpStatus.OK);
      var updated = parseBody(result, Transaction.class);
      assertThat(updated)
          .returns(created.id(), Transaction::id)
          .returns(5000L, Transaction::amount)
          .returns(Currency.getInstance("USD"), Transaction::currency)
          .returns(TransactionType.INCOME, Transaction::type);
      assertThat(updated.description())
          .as("Description should be cleared when not provided in PUT body")
          .isNull();
    }

    @Test
    void should_Return400_When_UpdateWithOtherUserCategory() throws Exception {
      var created = createTransaction(userId, userCategoryId);

      var result =
          mvc.put()
              .uri("/v1/transactions/{id}", created.id())
              .with(jwtForUser(userId))
              .contentType(MediaType.APPLICATION_JSON)
              .content(
                  json(
                      new TransactionWrite(
                          otherUserCategoryId,
                          1000L,
                          TransactionType.EXPENSE,
                          EUR,
                          LocalDate.of(2026, Month.MARCH, 1),
                          null)))
              .exchange();

      assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void should_Return404_When_TransactionBelongsToOtherUser() throws Exception {
      var created = createTransaction(otherUserId, otherUserCategoryId);

      var result =
          mvc.put()
              .uri("/v1/transactions/{id}", created.id())
              .with(jwtForUser(userId))
              .contentType(MediaType.APPLICATION_JSON)
              .content(
                  json(
                      new TransactionWrite(
                          userCategoryId,
                          1000L,
                          TransactionType.EXPENSE,
                          EUR,
                          LocalDate.of(2026, Month.MARCH, 1),
                          null)))
              .exchange();

      assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void should_Return401_When_NotAuthenticated() throws Exception {
      var created = createTransaction(userId, userCategoryId);

      var result =
          mvc.put()
              .uri("/v1/transactions/{id}", created.id())
              .contentType(MediaType.APPLICATION_JSON)
              .content(
                  json(
                      new TransactionWrite(
                          userCategoryId,
                          1000L,
                          TransactionType.EXPENSE,
                          EUR,
                          LocalDate.of(2026, Month.MARCH, 1),
                          null)))
              .exchange();

      assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }
  }

  @Nested
  class Delete {

    @Test
    void should_DeleteTransaction_When_Owner() throws Exception {
      var created = createTransaction(userId, userCategoryId);

      var deleteResult =
          mvc.delete()
              .uri("/v1/transactions/{id}", created.id())
              .with(jwtForUser(userId))
              .exchange();

      assertThat(deleteResult).hasStatus(HttpStatus.NO_CONTENT);

      var getResult =
          mvc.get().uri("/v1/transactions/{id}", created.id()).with(jwtForUser(userId)).exchange();

      assertThat(getResult).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void should_Return404_When_TransactionBelongsToOtherUser() throws Exception {
      var created = createTransaction(otherUserId, otherUserCategoryId);

      var result =
          mvc.delete()
              .uri("/v1/transactions/{id}", created.id())
              .with(jwtForUser(userId))
              .exchange();

      assertThat(result).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void should_Return401_When_NotAuthenticated() throws Exception {
      var created = createTransaction(userId, userCategoryId);

      var result = mvc.delete().uri("/v1/transactions/{id}", created.id()).exchange();

      assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }
  }

  @Nested
  class List {

    @Test
    void should_ReturnOnlyOwnTransactionsOrderedByDateDesc() throws Exception {
      var txn1 = createTransaction(userId, userCategoryId);
      var txn2 = createTransaction(userId, userCategoryId);
      createTransaction(otherUserId, otherUserCategoryId);

      var result = mvc.get().uri("/v1/transactions").with(jwtForUser(userId)).exchange();

      assertThat(result).hasStatus(HttpStatus.OK);
      var page = parseBody(result, PaginatedTransactions.class);
      assertThat(page.items())
          .hasSize(2)
          .extracting(Transaction::id)
          .containsExactly(txn2.id(), txn1.id());
    }

    @Test
    void should_FilterByCategory() throws Exception {
      var otherCategoryId = createCategory(userId, "Transport");
      createTransaction(userId, userCategoryId);
      createTransaction(userId, otherCategoryId);

      var result =
          mvc.get()
              .uri("/v1/transactions?categoryId={categoryId}", userCategoryId)
              .with(jwtForUser(userId))
              .exchange();

      assertThat(result).hasStatus(HttpStatus.OK);
      var page = parseBody(result, PaginatedTransactions.class);
      assertThat(page.items()).hasSize(1).first().returns(userCategoryId, Transaction::categoryId);
    }

    @Test
    void should_FilterByDateRange() throws Exception {
      mvc.post()
          .uri("/v1/transactions")
          .with(jwtForUser(userId))
          .contentType(MediaType.APPLICATION_JSON)
          .content(
              json(
                  new TransactionWrite(
                      userCategoryId,
                      100L,
                      TransactionType.EXPENSE,
                      EUR,
                      LocalDate.of(2026, Month.JANUARY, 1),
                      null)))
          .exchange();

      mvc.post()
          .uri("/v1/transactions")
          .with(jwtForUser(userId))
          .contentType(MediaType.APPLICATION_JSON)
          .content(
              json(
                  new TransactionWrite(
                      userCategoryId,
                      200L,
                      TransactionType.EXPENSE,
                      EUR,
                      LocalDate.of(2026, Month.JUNE, 1),
                      null)))
          .exchange();

      var result =
          mvc.get()
              .uri("/v1/transactions?start=2026-01-01&end=2026-03-31")
              .with(jwtForUser(userId))
              .exchange();

      assertThat(result).hasStatus(HttpStatus.OK);
      var page = parseBody(result, PaginatedTransactions.class);
      assertThat(page.items()).hasSize(1).first().returns(100L, Transaction::amount);
    }

    @Test
    void should_ReturnEmptyList_When_NoTransactions() throws Exception {
      var result = mvc.get().uri("/v1/transactions").with(jwtForUser(userId)).exchange();

      assertThat(result).hasStatus(HttpStatus.OK);
      var page = parseBody(result, PaginatedTransactions.class);
      assertThat(page.items()).isEmpty();
      assertThat(page.meta().total()).isZero();
    }

    @Test
    void should_Return401_When_NotAuthenticated() {
      var result = mvc.get().uri("/v1/transactions").exchange();

      assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void should_FilterByQuery_AgainstDescription() throws Exception {
      var match = createTransaction(userId, userCategoryId, "Morning Coffee");
      createTransaction(userId, userCategoryId, "Lunch");

      var result =
          mvc.get().uri("/v1/transactions?query={q}", "coffee").with(jwtForUser(userId)).exchange();

      assertThat(result).hasStatus(HttpStatus.OK);
      var page = parseBody(result, PaginatedTransactions.class);
      assertThat(page.items()).singleElement().returns(match.id(), Transaction::id);
    }

    @Test
    void should_FilterByQuery_AgainstCategoryName() throws Exception {
      var travelCategoryId = createCategory(userId, "Travel");
      var match = createTransaction(userId, travelCategoryId, "Hotel");
      createTransaction(userId, userCategoryId, "Groceries");

      var result =
          mvc.get().uri("/v1/transactions?query={q}", "TRAV").with(jwtForUser(userId)).exchange();

      assertThat(result).hasStatus(HttpStatus.OK);
      var page = parseBody(result, PaginatedTransactions.class);
      assertThat(page.items()).singleElement().returns(match.id(), Transaction::id);
    }

    @Test
    void should_FilterByAmountRange_Inclusive() throws Exception {
      var low =
          createTransaction(
              userId, userCategoryId, "low", 100L, LocalDate.of(2026, Month.MARCH, 1));
      var mid =
          createTransaction(
              userId, userCategoryId, "mid", 500L, LocalDate.of(2026, Month.MARCH, 1));
      var high =
          createTransaction(
              userId, userCategoryId, "high", 1000L, LocalDate.of(2026, Month.MARCH, 1));
      createTransaction(userId, userCategoryId, "tooLow", 99L, LocalDate.of(2026, Month.MARCH, 1));
      createTransaction(
          userId, userCategoryId, "tooHigh", 1001L, LocalDate.of(2026, Month.MARCH, 1));

      var result =
          mvc.get()
              .uri("/v1/transactions?amountMin=100&amountMax=1000")
              .with(jwtForUser(userId))
              .exchange();

      assertThat(result).hasStatus(HttpStatus.OK);
      var page = parseBody(result, PaginatedTransactions.class);
      assertThat(page.items())
          .extracting(Transaction::id)
          .containsExactlyInAnyOrder(low.id(), mid.id(), high.id());
    }

    @Test
    void should_FilterByAmount_Exact_When_MinEqualsMax() throws Exception {
      var exact =
          createTransaction(
              userId, userCategoryId, "exact", 250L, LocalDate.of(2026, Month.MARCH, 1));
      createTransaction(
          userId, userCategoryId, "off-by-one", 251L, LocalDate.of(2026, Month.MARCH, 1));

      var result =
          mvc.get()
              .uri("/v1/transactions?amountMin=250&amountMax=250")
              .with(jwtForUser(userId))
              .exchange();

      assertThat(result).hasStatus(HttpStatus.OK);
      var page = parseBody(result, PaginatedTransactions.class);
      assertThat(page.items()).singleElement().returns(exact.id(), Transaction::id);
    }

    @Test
    void should_CombineQueryAndAmount_AndCategory() throws Exception {
      var travelCategoryId = createCategory(userId, "Travel");
      var match =
          createTransaction(
              userId, travelCategoryId, "Hotel in Paris", 500L, LocalDate.of(2026, Month.MARCH, 1));
      createTransaction(
          userId, travelCategoryId, "Hotel in Paris", 50L, LocalDate.of(2026, Month.MARCH, 1));
      createTransaction(
          userId, userCategoryId, "Hotel in Paris", 500L, LocalDate.of(2026, Month.MARCH, 1));
      createTransaction(
          userId, travelCategoryId, "Souvenir", 500L, LocalDate.of(2026, Month.MARCH, 1));

      var result =
          mvc.get()
              .uri(
                  "/v1/transactions?query={q}&amountMin=100&amountMax=1000&categoryId={c}",
                  "hotel",
                  travelCategoryId)
              .with(jwtForUser(userId))
              .exchange();

      assertThat(result).hasStatus(HttpStatus.OK);
      var page = parseBody(result, PaginatedTransactions.class);
      assertThat(page.items()).singleElement().returns(match.id(), Transaction::id);
    }

    @Test
    void should_Return400_When_AmountMinBelowOne() {
      var result =
          mvc.get().uri("/v1/transactions?amountMin=0").with(jwtForUser(userId)).exchange();

      assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void should_Return400_When_QueryExceedsMaxLength() {
      var tooLong = "x".repeat(256);

      var result =
          mvc.get().uri("/v1/transactions?query={q}", tooLong).with(jwtForUser(userId)).exchange();

      assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }
  }
}
