package com.budget.buddy.budget_buddy_api.base.validation;

import static org.assertj.core.api.Assertions.assertThat;

import com.budget.buddy.budget_buddy_contracts.generated.model.UserPreferencesWrite;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.WebDataBinder;

class CurrencyValidatorTest {
  private static WebDataBinder binderFor(Object target) {
    var binder = new WebDataBinder(target);
    CurrencyValidator.register(binder, UserPreferencesWrite.class, UserPreferencesWrite::currency);
    return binder;
  }

  @Nested
  class Registration {
    @Test
    void should_SkipUnrelatedTargets() {
      // Given
      var target = new Object();

      // When
      var binder = binderFor(target);

      // Then
      assertThat(binder.getValidators()).isEmpty();
    }
  }

  @Nested
  class Validate {
    @ParameterizedTest
    @ValueSource(strings = {"EUR", "USD", "JPY"})
    void should_AcceptRecognizedCurrency(String code) {
      // Given
      var binder = binderFor(new UserPreferencesWrite("en", code, "UTC"));

      // When
      binder.validate();

      // Then
      assertThat(binder.getBindingResult().getAllErrors()).isEmpty();
    }

    @Test
    void should_RejectCurrency_When_CodeIsUnknown() {
      // Given
      var binder = binderFor(new UserPreferencesWrite("en", "ZZZ", "UTC"));

      // When
      binder.validate();

      // Then
      assertThat(binder.getBindingResult().getFieldErrors())
          .singleElement()
          .returns("currency", FieldError::getField)
          .returns("currency.invalid", FieldError::getCode)
          .returns("Invalid currency code", FieldError::getDefaultMessage);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"euro", "usd"})
    void should_PreserveSingleError_When_ContractValidationAlreadyFailed(String code) {
      // Given
      var binder = binderFor(new UserPreferencesWrite("en", code, "UTC"));
      binder.getBindingResult().rejectValue("currency", "contract");

      // When
      binder.validate();

      // Then
      assertThat(binder.getBindingResult().getFieldErrors())
          .singleElement()
          .returns("contract", FieldError::getCode);
    }
  }
}
