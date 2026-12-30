package com.budget.buddy.budget_buddy_api.transaction;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.budget.buddy.budget_buddy_api.base.crudl.ownable.OwnerIdProvider;
import com.budget.buddy.budget_buddy_api.base.exception.ValidationException;
import java.util.Currency;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class TransactionSummaryServiceTest {
  @Mock private TransactionSummaryRepository repository;
  @Mock private OwnerIdProvider<UUID> ownerIdProvider;
  @InjectMocks private TransactionSummaryService service;

  @Nested
  class GetSummary {
    @Test
    void should_RejectInvalidMonth_When_CalledOutsideMvc() {
      // Given
      var currency = Currency.getInstance("EUR");

      // When & Then
      assertThatThrownBy(() -> service.getSummary("2026-13", currency))
          .isInstanceOf(ValidationException.class)
          .hasMessageContaining("month")
          .hasMessageContaining("2026-13");
    }
  }
}
