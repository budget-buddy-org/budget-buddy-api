package com.budget.buddy.budget_buddy_api.transaction;

import java.time.LocalDate;
import org.springframework.data.relational.core.mapping.Embedded;

/**
 * One calendar-month bucket emitted by the trend query: the month it represents paired with the
 * aggregated {@link TransactionSummaryRow} for that month.
 */
public record TransactionTrendBucket(
    LocalDate monthStart,
    @Embedded(onEmpty = Embedded.OnEmpty.USE_EMPTY) TransactionSummaryRow row) {}
