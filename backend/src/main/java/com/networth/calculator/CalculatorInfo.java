package com.networth.calculator;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;

/**
 * Full calculator definition returned by {@code GET /api/v1/calculators/{id}} (PUB-4), matching the
 * OpenAPI {@code CalculatorDefinition} shape.
 */
public record CalculatorInfo(
    String id,
    String name,
    String description,
    CalculatorCategory category,
    String url,
    @JsonProperty("input_schema") List<CalculatorField> inputSchema,
    Map<String, String> defaults,
    List<String> assumptions) {}