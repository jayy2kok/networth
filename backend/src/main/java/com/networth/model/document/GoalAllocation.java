package com.networth.model.document;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * A manual percentage link pinning one of the owner's investments or assets to a goal
 * ({@code financial_profiles.goals[].allocations[]}, Issue #37). Validated on create/update:
 * {@code assetType} must be {@code INVESTMENT} or {@code ASSET}, the {@code assetId} must exist in
 * the owner's profile, and each {@code allocationPct} must satisfy {@code 0 < pct <= 100}. The
 * per-{@code (assetType, assetId)} total across all goals may never exceed 100%.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GoalAllocation {

  /** INVESTMENT | ASSET — which collection the {@code assetId} refers to. */
  private String assetType;

  /** {@code InvestmentEntry.id} or {@code AssetEntry.id} owned by the same user. */
  private String assetId;

  /** Percentage of the asset's current INR value attributed to the goal; 0 &lt; pct &le; 100. */
  private Double allocationPct;
}