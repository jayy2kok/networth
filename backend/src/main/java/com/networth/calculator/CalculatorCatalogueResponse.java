package com.networth.calculator;

import java.util.List;

/**
 * Catalogue envelope returned by {@code GET /api/v1/calculators} (PUB-3), matching the OpenAPI
 * {@code CalculatorCatalogueResponse} shape ({@code {"calculators": [...]}}).
 */
public record CalculatorCatalogueResponse(List<CalculatorSummary> calculators) {}