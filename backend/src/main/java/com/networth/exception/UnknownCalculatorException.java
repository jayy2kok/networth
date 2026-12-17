package com.networth.exception;

/**
 * Signals that a public calculator id is not present in the registry (HTTP 404,
 * UNKNOWN_CALCULATOR).
 */
public class UnknownCalculatorException extends RuntimeException {

  /**
   * Creates the exception for an unknown calculator id.
   *
   * @param id the requested calculator id
   */
  public UnknownCalculatorException(String id) {
    super("Unknown calculator: " + id);
  }
}