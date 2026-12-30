package com.budget.buddy.api.category;

import java.util.UUID;

public record CategorySummaryRow(
    UUID categoryId,
    String categoryName,
    Long monthlyBudget,
    long spent,
    int transactionCount,
    int excludedTransactionCount) {}
