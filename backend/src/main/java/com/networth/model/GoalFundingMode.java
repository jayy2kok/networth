package com.networth.model;

/**
 * How a goal's effective current value (and therefore its derived metrics) was determined by the
 * goal allocation engine (Issue #37).
 */
public enum GoalFundingMode {

  /** Funded exclusively by manual {@code allocations[]} links; no waterfall slice was needed. */
  MANUAL_LINKS,

  /** Funded exclusively by the auto-assign maturity waterfall. */
  AUTO_ASSIGNED,

  /** Funded by a combination of manual links and auto-assigned waterfall slices. */
  MIXED,

  /** Auto-assign off and no manual links: the goal falls back to its tracked current value. */
  MANUAL_FALLBACK
}