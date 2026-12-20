package com.networth.service;

import com.networth.exception.ResourceNotFoundException;
import com.networth.model.document.AssetEntry;
import com.networth.model.document.ExpenseEntry;
import com.networth.model.document.FinancialProfileDocument;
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
import java.util.List;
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

  /** Deletes an investment by id. */
  public FinancialProfileDocument deleteInvestment(String userId, String id) {
    FinancialProfileDocument p = getOrCreate(userId);
    p.getInvestments().removeIf(inv -> id.equals(inv.getId()));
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

  /** Deletes an asset by id. */
  public FinancialProfileDocument deleteAsset(String userId, String id) {
    FinancialProfileDocument p = getOrCreate(userId);
    p.getAssets().removeIf(a -> id.equals(a.getId()));
    return profileRepository.save(p);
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
   * the current value to 0.0. INR-normalized values are computed via {@code fxService}.
   */
  public FinancialProfileDocument addGoal(String userId, GoalEntry goal) {
    goal.setId(UUID.randomUUID().toString());
    normalizeAndValidateGoal(userId, goal);
    goal.setCreatedAt(Instant.now());
    goal.setUpdatedAt(Instant.now());
    enrichGoal(goal);
    FinancialProfileDocument p = getOrCreate(userId);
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
          normalizeAndValidateGoal(userId, updated);
          updated.setId(id);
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

  private void normalizeAndValidateGoal(String userId, GoalEntry goal) {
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
