package com.networth.calculator;

import jakarta.validation.constraints.NotNull;
import java.util.Map;

/**
 * Request body for {@code POST /api/v1/calculators/{id}} (PUB-5): the input values keyed by the
 * calculator's {@code input_schema} field names. {@code inputs} is required by the OpenAPI contract
 * ({@code CalculatorExecuteRequest.required: [inputs]}); a missing {@code inputs} key or an absent
 * body is a 400 BAD_REQUEST.
 */
public record CalculatorExecuteRequest(@NotNull Map<String, Object> inputs) {}