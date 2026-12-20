package com.networth.model.document;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * A financial savings goal stored in {@code financial_profiles.goals[]}.
 *
 * <p>INR-normalized values ({@code targetAmountInr}, {@code currentValueInr}) are server-computed
 * via {@code ExchangeRateService}. Derived metrics (fundedPct, requiredMonthlyContribution, status,
 * projectedCompletion, monthsRemaining) are computed on every read by {@code CalculationService}
 * and are never persisted on this entry.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GoalEntry {

  /** Server-generated UUID. */
  private String id;

  /** Required, trimmed, max 80 characters. */
  private String name;

  /** EMERGENCY | EDUCATION | WEDDING | HOME | CAR | VACATION | RETIREMENT | CUSTOM. */
  private String category;

  /** Corpus target amount in the goal currency; required and strictly positive. */
  private Double targetAmount;

  /** Server-computed target amount in INR via the exchange-rate service. */
  private Double targetAmountInr;

  /** ISO 4217 currency code; defaults to the user profile currency (INR fallback). */
  private String currency;

  /** Amount already saved towards the goal; non-negative, defaults to 0.0. */
  private Double currentValue;

  /** Server-computed current value in INR via the exchange-rate service. */
  private Double currentValueInr;

  /** ISO YYYY-MM-DD target date; must be strictly in the future at create/update. */
  private LocalDate targetDate;

  /** Optional notes; trimmed if set, max 500 characters. */
  private String notes;

  /**
   * Optional manual percentage links pinning the owner's investments/assets to this goal. Validated
   * on create/update by {@code ProfileService} (Issue #37). Initialised to an empty list so callers
   * never get null.
   */
  @Builder.Default private List<GoalAllocation> allocations = new ArrayList<>();

  private Instant createdAt;
  private Instant updatedAt;
}