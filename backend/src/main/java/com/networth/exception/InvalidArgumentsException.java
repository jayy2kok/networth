package com.networth.exception;

import java.util.List;

/**
 * Signals that a calculator execution was rejected because one or more inputs failed schema
 * validation (HTTP 422, INVALID_ARGUMENTS). Carries per-field errors for the RFC 9457 {@code
 * errors} array.
 */
public class InvalidArgumentsException extends RuntimeException {

  private final List<FieldError> errors;

  /**
   * Creates the exception for a set of field errors.
   *
   * @param errors the per-field validation problems, never empty
   */
  public InvalidArgumentsException(List<FieldError> errors) {
    super("Invalid calculator arguments");
    this.errors = List.copyOf(errors);
  }

  /** The per-field validation problems. */
  public List<FieldError> getErrors() {
    return errors;
  }
}