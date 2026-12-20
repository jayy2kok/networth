package com.networth.service;

import com.networth.model.GoalAllocationItem;
import com.networth.model.GoalFundingMode;
import com.networth.model.document.AssetEntry;
import com.networth.model.document.GoalAllocation;
import com.networth.model.document.GoalEntry;
import com.networth.model.document.InvestmentEntry;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Two-pass goal allocation engine (design doc
 * {@code docs/plans/goals-linked-asset-attribution-design.md}, Issue #37).
 *
 * <p>Pass 1 resolves each goal's explicit {@link GoalAllocation} links against the owner's
 * investments/assets (in INR, negatives clamped to 0), locking that value in as the manual portion
 * and draining it from the linked investment's remaining pool. Links that point at a deleted or
 * unknown asset are skipped silently — the engine never throws on a dangling manual link.
 *
 * <p>Pass 2 (only when auto-assign is enabled; a legacy null {@code autoAssignGoals} reads as true)
 * spills the remaining unallocated investment pool into goals ordered by nearest target date
 * (null dates last, then createdAt, then id), drawing from liquidity tiers T1 (liquid /
 * cash-equivalents / fixed deposits) → T2 (debt / bonds) → T3 (mutual funds / equity / etf / metals
 * / crypto and anything else) → T4 (retirals). Within a tier, larger remaining pools draw first; id
 * breaks ties for determinism. Emitted {@code AUTO} items carry an {@code allocationPct} rounded to
 * one decimal place and the INR slice actually drawn.
 *
 * <p>Pure and deterministic: no I/O, no randomness. The same inputs always produce the same output,
 * which lets {@code CalculationService} and the MCP {@code PortfolioReadService} mirror it exactly.
 */
public final class GoalAllocationEngine {

  /** Tolerance under which a remaining pool or funding need is treated as zero. */
  private static final double EPSILON = 1e-6;

  /** How many percentage digits to keep on emitted allocation items. */
  private static final double PCT_ROUNDING = 10.0;

  private GoalAllocationEngine() {}

  /**
   * Runs both passes over the profile's goals.
   *
   * @return the per-goal allocation results plus the resolved auto-assign flag and the INR value of
   *     every investment left unallocated after Pass 2.
   */
  public static GoalAllocations allocate(
      List<GoalEntry> goals,
      List<InvestmentEntry> investments,
      List<AssetEntry> assets,
      Boolean autoAssignGoals) {
    List<GoalEntry> source = goals != null ? goals : List.of();
    List<InvestmentEntry> invs = investments != null ? investments : List.of();
    List<AssetEntry> assetList = assets != null ? assets : List.of();

    List<WorkingGoal> working = new ArrayList<>();
    Map<GoalEntry, WorkingGoal> byGoal = new IdentityHashMap<>();
    for (GoalEntry goal : source) {
      WorkingGoal wg = new WorkingGoal(goal);
      working.add(wg);
      byGoal.put(goal, wg);
    }

    List<InvestmentPool> pools = new ArrayList<>();
    Map<String, String> investmentNames = new LinkedHashMap<>();
    Map<String, Double> investmentValues = new LinkedHashMap<>();
    for (InvestmentEntry inv : invs) {
      if (inv.getId() == null) {
        continue;
      }
      double value = clampedInr(inv);
      pools.add(new InvestmentPool(inv, value));
      investmentNames.put(inv.getId(), inv.getName());
      investmentValues.put(inv.getId(), value);
    }
    Map<String, String> assetNames = new LinkedHashMap<>();
    Map<String, Double> assetValues = new LinkedHashMap<>();
    for (AssetEntry asset : assetList) {
      if (asset.getId() == null) {
        continue;
      }
      assetNames.put(asset.getId(), asset.getName());
      assetValues.put(asset.getId(), clampedInr(asset));
    }

    // Pass 1 — explicit manual links lock in first.
    for (WorkingGoal wg : working) {
      for (GoalAllocation allocation : allocationsOf(wg.goal)) {
        String assetType = allocation.getAssetType();
        String assetId = allocation.getAssetId();
        Double valueInr;
        String name;
        if ("INVESTMENT".equals(assetType) && investmentValues.containsKey(assetId)) {
          valueInr = investmentValues.get(assetId);
          name = investmentNames.get(assetId);
        } else if ("ASSET".equals(assetType) && assetValues.containsKey(assetId)) {
          valueInr = assetValues.get(assetId);
          name = assetNames.get(assetId);
        } else {
          continue; // linked asset deleted outside ProfileService — skip without throwing.
        }
        double pct = allocation.getAllocationPct() != null ? allocation.getAllocationPct() : 0.0;
        double allocated = valueInr * pct / 100.0;
        if (allocated <= EPSILON) {
          continue;
        }
        wg.manualAllocatedInr += allocated;
        wg.manualItems.add(
            item(assetType, assetId, name, "MANUAL", pct, allocated, valueInr));
        if ("INVESTMENT".equals(assetType)) {
          InvestmentPool pool = findPool(pools, assetId);
          if (pool != null) {
            pool.remaining = Math.max(0.0, pool.remaining - allocated);
          }
        }
      }
    }

    // Pass 2 — auto-assign maturity waterfall.
    boolean autoAssign = autoAssignGoals == null || autoAssignGoals;
    if (autoAssign) {
      List<GoalEntry> ordered = new ArrayList<>(source);
      ordered.sort(goalPriorityComparator());
      pools.sort(poolPriorityComparator());
      for (GoalEntry goal : ordered) {
        WorkingGoal wg = byGoal.get(goal);
        double need = Math.max(0.0, targetInr(goal) - wg.manualAllocatedInr);
        for (InvestmentPool pool : pools) {
          if (need <= EPSILON) {
            break;
          }
          if (pool.remaining <= EPSILON) {
            continue;
          }
          double slice = Math.min(need, pool.remaining);
          pool.remaining = Math.max(0.0, pool.remaining - slice);
          need -= slice;
          wg.autoAllocatedInr += slice;
          double pct = pool.valueInr > 0.0 ? roundPct(slice / pool.valueInr * 100.0) : 0.0;
          wg.autoItems.add(
              item("INVESTMENT", pool.id, pool.name, "AUTO", pct, slice, pool.valueInr));
        }
      }
    }

    double unallocated = 0.0;
    for (InvestmentPool pool : pools) {
      unallocated += pool.remaining;
    }

    List<GoalAllocated> results = new ArrayList<>();
    for (WorkingGoal wg : working) {
      results.add(wg.toResult(autoAssign));
    }
    return new GoalAllocations(results, autoAssign, unallocated);
  }

  /** Default INr pool for an investment: currentValueINR, falling back to currentValue, ≥ 0. */
  private static double clampedInr(InvestmentEntry inv) {
    Double value =
        inv.getCurrentValueINR() != null
            ? inv.getCurrentValueINR()
            : (inv.getCurrentValue() != null ? inv.getCurrentValue() : 0.0);
    return Math.max(0.0, value);
  }

  /** INR value of an asset: currentValueINR, falling back to currentValue, ≥ 0. */
  private static double clampedInr(AssetEntry asset) {
    Double value =
        asset.getCurrentValueINR() != null
            ? asset.getCurrentValueINR()
            : (asset.getCurrentValue() != null ? asset.getCurrentValue() : 0.0);
    return Math.max(0.0, value);
  }

  /** INR target for a goal: targetAmountInr, falling back to targetAmount. */
  private static double targetInr(GoalEntry goal) {
    return goal.getTargetAmountInr() != null
        ? goal.getTargetAmountInr()
        : (goal.getTargetAmount() != null ? goal.getTargetAmount() : 0.0);
  }

  private static List<GoalAllocation> allocationsOf(GoalEntry goal) {
    return goal.getAllocations() != null ? goal.getAllocations() : List.of();
  }

  private static InvestmentPool findPool(List<InvestmentPool> pools, String id) {
    for (InvestmentPool pool : pools) {
      if (id.equals(pool.id)) {
        return pool;
      }
    }
    return null;
  }

  private static double roundPct(double pct) {
    return Math.round(pct * PCT_ROUNDING) / PCT_ROUNDING;
  }

  private static GoalAllocationItem item(
      String assetType,
      String assetId,
      String name,
      String mode,
      double pct,
      double allocatedInr,
      double assetValueInr) {
    return GoalAllocationItem.builder()
        .assetType(assetType)
        .assetId(assetId)
        .name(name)
        .allocationMode(mode)
        .allocationPct(pct)
        .allocatedAmountInr(allocatedInr)
        .assetCurrentValueInr(assetValueInr)
        .build();
  }

  /** Nearest target date first (null last), then earliest createdAt, then id. */
  private static Comparator<GoalEntry> goalPriorityComparator() {
    return Comparator.comparing(
            GoalEntry::getTargetDate, Comparator.nullsLast(Comparator.naturalOrder()))
        .thenComparing(GoalEntry::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder()))
        .thenComparing(GoalEntry::getId, Comparator.nullsLast(Comparator.naturalOrder()));
  }

  /**
   * Liquidity tier T1 → T4 ascending; within a tier by remaining value descending (largest pools
   * draw first), then id ascending for determinism.
   */
  private static Comparator<InvestmentPool> poolPriorityComparator() {
    return Comparator.comparingInt((InvestmentPool p) -> p.tier)
        .thenComparing(
            Comparator.comparingDouble((InvestmentPool p) -> p.remaining).reversed())
        .thenComparing(p -> p.id, Comparator.nullsLast(Comparator.naturalOrder()));
  }

  /** Pass-1 summary plus the waterfall slice accumulator for one goal. */
  private static final class WorkingGoal {
    final GoalEntry goal;
    double manualAllocatedInr;
    double autoAllocatedInr;
    final List<GoalAllocationItem> manualItems = new ArrayList<>();
    final List<GoalAllocationItem> autoItems = new ArrayList<>();

    WorkingGoal(GoalEntry goal) {
      this.goal = goal;
    }

    GoalAllocated toResult(boolean autoAssign) {
      boolean hasManual = !manualItems.isEmpty();
      boolean hasAuto = !autoItems.isEmpty();
      GoalFundingMode mode;
      if (!autoAssign && !hasManual) {
        mode = GoalFundingMode.MANUAL_FALLBACK;
      } else if (hasManual && hasAuto) {
        mode = GoalFundingMode.MIXED;
      } else if (hasManual) {
        mode = GoalFundingMode.MANUAL_LINKS;
      } else {
        mode = GoalFundingMode.AUTO_ASSIGNED;
      }
      // Effective corpus uses allocated amounts only when a manual link actually resolved to a
      // positive slice or auto-assign is on. If auto-assign is off and a goal only carries dangling
      // or zero-value allocations (sold holdings, ₹0 assets), fundingMode is MANUAL_FALLBACK and
      // we must fall back to the tracked current value — never force ₹0 onto the card.
      boolean useAllocated = autoAssign || hasManual;
      double effective =
          useAllocated ? manualAllocatedInr + autoAllocatedInr : clampedCurrentInr(goal);
      List<GoalAllocationItem> items = new ArrayList<>(manualItems);
      items.addAll(autoItems);
      return new GoalAllocated(
          goal, manualAllocatedInr, autoAllocatedInr, effective, mode, items);
    }
  }

  /** Goal current value in INR: currentValueInr, falling back to currentValue, ≥ 0. */
  private static double clampedCurrentInr(GoalEntry goal) {
    Double value =
        goal.getCurrentValueInr() != null
            ? goal.getCurrentValueInr()
            : (goal.getCurrentValue() != null ? goal.getCurrentValue() : 0.0);
    return Math.max(0.0, value);
  }

  /** One investment's drawable INR pool; {@code remaining} is drained by both passes. */
  private static final class InvestmentPool {
    final String id;
    final String name;
    final String investmentType;
    final boolean liquid;
    final double valueInr;
    final int tier;
    double remaining;

    InvestmentPool(InvestmentEntry inv, double valueInr) {
      this.id = inv.getId();
      this.name = inv.getName();
      this.investmentType = inv.getInvestmentType();
      this.liquid = inv.getCategories() != null && inv.getCategories().contains("LIQUID");
      this.valueInr = valueInr;
      this.remaining = valueInr;
      this.tier = computeTier();
    }

    private int computeTier() {
      String type = investmentType;
      if (liquid || "CASH_EQUIVALENT".equals(type) || "FIXED_DEPOSITS".equals(type)) {
        return 1;
      }
      if ("DEBT".equals(type) || "BONDS".equals(type)) {
        return 2;
      }
      if ("RETIRALS".equals(type)) {
        return 4;
      }
      return 3;
    }
  }

  /** The resolved per-goal allocation result. */
  public record GoalAllocated(
      GoalEntry goal,
      double manualAllocatedInr,
      double autoAllocatedInr,
      double effectiveCurrentInr,
      GoalFundingMode fundingMode,
      List<GoalAllocationItem> allocations) {}

  /** Full engine output for a profile: per-goal results, auto-assign flag, leftover pool. */
  public record GoalAllocations(
      List<GoalAllocated> goals, boolean autoAssign, double unallocatedInvestmentsInr) {}
}