package com.networth.service;

import com.networth.exception.ResourceNotFoundException;
import com.networth.model.document.AssetEntry;
import com.networth.model.document.ExpenseEntry;
import com.networth.model.document.FinancialProfileDocument;
import com.networth.model.document.GoalAllocation;
import com.networth.model.document.GoalEntry;
import com.networth.model.document.IncomeEntry;
import com.networth.model.document.InvestmentEntry;
import com.networth.model.document.LiabilityEntry;
import com.networth.model.document.UserDocument;
import com.networth.repository.FinancialProfileRepository;
import com.networth.repository.UserRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/** Reads and mutates the financial profile, including its nested entries. */
@Service
@RequiredArgsConstructor
@Slf4j
public class ProfileService {

  /** Allowed goal categories (Issue #34). */
  private static final List<String> GOAL_CATEGORIES =
      List.of(
          "EMERGENCY",
          "EDUCATION",
          "WEDDING",
          "HOME",
          "CAR",
          "VACATION",
          "RETIREMENT",
          "CUSTOM");

  private static final String DEFAULT_CURRENCY = "INR";
  private static final String DEFAULT_CATEGORY = "CUSTOM";

  private final FinancialProfileRepository profileRepository;
  private final ExchangeRateService fxService;
  private final UserRepository userRepository;

  // ─── Profile ─────────────────────────────────────────────────────────────

  /** Returns the user's profile, creating an empty one if needed. */
  public FinancialProfileDocument getOrCreate(String userId) {
    return profileRepository
        .findByUserId(userId)
        .orElseGet(
            () ->
                profileRepository.save(FinancialProfileDocument.builder().userId(userId).build()));
  }

  // ─── Investments ─────────────────────────────────────────────────────────

  /** Adds an investment to the user's profile. */
  public FinancialProfileDocument addInvestment(String userId, InvestmentEntry inv) {
    inv.setId(UUID.randomUUID().toString());
    inv.setCreatedAt(Instant.now());
    inv.setUpdatedAt(Instant.now());
    enrichInvestment(inv);
    FinancialProfileDocument p = getOrCreate(userId);
    p.getInvestments().add(inv);
    return profileRepository.save(p);
  }

  /** Updates an investment by id. */
  public FinancialProfileDocument updateInvestment(
      String userId, String id, InvestmentEntry updated) {
    FinancialProfileDocument p = getOrCreate(userId);
    List<InvestmentEntry> list = p.getInvestments();
    for (int i = 0; i < list.size(); i++) {
      if (id.equals(list.get(i).getId())) {
        updated.setId(id);
        updated.setCreatedAt(list.get(i).getCreatedAt());
        updated.setUpdatedAt(Instant.now());
        enrichInvestment(updated);
        list.set(i, updated);
        return profileRepository.save(p);
      }
    }
    throw new ResourceNotFoundException("Investment not found: " + id);
  }

  /** Deletes an investment by id, pruning any goal allocations that reference it (Issue #37). */
  public FinancialProfileDocument deleteInvestment(String userId, String id) {
    FinancialProfileDocument p = getOrCreate(userId);
    p.getInvestments().removeIf(inv -> id.equals(inv.getId()));
    pruneAllocations(p, "INVESTMENT", id);
    return profileRepository.save(p);
  }

  private void enrichInvestment(InvestmentEntry inv) {
    double current = inv.getCurrentValue() != null ? inv.getCurrentValue() : 0.0;
    double invested = inv.getInvestedValue() != null ? inv.getInvestedValue() : 0.0;
    inv.setCurrentValueINR(fxService.toInr(current, inv.getCurrency()));
    inv.setInvestedValueINR(fxService.toInr(invested, inv.getCurrency()));
  }

  // ─── Assets ──────────────────────────────────────────────────────────────

  /** Adds an asset to the user's profile. */
  public FinancialProfileDocument addAsset(String userId, AssetEntry asset) {
    asset.setId(UUID.randomUUID().toString());
    asset.setCreatedAt(Instant.now());
    asset.setUpdatedAt(Instant.now());
    enrichAsset(asset);
    FinancialProfileDocument p = getOrCreate(userId);
    p.getAssets().add(asset);
    return profileRepository.save(p);
  }

  /** Updates an asset by id. */
  public FinancialProfileDocument updateAsset(String userId, String id, AssetEntry updated) {
    FinancialProfileDocument p = getOrCreate(userId);
    List<AssetEntry> list = p.getAssets();
    for (int i = 0; i < list.size(); i++) {
      if (id.equals(list.get(i).getId())) {
        updated.setId(id);
        updated.setCreatedAt(list.get(i).getCreatedAt());
        updated.setUpdatedAt(Instant.now());
        enrichAsset(updated);
        list.set(i, updated);
        return profileRepository.save(p);
      }
    }
    throw new ResourceNotFoundException("Asset not found: " + id);
  }

  /** Deletes an asset by id, pruning any goal allocations that reference it (Issue #37). */
  public FinancialProfileDocument deleteAsset(String userId, String id) {
    FinancialProfileDocument p = getOrCreate(userId);
    p.getAssets().removeIf(a -> id.equals(a.getId()));
    pruneAllocations(p, "ASSET", id);
    return profileRepository.save(p);
  }

  /** Removes every goal allocation that pins the given (assetType, assetId) to a goal. */
  private void pruneAllocations(
      FinancialProfileDocument p, String assetType, String assetId) {
    if (p.getGoals() == null) {
      return;
    }
    for (GoalEntry goal : p.getGoals()) {
      if (goal.getAllocations() != null) {
        goal.getAllocations()
            .removeIf(
                a -> assetType.equals(a.getAssetType()) && assetId.equals(a.getAssetId()));
      }
    }
  }

  private void enrichAsset(AssetEntry asset) {
    double current = asset.getCurrentValue() != null ? asset.getCurrentValue() : 0.0;
    double acq = asset.getAcquisitionCost() != null ? asset.getAcquisitionCost() : 0.0;
    asset.setCurrentValueINR(fxService.toInr(current, asset.getCurrency()));
    double pct = acq > 0 ? ((current - acq) / acq) * 100.0 : 0.0;
    asset.setPercentChange(Math.round(pct * 100.0) / 100.0);
  }

  // ─── Liabilities ─────────────────────────────────────────────────────────

  /** Adds a liability to the user's profile. */
  public FinancialProfileDocument addLiability(String userId, LiabilityEntry lia) {
    lia.setId(UUID.randomUUID().toString());
    lia.setCreatedAt(Instant.now());
    lia.setUpdatedAt(Instant.now());
    FinancialProfileDocument p = getOrCreate(userId);
    p.getLiabilities().add(lia);
    return profileRepository.save(p);
  }

  /** Updates a liability by id. */
  public FinancialProfileDocument updateLiability(
      String userId, String id, LiabilityEntry updated) {
    FinancialProfileDocument p = getOrCreate(userId);
    List<LiabilityEntry> list = p.getLiabilities();
    for (int i = 0; i < list.size(); i++) {
      if (id.equals(list.get(i).getId())) {
        updated.setId(id);
        updated.setCreatedAt(list.get(i).getCreatedAt());
        updated.setUpdatedAt(Instant.now());
        list.set(i, updated);
        return profileRepository.save(p);
      }
    }
    throw new ResourceNotFoundException("Liability not found: " + id);
  }

  /** Deletes a liability by id. */
  public FinancialProfileDocument deleteLiability(String userId, String id) {
    FinancialProfileDocument p = getOrCreate(userId);
    p.getLiabilities().removeIf(l -> id.equals(l.getId()));
    return profileRepository.save(p);
  }

  // ─── Incomes ─────────────────────────────────────────────────────────────

  /** Adds an income source to the user's profile. */
  public FinancialProfileDocument addIncome(String userId, IncomeEntry income) {
    income.setId(UUID.randomUUID().toString());
    income.setCreatedAt(Instant.now());
    income.setUpdatedAt(Instant.now());
    enrichIncome(income);
    FinancialProfileDocument p = getOrCreate(userId);
    p.getIncomes().add(income);
    return profileRepository.save(p);
  }

  /** Updates an income source by id. */
  public FinancialProfileDocument updateIncome(String userId, String id, IncomeEntry updated) {
    FinancialProfileDocument p = getOrCreate(userId);
    List<IncomeEntry> list = p.getIncomes();
    for (int i = 0; i < list.size(); i++) {
      if (id.equals(list.get(i).getId())) {
        updated.setId(id);
        updated.setCreatedAt(list.get(i).getCreatedAt());
        updated.setUpdatedAt(Instant.now());
        enrichIncome(updated);
        list.set(i, updated);
        return profileRepository.save(p);
      }
    }
    throw new ResourceNotFoundException("Income not found: " + id);
  }

  /** Deletes an income source by id. */
  public FinancialProfileDocument deleteIncome(String userId, String id) {
    FinancialProfileDocument p = getOrCreate(userId);
    p.getIncomes().removeIf(inc -> id.equals(inc.getId()));
    return profileRepository.save(p);
  }

  private void enrichIncome(IncomeEntry income) {
    double amount = income.getAmount() != null ? income.getAmount() : 0.0;
    income.setAmountInr(fxService.toInr(amount, income.getCurrency()));
  }

  // ─── Expenses ────────────────────────────────────────────────────────────

  /** Adds an expense to the user's profile. */
  public FinancialProfileDocument addExpense(String userId, ExpenseEntry expense) {
    expense.setId(UUID.randomUUID().toString());
    enrichExpense(expense);
    FinancialProfileDocument p = getOrCreate(userId);
    p.getExpenses().add(expense);
    return profileRepository.save(p);
  }

  /** Updates an expense by id. */
  public FinancialProfileDocument updateExpense(String userId, String id, ExpenseEntry updated) {
    FinancialProfileDocument p = getOrCreate(userId);
    List<ExpenseEntry> list = p.getExpenses();
    for (int i = 0; i < list.size(); i++) {
      if (id.equals(list.get(i).getId())) {
        updated.setId(id);
        enrichExpense(updated);
        list.set(i, updated);
        return profileRepository.save(p);
      }
    }
    throw new ResourceNotFoundException("Expense not found: " + id);
  }

  /** Deletes an expense by id. */
  public FinancialProfileDocument deleteExpense(String userId, String id) {
    FinancialProfileDocument p = getOrCreate(userId);
    p.getExpenses().removeIf(exp -> id.equals(exp.getId()));
    return profileRepository.save(p);
  }

  private void enrichExpense(ExpenseEntry expense) {
    double amountInr =
        fxService.toInr(
            expense.getAmount() != null ? expense.getAmount() : 0.0, expense.getCurrency());
    String freq = expense.getFrequency() != null ? expense.getFrequency().toUpperCase() : "MONTHLY";
    double annualMultiplier =
        switch (freq) {
          case "YEARLY" -> 1.0;
          case "HALF_YEARLY" -> 2.0;
          case "QUARTERLY" -> 4.0;
          case "MONTHLY" -> 12.0;
          case "BI_WEEKLY" -> 26.0;
          case "WEEKLY" -> 52.0;
          default -> 12.0;
        };
    expense.setAnnualAmountINR(amountInr * annualMultiplier);
    expense.setMonthlyAmountINR(amountInr * annualMultiplier / 12.0);
  }

  // ─── Goals ─────────────────────────────────────────────────────────────────

  /**
   * Adds a goal to the user's profile after normalizing defaults and validating every field. The
   * currency defaults to the user's profile currency (INR fallback), the category to CUSTOM, and
   * the current value to 0.0. INR-normalized values are computed via {@code fxService}; explicit
   * {@code allocations[]} are validated against the profile's investments/assets (Issue #37).
   */
  public FinancialProfileDocument addGoal(String userId, GoalEntry goal) {
    goal.setId(UUID.randomUUID().toString());
    FinancialProfileDocument p = getOrCreate(userId);
    normalizeAndValidateGoal(userId, goal, p);
    goal.setCreatedAt(Instant.now());
    goal.setUpdatedAt(Instant.now());
    enrichGoal(goal);
    // Legacy documents may carry "goals": null — initialise so the add never NPEs.
    if (p.getGoals() == null) {
      p.setGoals(new ArrayList<>());
    }
    p.getGoals().add(goal);
    return profileRepository.save(p);
  }

  /** Replaces the goal with the given id; 404 when unknown. */
  public FinancialProfileDocument updateGoal(String userId, String id, GoalEntry updated) {
    FinancialProfileDocument p = getOrCreate(userId);
    List<GoalEntry> list = p.getGoals();
    if (list != null) {
      for (int i = 0; i < list.size(); i++) {
        if (id.equals(list.get(i).getId())) {
          updated.setId(id);
          normalizeAndValidateGoal(userId, updated, p);
          updated.setCreatedAt(list.get(i).getCreatedAt());
          updated.setUpdatedAt(Instant.now());
          enrichGoal(updated);
          list.set(i, updated);
          return profileRepository.save(p);
        }
      }
    }
    throw new ResourceNotFoundException("Goal not found: " + id);
  }

  /** Deletes the goal with the given id; 404 when unknown. */
  public FinancialProfileDocument deleteGoal(String userId, String id) {
    FinancialProfileDocument p = getOrCreate(userId);
    List<GoalEntry> list = p.getGoals();
    if (list != null) {
      for (int i = 0; i < list.size(); i++) {
        if (id.equals(list.get(i).getId())) {
          list.remove(i);
          return profileRepository.save(p);
        }
      }
    }
    throw new ResourceNotFoundException("Goal not found: " + id);
  }

  /**
   * Updates the profile-level goal auto-assign toggle. A {@code null} value is rejected so the
   * endpoint can never silently reset the flag to the legacy default.
   */
  public FinancialProfileDocument updateGoalSettings(String userId, Boolean autoAssignGoals) {
    if (autoAssignGoals == null) {
      throw new IllegalArgumentException("autoAssignGoals must not be null");
    }
    FinancialProfileDocument p = getOrCreate(userId);
    p.setAutoAssignGoals(autoAssignGoals);
    return profileRepository.save(p);
  }

  private void normalizeAndValidateGoal(
      String userId, GoalEntry goal, FinancialProfileDocument profile) {
    if (goal.getName() == null || goal.getName().trim().isEmpty()) {
      throw new IllegalArgumentException("Goal name is required");
    }
    goal.setName(goal.getName().trim());
    if (goal.getName().length() > 80) {
      throw new IllegalArgumentException("Goal name must be at most 80 characters");
    }
    if (goal.getNotes() != null) {
      goal.setNotes(goal.getNotes().trim());
      if (goal.getNotes().length() > 500) {
        throw new IllegalArgumentException("Notes must be at most 500 characters");
      }
    }
    if (goal.getTargetAmount() == null
        || goal.getTargetAmount() <= 0
        || !Double.isFinite(goal.getTargetAmount())) {
      throw new IllegalArgumentException("targetAmount must be a positive finite number");
    }
    if (goal.getCurrentValue() != null
        && (goal.getCurrentValue() < 0 || !Double.isFinite(goal.getCurrentValue()))) {
      throw new IllegalArgumentException("currentValue must be a non-negative finite number");
    }
    if (goal.getTargetDate() == null) {
      throw new IllegalArgumentException("targetDate is required");
    }
    if (!goal.getTargetDate().isAfter(LocalDate.now())) {
      throw new IllegalArgumentException("targetDate must be in the future");
    }
    String category = goal.getCategory();
    if (category != null && !GOAL_CATEGORIES.contains(category)) {
      throw new IllegalArgumentException("Invalid goal category: " + category);
    }
    if (goal.getCategory() == null) {
      goal.setCategory(DEFAULT_CATEGORY);
    }
    if (goal.getCurrency() == null || goal.getCurrency().isBlank()) {
      goal.setCurrency(profileCurrency(userId));
    } else {
      goal.setCurrency(goal.getCurrency().trim().toUpperCase());
    }
    if (!goal.getCurrency().matches("^[A-Z]{3}$")) {
      throw new IllegalArgumentException("Currency must be a 3-letter ISO code");
    }
    if (goal.getCurrentValue() == null) {
      goal.setCurrentValue(0.0);
    }
    validateAllocations(goal, profile);
  }

  /**
   * Validates and normalizes the goal's explicit {@code allocations[]}: assetType ∈ {INVESTMENT,
   * ASSET}, the assetId must exist in the owner's profile, allocationPct is a finite value in (0,
   * 100], duplicate (assetType, assetId) pairs within one goal are rejected, and the cross-goal
   * total per asset (across all other goals plus this one) must not exceed 100%. {@code null} input
   * is initialized to an empty list so reads never see a missing field.
   */
  private void validateAllocations(GoalEntry goal, FinancialProfileDocument profile) {
    if (goal.getAllocations() == null) {
      goal.setAllocations(new ArrayList<>());
      return;
    }
    // Cross-goal usage: every other goal's allocations; the goal being written is excluded so an
    // update can re-confirm its own (replacing) allocation set against the same cap.
    Map<String, Double> usage = new HashMap<>();
    for (GoalEntry other :
        profile.getGoals() != null ? profile.getGoals() : List.<GoalEntry>of()) {
      if (other.getId() != null && other.getId().equals(goal.getId())) {
        continue;
      }
      if (other.getAllocations() == null) {
        continue;
      }
      for (GoalAllocation otherAlloc : other.getAllocations()) {
        String key = allocationKey(otherAlloc.getAssetType(), otherAlloc.getAssetId());
        if (key != null) {
          double pct =
              otherAlloc.getAllocationPct() != null ? otherAlloc.getAllocationPct() : 0.0;
          usage.merge(key, pct, Double::sum);
        }
      }
    }

    Set<String> seen = new HashSet<>();
    for (GoalAllocation allocation : goal.getAllocations()) {
      if (allocation == null) {
        throw new IllegalArgumentException("allocation entry must not be null");
      }
      String assetType = allocation.getAssetType();
      String assetId = allocation.getAssetId();
      if (!"INVESTMENT".equals(assetType) && !"ASSET".equals(assetType)) {
        throw new IllegalArgumentException("assetType must be INVESTMENT or ASSET");
      }
      if (assetId == null || assetId.isBlank()) {
        throw new IllegalArgumentException("assetId is required");
      }
      Double pct = allocation.getAllocationPct();
      if (pct == null || !Double.isFinite(pct) || pct <= 0.0 || pct > 100.0) {
        throw new IllegalArgumentException(
            "allocationPct must be a finite number greater than 0 and at most 100");
      }
      String key = allocationKey(assetType, assetId);
      if (!seen.add(key)) {
        throw new IllegalArgumentException(
            "Duplicate allocation for " + assetType + " '" + assetId + "'");
      }
      String assetName = assetName(profile, assetType, assetId);
      if (assetName == null) {
        throw new IllegalArgumentException("Unknown " + assetType + ": " + assetId);
      }
      double total = usage.getOrDefault(key, 0.0) + pct;
      if (total > 100.0 + 1e-6) {
        double remaining = Math.max(0.0, 100.0 - usage.getOrDefault(key, 0.0));
        throw new IllegalArgumentException(
            "Allocation for "
                + assetType
                + " '"
                + assetName
                + "' exceeds the 100% cap; only "
                + String.format("%.1f", remaining)
                + "% remains");
      }
    }
  }

  /** Composite natural key for a (assetType, assetId) allocation link. */
  private static String allocationKey(String assetType, String assetId) {
    if (assetType == null || assetId == null) {
      return null;
    }
    return assetType + ":" + assetId;
  }

  /** Display name of the linked investment/asset, or {@code null} when it is not in the profile. */
  private static String assetName(
      FinancialProfileDocument profile, String assetType, String assetId) {
    if ("INVESTMENT".equals(assetType) && profile.getInvestments() != null) {
      for (InvestmentEntry inv : profile.getInvestments()) {
        if (assetId.equals(inv.getId())) {
          return inv.getName();
        }
      }
    }
    if ("ASSET".equals(assetType) && profile.getAssets() != null) {
      for (AssetEntry asset : profile.getAssets()) {
        if (assetId.equals(asset.getId())) {
          return asset.getName();
        }
      }
    }
    return null;
  }

  private String profileCurrency(String userId) {
    return userRepository
        .findById(userId)
        .map(UserDocument::getSettings)
        .map(settings -> settings != null ? settings.getCurrencyCode() : null)
        .filter(code -> code != null && !code.isBlank())
        .orElse(DEFAULT_CURRENCY);
  }

  private void enrichGoal(GoalEntry goal) {
    double target = goal.getTargetAmount() != null ? goal.getTargetAmount() : 0.0;
    double current = goal.getCurrentValue() != null ? goal.getCurrentValue() : 0.0;
    goal.setTargetAmountInr(fxService.toInr(target, goal.getCurrency()));
    goal.setCurrentValueInr(fxService.toInr(current, goal.getCurrency()));
  }
}
