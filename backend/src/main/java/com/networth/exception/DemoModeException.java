package com.networth.exception;

/**
 * Thrown when the public demo account invokes a restricted external, costly, or credential-creating
 * action. Mapped to HTTP 403 by {@link GlobalExceptionHandler}.
 */
public class DemoModeException extends RuntimeException {

  /** Creates the exception with the client-facing message. */
  public DemoModeException(String message) {
    super(message);
  }
}
