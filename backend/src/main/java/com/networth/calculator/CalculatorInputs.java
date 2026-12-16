package com.networth.calculator;

import java.util.Map;

/**
 * Defensive coercion helpers for calculator compute functions. Values arrive from the validating
 * service as {@code Number}/{@code Boolean}/{@code String}; compute functions use these to read
 * fields with a stable type without repeated casting.
 */
final class CalculatorInputs {

  private CalculatorInputs() {
    // utility class
  }

  static double number(Map<String, Object> inputs, String name) {
    Object value = inputs.get(name);
    return value instanceof Number number ? number.doubleValue() : 0.0;
  }

  static boolean bool(Map<String, Object> inputs, String name) {
    return Boolean.TRUE.equals(inputs.get(name));
  }

  static String string(Map<String, Object> inputs, String name) {
    Object value = inputs.get(name);
    return value == null ? null : value.toString();
  }
}