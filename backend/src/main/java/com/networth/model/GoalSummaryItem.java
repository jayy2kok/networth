package com.networth.model;

import java.time.LocalDate;
import java.util.List;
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

  /** INR value pinned to this goal by explicit manual {@code allocations[]} links (Issue #37). */
  private Double manualAllocatedInr;

  /** INR value spilled into this goal by the auto-assign maturity waterfall (Issue #37). */
  private Double autoAllocatedInr;

  /** Effective INR corpus backing this goal: manual + auto when allocated, else currentValueInr. */
  private Double effectiveCurrentInr;

  /** MANUAL_LINKS | AUTO_ASSIGNED | MIXED | MANUAL_FALLBACK. */
  private GoalFundingMode fundingMode;

  /** Resolved manual links (first) and auto-assigned slices; empty when none. */
  private List<GoalAllocationItem> allocations;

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