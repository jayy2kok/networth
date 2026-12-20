package com.networth.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request body for {@code PUT /api/profile/goals/settings} (Issue #37). The toggle controls whether
 * the two-pass goal allocation engine spills unallocated investments into goals by nearest target
 * date (maturity waterfall). Manual links are never replaced by the toggle.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GoalSettingsRequest {

  /** When true, unallocated investments are auto-assigned to goals by nearest target date. */
  private Boolean autoAssignGoals;
}