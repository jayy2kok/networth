package com.networth.calculator;

import java.util.Map;

/**
 * Request body for {@code POST /api/v1/calculators/{id}} (PUB-5): the input values keyed by the
 * calculator's {@code input_schema} field names. An absent or empty {@code inputs} map is valid and
 * simply fails validation for required fields.
 */
public record CalculatorExecuteRequest(Map<String, Object> inputs) {}