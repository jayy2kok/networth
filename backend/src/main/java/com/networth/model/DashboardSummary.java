package com.networth.model;

import java.util.Map;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Computed dashboard summary returned by CalculationService. Not persisted — calculated on every
 * request from the live financial profile.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@SuppressWarnings("AbbreviationAsWordInName")
public class DashboardSummary {

  // ── Net Worth components ───────────────────────────────────────────────
  double totalAssets;
  double totalLiabilities;
  double netWorth;
  double totalInvestments;
  double totalAssetValue;
  double totalRealEstate;
  double liquidAssets;

  // ── Income & Expenses ─────────────────────────────────────────────────
  double incomePA;
  double expensePA;
  double basicExpensePA; // NEED category only
  double savingsPA;
  double savingsRate; // percent
  double monthlyExpenses;
  double totalMonthlyEmi;

  // ── Emergency Fund ────────────────────────────────────────────────────
  double emergencyFundTarget; // monthlyExpenses × 6
  double emergencySurplus; // liquidAssets - emergencyFundTarget

  // ── Runway ────────────────────────────────────────────────────────────
  double runwayMonths;
  double runwayYears;

  // ── F.I.R.E. ──────────────────────────────────────────────────────────
  double fireAmount; // 25 × annual non-savings expenses (excl. finite EMIs)
  double fireDiff; // max(0, fireAmount - netWorth)
  double fireProgress; // 0–100 %
  Double yearsToFire; // null if cannot be computed / unreachable
  Double fireRequiredMonthlySavings; // null if uncomputable; 0 if FIRE / Coast FIRE reached
  Double fireMonthlySavingsSurplus; // (savingsPA / 12) - required; null if uncomputable

  // ── User / retirement ─────────────────────────────────────────────────
  int retirementAge;
  Integer currentAge;
  Integer retirementMonthsLeft;

  // ── Retirement ────────────────────────────────────────────────────────
  Double yearsToRetirement; // retirementMonthsLeft / 12 (null if DOB unknown)

  // ── Breakdowns ────────────────────────────────────────────────────────
  Map<String, Double> investmentByCategory; // DOMESTIC, INTERNATIONAL, LIQUID, METALS
  Map<String, Double> investmentByType; // EQUITY, ETF, RETIRALS, FIXED_DEPOSITS, etc.
  Map<String, Double> expenseByCategory; // NEED, WANT, SAVINGS (annual INR)
  Map<String, Double> liabilitiesBreakdown; // homeLoans, personalLoans, otherDebts

  // ── Goals (Issue #34) ─────────────────────────────────────────────────
  GoalsSummary goalsSummary; // aggregated goal progress; empty/summary when no goals
}
