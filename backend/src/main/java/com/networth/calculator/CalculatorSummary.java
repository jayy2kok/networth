package com.networth.calculator;

/**
 * Catalogue list item for the public index (PUB-3); serialized as the OpenAPI {@code
 * CalculatorCatalogueItem}.
 */
public record CalculatorSummary(
    String id, String name, String description, CalculatorCategory category, String url) {}