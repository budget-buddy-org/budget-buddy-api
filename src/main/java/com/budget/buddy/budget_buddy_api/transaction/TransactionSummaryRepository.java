package com.budget.buddy.budget_buddy_api.transaction;

import java.time.LocalDate;
import java.util.Currency;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.Repository;

public interface TransactionSummaryRepository extends Repository<TransactionEntity, UUID> {

  @Query(
      """
      SELECT
          COALESCE(SUM(amount) FILTER (WHERE currency = :currency AND type = 'INCOME'),  0) AS income,
          COALESCE(SUM(amount) FILTER (WHERE currency = :currency AND type = 'EXPENSE'), 0) AS expense,
          COALESCE(COUNT(*)    FILTER (WHERE currency = :currency AND type = 'INCOME'),  0) AS income_count,
          COALESCE(COUNT(*)    FILTER (WHERE currency = :currency AND type = 'EXPENSE'), 0) AS expense_count,
          COALESCE(COUNT(*)    FILTER (WHERE currency <> :currency),                     0) AS excluded_count
      FROM transactions
      WHERE owner_id = :ownerId
        AND date BETWEEN :rangeStart AND :rangeEnd
      """)
  TransactionSummaryRow getSummary(
      UUID ownerId, LocalDate rangeStart, LocalDate rangeEnd, Currency currency);

  @Query(
      """
      SELECT
          date_trunc('month', date)::date                                                   AS month_start,
          COALESCE(SUM(amount) FILTER (WHERE currency = :currency AND type = 'INCOME'),  0) AS income,
          COALESCE(SUM(amount) FILTER (WHERE currency = :currency AND type = 'EXPENSE'), 0) AS expense,
          COALESCE(COUNT(*)    FILTER (WHERE currency = :currency AND type = 'INCOME'),  0) AS income_count,
          COALESCE(COUNT(*)    FILTER (WHERE currency = :currency AND type = 'EXPENSE'), 0) AS expense_count,
          COALESCE(COUNT(*)    FILTER (WHERE currency <> :currency),                     0) AS excluded_count
      FROM transactions
      WHERE owner_id = :ownerId
        AND date BETWEEN :rangeStart AND :rangeEnd
      GROUP BY 1
      """)
  List<TransactionTrendBucket> getTrend(
      UUID ownerId, LocalDate rangeStart, LocalDate rangeEnd, Currency currency);
}
