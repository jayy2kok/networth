package com.networth.calculator;

import java.util.List;

/**
 * One input field of a calculator's schema (PUB-1). {@code defaultValue} is kept in its natural
 * typed form (a number, boolean, date string, or select value) so the definition's {@code defaults}
 * map carries real values; the public API schema additionally encodes it as a string.
 */
public record InputField(
    String name,
    String label,
    InputType type,
    boolean required,
    Double min,
    Double max,
    Object defaultValue,
    List<String> enumValues,
    String unit) {

  /** Compact constructor that defensively copies the enum-value list. */
  public InputField {
    enumValues = enumValues == null ? List.of() : List.copyOf(enumValues);
  }
}