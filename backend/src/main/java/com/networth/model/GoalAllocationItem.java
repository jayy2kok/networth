package com.networth.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * One resolved allocation on a goal summary item, computed at read time by the goal allocation
 * engine (Issue #37). Manual links are emitted first, then auto-assigned waterfall slices.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GoalAllocationItem {

  /** INVESTMENT | ASSET — which collection the {@code assetId} refers to. */
  private String assetType;

  /** {@code InvestmentEntry.id} or {@code AssetEntry.id} the allocation was resolved against. */
  private String assetId;

  /** Display name of the linked investment or asset. */
  private String name;

  /** MANUAL for an explicit goal link, AUTO for a Pass-2 waterfall slice. */
  private String allocationMode;

  /** Percentage of the asset's current INR value attributed to this allocation. */
  private Double allocationPct;

  /** INR value drawn from the asset into the goal by this allocation. */
  private Double allocatedAmountInr;

  /** The asset's current INR value at allocation time. */
  private Double assetCurrentValueInr;
}