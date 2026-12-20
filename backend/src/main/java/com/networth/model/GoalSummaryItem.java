package com.networth.model;

import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One goal plus its derived progress metrics, computed by {@code CalculationService} on every read
 * from the live {@code GoalEntry} (Issue #34). Mirrors the OpenAPI {@code GoalSummaryItem} schema.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GoalSummaryItem {

  private String id;
  private String name;

  /** EMERGENCY | EDUCATION | WEDDING | HOME | CAR | VACATION | RETIREMENT | CUSTOM. */
  private String category;

  private LocalDate targetDate;
  private Double targetAmount;
  private Double currentValue;
  private String currency;
  private Double targetAmountInr;
  private Double currentValueInr;

  /** Current value as a percentage of target, clamped to 0-100, one decimal place. */
  private Double fundedPct;

  /** Monthly savings needed; null when the target date has passed and the goal is unfunded. */
  private Double requiredMonthlyContribution;

  /** ON_TRACK | BEHIND | COMPLETED. */
  private String status;

  /** ISO YYYY-MM month when the corpus alone compounds to target; null when unreachable. */
  private String projectedCompletion;

  /** Whole months between today and the target date (0 when the date has passed). */
  private Integer monthsRemaining;
}