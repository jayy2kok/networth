package com.networth.calculator;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;

/**
 * Result of a calculator execution (PUB-5), matching the OpenAPI {@code CalculatorResult} shape:
 * validated {@code inputs} (defaults applied), computed {@code result}, {@code assumptions} and the
 * canonical {@code calculator_url}.
 */
public record CalculatorExecution(
    @JsonProperty("calculator_id") String calculatorId,
    String name,
    Map<String, Object> inputs,
    Map<String, Object> result,
    List<String> assumptions,
    @JsonProperty("calculator_url") String calculatorUrl) {}