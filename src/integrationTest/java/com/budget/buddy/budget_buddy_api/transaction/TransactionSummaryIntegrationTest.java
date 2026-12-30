package com.budget.buddy.budget_buddy_api.transaction;

import static com.budget.buddy.budget_buddy_contracts.generated.model.TransactionType.EXPENSE;
import static com.budget.buddy.budget_buddy_contracts.generated.model.TransactionType.INCOME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.budget.buddy.budget_buddy_api.BaseMvcIntegrationTest;
import com.budget.buddy.budget_buddy_contracts.generated.model.Category;
import com.budget.buddy.budget_buddy_contracts.generated.model.CategoryWrite;
import com.budget.buddy.budget_buddy_contracts.generated.model.MonthlySummary;
import com.budget.buddy.budget_buddy_contracts.generated.model.TransactionType;
import com.budget.buddy.budget_buddy_contracts.generated.model.TransactionWrite;
import java.time.LocalDate;
import java.time.Month;
import java.util.Currency;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import tools.jackson.core.type.TypeReference;

class TransactionSummaryIntegrationTest extends BaseMvcIntegrationTest {

  private static final Currency EUR = Currency.getInstance("EUR");
  private static final Currency USD = Currency.getInstance("USD");
  private static final Currency GBP = Currency.getInstance("GBP");
  private static final String MARCH = "2026-03";

  private String userId;
  private String otherUserId;

  @BeforeEach
  void setUp() {
    userId = createTestUser();
    otherUserId = createTestUser();
  }

  // ── helpers ────────────────────────────────────────────────────────────────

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

  private void createTransaction(
      String ownerId,
      UUID categoryId,
      long amount,
      TransactionType type,
      Currency currency,
      LocalDate date) {
    var body = new TransactionWrite(categoryId, amount, type, currency, date, null);
    var result =
        mvc.post()
            .uri("/v1/transactions")
            .with(jwtForUser(ownerId))
            .contentType(MediaType.APPLICATION_JSON)
            .content(json(body))
            .exchange();
    assertThat(result).hasStatus(HttpStatus.CREATED);
  }

  private MonthlySummary getSummary(String ownerId) throws Exception {
    var result =
        mvc.get()
            .uri(
                "/v1/transactions/summary?month={m}&currency={c}",
                TransactionSummaryIntegrationTest.MARCH,
                TransactionSummaryIntegrationTest.EUR)
            .with(jwtForUser(ownerId))
            .exchange();
    assertThat(result).hasStatus(HttpStatus.OK);
    return parseBody(result, MonthlySummary.class);
  }

  private List<MonthlySummary> getTrend(String ownerId, String from) throws Exception {
    return getTrend(ownerId, from, EUR);
  }

  private List<MonthlySummary> getTrend(String ownerId, String from, Currency currency)
      throws Exception {
    var result =
        mvc.get()
            .uri(
                "/v1/transactions/summary/trend?from={f}&to={t}&currency={c}",
                from,
                TransactionSummaryIntegrationTest.MARCH,
                currency)
            .with(jwtForUser(ownerId))
            .exchange();
    assertThat(result).hasStatus(HttpStatus.OK);
    return objectMapper.readValue(
        result.getResponse().getContentAsString(), new TypeReference<>() {});
  }

  // ── tests ──────────────────────────────────────────────────────────────────

  @Nested
  class EmptyMonth {

    @Test
    void should_ReturnZeros_When_NoTransactions() throws Exception {
      var summary = getSummary(userId);

      assertThat(summary)
          .returns(MARCH, MonthlySummary::month)
          .returns(EUR, MonthlySummary::currency)
          .returns(0L, MonthlySummary::income)
          .returns(0L, MonthlySummary::expense)
          .returns(0L, MonthlySummary::balance)
          .returns(0, MonthlySummary::incomeCount)
          .returns(0, MonthlySummary::expenseCount)
          .returns(0, MonthlySummary::excludedTransactionCount);
    }
  }

  @Nested
  class IncomeVsExpense {

    @Test
    void should_SumIncomeAndExpenseSeparately_AndComputeBalance() throws Exception {
      var catId = createCategory(userId, "Misc");
      createTransaction(userId, catId, 5000L, INCOME, EUR, LocalDate.of(2026, Month.MARCH, 5));
      createTransaction(userId, catId, 2500L, INCOME, EUR, LocalDate.of(2026, Month.MARCH, 12));
      createTransaction(userId, catId, 1000L, EXPENSE, EUR, LocalDate.of(2026, Month.MARCH, 15));

      var summary = getSummary(userId);

      assertThat(summary)
          .returns(7500L, MonthlySummary::income)
          .returns(1000L, MonthlySummary::expense)
          .returns(6500L, MonthlySummary::balance)
          .returns(2, MonthlySummary::incomeCount)
          .returns(1, MonthlySummary::expenseCount)
          .returns(0, MonthlySummary::excludedTransactionCount);
    }
  }

  @Nested
  class MixedCurrencies {

    @Test
    void should_SumMatchingCurrency_And_CountOthersAsExcluded() throws Exception {
      var catId = createCategory(userId, "Travel");
      createTransaction(userId, catId, 2000L, EXPENSE, EUR, LocalDate.of(2026, Month.MARCH, 10));
      createTransaction(userId, catId, 4000L, INCOME, EUR, LocalDate.of(2026, Month.MARCH, 11));
      createTransaction(userId, catId, 3000L, EXPENSE, USD, LocalDate.of(2026, Month.MARCH, 10));
      createTransaction(userId, catId, 500L, INCOME, GBP, LocalDate.of(2026, Month.MARCH, 11));

      var summary = getSummary(userId);

      assertThat(summary)
          .returns(4000L, MonthlySummary::income)
          .returns(2000L, MonthlySummary::expense)
          .returns(2000L, MonthlySummary::balance)
          .returns(1, MonthlySummary::incomeCount)
          .returns(1, MonthlySummary::expenseCount)
          .returns(2, MonthlySummary::excludedTransactionCount);
    }
  }

  @Nested
  class BoundaryDates {

    @Test
    void should_IncludeBoundaryTransactions_When_OnFirstAndLastDayOfMonth() throws Exception {
      var catId = createCategory(userId, "Bills");
      createTransaction(userId, catId, 100L, EXPENSE, EUR, LocalDate.of(2026, Month.MARCH, 1));
      createTransaction(userId, catId, 200L, EXPENSE, EUR, LocalDate.of(2026, Month.MARCH, 31));
      createTransaction(userId, catId, 999L, EXPENSE, EUR, LocalDate.of(2026, Month.FEBRUARY, 28));
      createTransaction(userId, catId, 999L, EXPENSE, EUR, LocalDate.of(2026, Month.APRIL, 1));

      var summary = getSummary(userId);

      assertThat(summary)
          .returns(300L, MonthlySummary::expense)
          .returns(2, MonthlySummary::expenseCount);
    }
  }

  @Nested
  class OwnerIsolation {

    @Test
    void should_NotCountOtherUsersTransactions() throws Exception {
      var myCat = createCategory(userId, "Mine");
      var otherCat = createCategory(otherUserId, "Other");
      createTransaction(userId, myCat, 1000L, EXPENSE, EUR, LocalDate.of(2026, Month.MARCH, 10));
      createTransaction(
          otherUserId, otherCat, 9999L, EXPENSE, EUR, LocalDate.of(2026, Month.MARCH, 10));
      createTransaction(
          otherUserId, otherCat, 8888L, INCOME, EUR, LocalDate.of(2026, Month.MARCH, 10));

      var summary = getSummary(userId);

      assertThat(summary)
          .returns(1000L, MonthlySummary::expense)
          .returns(0L, MonthlySummary::income)
          .returns(1, MonthlySummary::expenseCount)
          .returns(0, MonthlySummary::incomeCount);
    }
  }

  @Nested
  class Validation {

    @Test
    void should_Return401_When_NotAuthenticated() {
      var result = mvc.get().uri("/v1/transactions/summary?month=2026-03&currency=EUR").exchange();
      assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidSummaryRequests")
    void should_Return400_When_InvalidRequest(String uri) {
      var result = mvc.get().uri(uri).with(jwtForUser(userId)).exchange();
      assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    static Stream<Named<String>> invalidSummaryRequests() {
      return Stream.of(
          Named.of("Invalid month format", "/v1/transactions/summary?month=2026-13&currency=EUR"),
          Named.of("Currency too long", "/v1/transactions/summary?month=2026-03&currency=EURO"),
          Named.of("Unknown currency", "/v1/transactions/summary?month=2026-03&currency=ZZZ"),
          Named.of("Missing month", "/v1/transactions/summary?currency=EUR"),
          Named.of("Missing currency", "/v1/transactions/summary?month=2026-03"));
    }
  }

  @Nested
  class Trend {
    @Test
    void should_CountExcludedTransactionsPerMonth_When_CurrenciesDiffer() throws Exception {
      // Given
      var category = createCategory(userId, "Travel");
      var february = LocalDate.of(2026, Month.FEBRUARY, 10);
      var march = february.plusMonths(1);
      createTransaction(userId, category, 700L, EXPENSE, USD, february);
      createTransaction(userId, category, 300L, INCOME, EUR, february);
      createTransaction(userId, category, 900L, EXPENSE, GBP, march);
      createTransaction(userId, category, 200L, INCOME, EUR, march);

      // When
      var trend = getTrend(userId, "2026-02", USD);

      // Then
      assertThat(trend)
          .extracting(
              MonthlySummary::month,
              MonthlySummary::currency,
              MonthlySummary::income,
              MonthlySummary::expense,
              MonthlySummary::excludedTransactionCount)
          .containsExactly(tuple("2026-02", USD, 0L, 700L, 1), tuple(MARCH, USD, 0L, 0L, 2));
    }

    @Test
    void should_ReturnOneBucketPerMonth_OldestFirst() throws Exception {
      var catId = createCategory(userId, "Misc");
      createTransaction(userId, catId, 1000L, EXPENSE, EUR, LocalDate.of(2026, Month.JANUARY, 5));
      createTransaction(userId, catId, 2000L, INCOME, EUR, LocalDate.of(2026, Month.FEBRUARY, 12));
      createTransaction(userId, catId, 500L, EXPENSE, EUR, LocalDate.of(2026, Month.MARCH, 20));

      var trend = getTrend(userId, "2026-01");

      assertThat(trend)
          .extracting(MonthlySummary::month, MonthlySummary::income, MonthlySummary::expense)
          .containsExactly(
              tuple("2026-01", 0L, 1000L), tuple("2026-02", 2000L, 0L), tuple(MARCH, 0L, 500L));
    }

    @Test
    void should_ZeroFillEmptyMonths() throws Exception {
      var catId = createCategory(userId, "Misc");
      // Only Jan and Mar have transactions; Feb is empty.
      createTransaction(userId, catId, 1000L, EXPENSE, EUR, LocalDate.of(2026, Month.JANUARY, 5));
      createTransaction(userId, catId, 500L, EXPENSE, EUR, LocalDate.of(2026, Month.MARCH, 20));

      var trend = getTrend(userId, "2026-01");

      assertThat(trend).hasSize(3);
      assertThat(trend.get(1))
          .returns("2026-02", MonthlySummary::month)
          .returns(0L, MonthlySummary::income)
          .returns(0L, MonthlySummary::expense)
          .returns(0L, MonthlySummary::balance)
          .returns(0, MonthlySummary::incomeCount)
          .returns(0, MonthlySummary::expenseCount)
          .returns(0, MonthlySummary::excludedTransactionCount)
          .returns(EUR, MonthlySummary::currency);
    }

    @Test
    void should_ReturnSingleBucket_When_FromEqualsTo() throws Exception {
      var catId = createCategory(userId, "Misc");
      createTransaction(userId, catId, 7500L, INCOME, EUR, LocalDate.of(2026, Month.MARCH, 5));

      var trend = getTrend(userId, MARCH);

      assertThat(trend)
          .singleElement()
          .returns(MARCH, MonthlySummary::month)
          .returns(7500L, MonthlySummary::income);
    }

    @Test
    void should_NotIncludeOtherUsersTransactions() throws Exception {
      var myCat = createCategory(userId, "Mine");
      var otherCat = createCategory(otherUserId, "Other");
      createTransaction(userId, myCat, 1000L, EXPENSE, EUR, LocalDate.of(2026, Month.FEBRUARY, 10));
      createTransaction(
          otherUserId, otherCat, 9999L, EXPENSE, EUR, LocalDate.of(2026, Month.FEBRUARY, 10));

      var trend = getTrend(userId, "2026-01");

      assertThat(trend)
          .extracting(MonthlySummary::month, MonthlySummary::expense)
          .containsExactly(tuple("2026-01", 0L), tuple("2026-02", 1000L), tuple(MARCH, 0L));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidTrendRequests")
    void should_Return400_When_InvalidRequest(String uri) {
      var result = mvc.get().uri(uri).with(jwtForUser(userId)).exchange();
      assertThat(result).hasStatus(HttpStatus.BAD_REQUEST);
    }

    static Stream<Named<String>> invalidTrendRequests() {
      return Stream.of(
          Named.of(
              "From after to",
              "/v1/transactions/summary/trend?from=2026-05&to=2026-03&currency=EUR"),
          Named.of(
              "Range exceeds 24-month cap",
              "/v1/transactions/summary/trend?from=2024-01&to=2026-01&currency=EUR"),
          Named.of(
              "From malformed",
              "/v1/transactions/summary/trend?from=2026-13&to=2026-05&currency=EUR"),
          Named.of("Missing from", "/v1/transactions/summary/trend?to=2026-05&currency=EUR"));
    }

    @Test
    void should_Return401_When_NotAuthenticated() {
      var result =
          mvc.get()
              .uri("/v1/transactions/summary/trend?from=2026-01&to=2026-03&currency=EUR")
              .exchange();
      assertThat(result).hasStatus(HttpStatus.UNAUTHORIZED);
    }
  }
}
