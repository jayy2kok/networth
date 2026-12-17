package com.networth.calculator;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * API-facing input field (PUB-1), matching the OpenAPI {@code CalculatorInputField} shape:
 * {@code default} is string-encoded and the allowed select values are under the {@code enum} key.
 */
public record CalculatorField(
    String name,
    String label,
    String type,
    boolean required,
    Double min,
    Double max,
    @JsonProperty("default") String defaultValue,
    @JsonProperty("enum") List<String> enumValues,
    String unit) {}