package com.budget.buddy.api.base.exception;

import java.util.NoSuchElementException;

public class EntityNotFoundException extends NoSuchElementException {

  public EntityNotFoundException(String message) {
    super(message);
  }
}
