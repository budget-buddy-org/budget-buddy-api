package com.budget.buddy.budget_buddy_api.category;

import java.time.LocalDate;
import java.util.Currency;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jdbc.repository.query.Query;
import org.springframework.data.repository.Repository;

public interface CategorySummaryRepository extends Repository<CategoryEntity, UUID> {

  @Query(
      """
      SELECT c.id    AS category_id,
             c.name  AS category_name,
             c.monthly_budget,
             COALESCE(SUM(t.amount) FILTER (WHERE t.currency = :currency), 0)  AS spent,
             COALESCE(COUNT(*)      FILTER (WHERE t.currency = :currency), 0)  AS transaction_count,
             COALESCE(COUNT(*)      FILTER (WHERE t.currency <> :currency), 0) AS excluded_transaction_count
      FROM categories c
      LEFT JOIN transactions t
             ON t.category_id = c.id
            AND t.owner_id    = :ownerId
            AND t.type        = 'EXPENSE'
            AND t.date BETWEEN :monthStart AND :monthEnd
      WHERE c.owner_id = :ownerId
      GROUP BY c.id
      ORDER BY c.name
      """)
  List<CategorySummaryRow> getSummary(
      UUID ownerId, LocalDate monthStart, LocalDate monthEnd, Currency currency);
}
