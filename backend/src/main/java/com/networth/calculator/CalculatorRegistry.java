package com.networth.calculator;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Code-driven registry of every public calculator (PUB-1). Definitions are contributed as
 * {@link CalculatorDefinition} beans; lookups are O(1) and the catalogue is sorted by category then
 * id (PUB-3). The registry is the single source of truth for the public calculator surface.
 */
@Component
public class CalculatorRegistry {

  private final Map<String, CalculatorDefinition> byId;
  private final List<CalculatorDefinition> sorted;

  /** Collects every calculator definition bean registered in the Spring context. */
  public CalculatorRegistry(List<CalculatorDefinition> definitions) {
    Map<String, CalculatorDefinition> index = new LinkedHashMap<>();
    for (CalculatorDefinition definition : definitions) {
      index.put(definition.id(), definition);
    }
    this.byId = Map.copyOf(index);
    this.sorted =
        definitions.stream()
            .sorted(
                Comparator.comparing(CalculatorDefinition::category)
                    .thenComparing(CalculatorDefinition::id))
            .toList();
  }

  /** Looks up a calculator by slug/id. */
  public Optional<CalculatorDefinition> find(String id) {
    return Optional.ofNullable(byId.get(id));
  }

  /** Every calculator, sorted by category then id (PUB-3). */
  public List<CalculatorDefinition> all() {
    return sorted;
  }
}