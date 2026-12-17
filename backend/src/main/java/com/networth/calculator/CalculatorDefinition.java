package com.networth.calculator;

import java.util.List;
import java.util.Map;

/**
 * Immutable definition of one public calculator (PUB-1): metadata, input schema, assumptions and a
 * pure compute function. One definition powers all delivery channels (page, REST, later MCP/CLI) —
 * adding a calculator is authoring one definition, not four integrations.
 */
public record CalculatorDefinition(
    String id,
    String displayName,
    CalculatorCategory category,
    String description,
    List<InputField> inputSchema,
    List<String> assumptions,
    ComputeFunction compute) {

  /** Compact constructor that defensively copies the input schema and assumptions. */
  public CalculatorDefinition {
    inputSchema = List.copyOf(inputSchema);
    assumptions = List.copyOf(assumptions);
  }

  /** Pure, deterministic computation over schema-validated inputs; returns the result map. */
  @FunctionalInterface
  public interface ComputeFunction {

    /** Computes the result from validated inputs; never serialized into API responses. */
    Map<String, Object> compute(Map<String, Object> inputs);
  }
}