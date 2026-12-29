package com.budget.buddy.budget_buddy_api.base.validation;

import java.util.Currency;
import java.util.function.Function;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.validation.Errors;
import org.springframework.validation.Validator;
import org.springframework.web.bind.WebDataBinder;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class CurrencyValidator {
  private static final String FIELD = "currency";

  public static <T> void register(
      WebDataBinder binder, Class<T> type, Function<T, String> currency) {
    if (type.isInstance(binder.getTarget())) {
      binder.addValidators(
          Validator.forInstanceOf(type, (body, errors) -> validate(currency.apply(body), errors)));
    }
  }

  private static void validate(String code, Errors errors) {
    // The generated constraints already report missing and malformed codes.
    if (errors.hasFieldErrors(FIELD)) {
      return;
    }
    try {
      Currency.getInstance(code);
    } catch (IllegalArgumentException _) {
      errors.rejectValue(FIELD, "currency.invalid", "Invalid currency code");
    }
  }
}
