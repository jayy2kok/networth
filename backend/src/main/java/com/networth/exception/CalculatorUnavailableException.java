package com.networth.exception;

/**
 * Signals that a calculator could not be executed for internal reasons — e.g. a buggy compute
 * function left a required field unmapped or produced an unparseable value — so the client should
 * treat the result as undefined (HTTP 503, CALCULATION_UNAVAILABLE).
 */
public class CalculatorUnavailableException extends RuntimeException {

  /**
   * Creates the exception for a calculator that failed to produce a complete result.
   *
   * @param id the calculator id that failed
   * @param cause the underlying compute failure
   */
  public CalculatorUnavailableException(String id, Throwable cause) {
    super("Calculator is temporarily unavailable: " + id, cause);
  }
}