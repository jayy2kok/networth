package com.networth.model;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Aggregated goal progress embedded in {@link DashboardSummary} (Issue #34). Computed by
 * {@code CalculationService} on every read; never persisted. Mirrors the OpenAPI {@code
 * GoalsSummary} schema.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GoalsSummary {

  private Integer total;
  private Integer onTrack;
  private Integer behind;
  private Integer completed;
  private Double totalTargetInr;
  private Double totalCurrentInr;

  /** Resolved auto-assign flag; legacy documents without the field read as true (Issue #37). */
  private Boolean autoAssignGoals;

  /** Investment INR value left unallocated after manual links and the auto-assign waterfall. */
  private Double unallocatedInvestmentsInr;

  private List<GoalSummaryItem> items;
}