package com.networth.calculator;

/**
 * Widget type of a calculator input field (PUB-1). Serialized in lowercase to match the OpenAPI
 * {@code CalculatorInputField.type} enum (number, currency, percent, date, select, boolean).
 */
public enum InputType {
  NUMBER("number"),
  CURRENCY("currency"),
  PERCENT("percent"),
  DATE("date"),
  SELECT("select"),
  BOOLEAN("boolean");

  private final String value;

  InputType(String value) {
    this.value = value;
  }

  /** Lowercase value used in the public API. */
  public String value() {
    return value;
  }
}