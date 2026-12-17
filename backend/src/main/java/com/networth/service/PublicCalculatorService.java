package com.networth.service;

import com.networth.calculator.CalculatorDefinition;
import com.networth.calculator.CalculatorExecution;
import com.networth.calculator.CalculatorField;
import com.networth.calculator.CalculatorInfo;
import com.networth.calculator.CalculatorRegistry;
import com.networth.calculator.CalculatorSummary;
import com.networth.calculator.InputField;
import com.networth.calculator.InputType;
import com.networth.exception.CalculatorUnavailableException;
import com.networth.exception.FieldError;
import com.networth.exception.InvalidArgumentsException;
import com.networth.exception.UnknownCalculatorException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Read and execute the public calculator registry (PUB-3/4/5). Reading maps registry definitions to
 * API DTOs; executing validates inputs against each field's schema (required, min/max, enum, date
 * format, numeric/boolean coercion), applies defaults, invokes the pure compute function and wraps
 * the echo of validated inputs plus assumptions in a {@link CalculatorExecution}.
 */
@Service
public class PublicCalculatorService {

  private final CalculatorRegistry registry;
  private final String calculatorBaseUrl;

  /**
   * Creates the service backed by the code-driven registry.
   *
   * @param registry the calculator registry (single source of truth)
   * @param calculatorBaseUrl origin of the public calculator surface, used for {@code
   *     calculator_url} links
   */
  public PublicCalculatorService(
      CalculatorRegistry registry,
      @Value("${public-api.calculator-base-url:http://localhost:5050}") String calculatorBaseUrl) {
    this.registry = registry;
    this.calculatorBaseUrl = stripTrailingSlash(calculatorBaseUrl);
  }

  /** The whole catalogue, sorted by category then id (PUB-3). */
  public List<CalculatorSummary> list() {
    return registry.all().stream().map(this::toSummary).toList();
  }

  /** A single calculator definition with its full input schema (PUB-4). */
  public CalculatorInfo get(String id) {
    return toInfo(require(id));
  }

  /**
   * Validates inputs against the calculator schema, applies defaults, executes the compute function
   * and returns the execution envelope (PUB-5).
   *
   * @param id the calculator id
   * @param rawInputs the client-supplied input values keyed by field name (may be empty)
   */
  public CalculatorExecution execute(String id, Map<String, Object> rawInputs) {
    CalculatorDefinition definition = require(id);
    Map<String, Object> inputs = rawInputs == null ? Map.of() : rawInputs;
    Map<String, Object> validated = validate(definition, inputs);

    Map<String, Object> result;
    try {
      result = definition.compute().compute(validated);
    } catch (RuntimeException ex) {
      throw new CalculatorUnavailableException(id, ex);
    }

    return new CalculatorExecution(
        definition.id(),
        definition.displayName(),
        validated,
        result,
        definition.assumptions(),
        canonicalUrl(definition.id()));
  }

  private CalculatorDefinition require(String id) {
    return registry.find(id).orElseThrow(() -> new UnknownCalculatorException(id));
  }

  /** Validates the raw inputs against the schema and returns defaults-applied, typed values. */
  private Map<String, Object> validate(
      CalculatorDefinition definition, Map<String, Object> inputs) {
    List<FieldError> errors = new ArrayList<>();
    Map<String, Object> validated = new LinkedHashMap<>();

    for (InputField field : definition.inputSchema()) {
      Object raw = inputs.containsKey(field.name()) ? inputs.get(field.name()) : null;
      Object value = coerce(field, raw, errors);
      if (value != null) {
        validated.put(field.name(), value);
      } else {
        validated.put(field.name(), coerceDefault(field));
      }
    }

    if (!errors.isEmpty()) {
      throw new InvalidArgumentsException(errors);
    }
    return validated;
  }

  /**
   * Coerces one raw input to its schema type and checks its constraints. Returns {@code null} when
   * the input was absent (the default will be substituted by the caller) and records an error when
   * a present value is missing, out of range or not parseable.
   */
  private Object coerce(InputField field, Object raw, List<FieldError> errors) {
    if (raw == null) {
      if (field.required()) {
        errors.add(new FieldError(field.name(), "Is required."));
      }
      return null;
    }
    switch (field.type()) {
      case BOOLEAN:
        if (raw instanceof Boolean bool) {
          return bool;
        }
        if (raw instanceof String text) {
          String lower = text.toLowerCase(Locale.ROOT);
          if ("true".equals(lower) || "false".equals(lower)) {
            return Boolean.parseBoolean(lower);
          }
        }
        errors.add(new FieldError(field.name(), "Must be a boolean."));
        return null;
      case NUMBER, CURRENCY, PERCENT:
        return coerceNumber(field, raw, errors);
      case DATE:
        if (raw instanceof String date && isIsoDate(date)) {
          return date;
        }
        errors.add(new FieldError(field.name(), "Must be a date in YYYY-MM-DD format."));
        return null;
      case SELECT:
        String selection = raw.toString();
        if (field.enumValues().contains(selection)) {
          return selection;
        }
        String allowed = String.join(", ", field.enumValues());
        errors.add(new FieldError(field.name(), "Must be one of: " + allowed + "."));
        return null;
      default:
        return null;
    }
  }

  private Object coerceNumber(InputField field, Object raw, List<FieldError> errors) {
    Double value;
    if (raw instanceof Number number) {
      value = number.doubleValue();
    } else if (raw instanceof String text) {
      try {
        value = Double.parseDouble(text.trim());
      } catch (NumberFormatException ex) {
        errors.add(new FieldError(field.name(), "Must be a number."));
        return null;
      }
    } else {
      errors.add(new FieldError(field.name(), "Must be a number."));
      return null;
    }

    if (!Double.isFinite(value)) {
      errors.add(new FieldError(field.name(), "Must be a finite number."));
      return null;
    }
    if (field.min() != null && value < field.min()) {
      errors.add(new FieldError(field.name(), "Must be at least " + plain(field.min()) + "."));
      return null;
    }
    if (field.max() != null && value > field.max()) {
      errors.add(new FieldError(field.name(), "Must be at most " + plain(field.max()) + "."));
      return null;
    }
    return value;
  }

  /** Returns the field's default value in schema-typed form, or {@code null} when unset. */
  private Object coerceDefault(InputField field) {
    Object defaultValue = field.defaultValue();
    if (defaultValue == null) {
      return null;
    }
    if (defaultValue instanceof Boolean
        || defaultValue instanceof String
        || defaultValue instanceof Number) {
      return defaultValue;
    }
    return defaultValue.toString();
  }

  private CalculatorSummary toSummary(CalculatorDefinition definition) {
    return new CalculatorSummary(
        definition.id(),
        definition.displayName(),
        definition.description(),
        definition.category(),
        canonicalUrl(definition.id()));
  }

  private CalculatorInfo toInfo(CalculatorDefinition definition) {
    Map<String, String> defaults = new LinkedHashMap<>();
    List<CalculatorField> fields = new ArrayList<>();
    for (InputField field : definition.inputSchema()) {
      fields.add(toField(field));
      if (field.defaultValue() != null) {
        defaults.put(field.name(), field.defaultValue().toString());
      }
    }
    return new CalculatorInfo(
        definition.id(),
        definition.displayName(),
        definition.description(),
        definition.category(),
        canonicalUrl(definition.id()),
        fields,
        defaults,
        definition.assumptions());
  }

  private CalculatorField toField(InputField field) {
    return new CalculatorField(
        field.name(),
        field.label(),
        field.type().value(),
        field.required(),
        field.min(),
        field.max(),
        field.defaultValue() == null ? null : field.defaultValue().toString(),
        field.enumValues(),
        field.unit());
  }

  private String canonicalUrl(String id) {
    return calculatorBaseUrl + "/calculators/" + id;
  }

  private static String stripTrailingSlash(String url) {
    return url != null && url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
  }

  private static boolean isIsoDate(String value) {
    try {
      LocalDate.parse(value);
      return true;
    } catch (DateTimeParseException ex) {
      return false;
    }
  }

  /** Formats a numeric bound without a trailing {@code .0} (12 → "12", 1.5 → "1.5"). */
  private static String plain(Double value) {
    return value % 1.0 == 0.0 ? String.format(Locale.ROOT, "%.0f", value) : Double.toString(value);
  }
}