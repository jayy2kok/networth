package com.networth.service;

import com.networth.math.FinancialMath;
import com.networth.model.DashboardSummary;
import com.networth.model.GoalSummaryItem;
import com.networth.model.GoalsSummary;
import com.networth.model.document.FinancialProfileDocument;
import com.networth.model.document.GoalEntry;
import com.networth.model.document.UserDocument;
import com.networth.model.document.UserSettingsDocument;
import com.networth.repository.FinancialProfileRepository;
import com.networth.repository.UserRepository;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * All financial calculations (Sections 7.1 – 7.11 of docs/architecture.md). Reads
 * live profile + user settings; returns a DashboardSummary POJO.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CalculationService {

  private final FinancialProfileRepository profileRepo;
  private final UserRepository userRepo;

  /** Computes the dashboard summary from a user's financial profile. */
  public DashboardSummary calculate(String userId) {
    FinancialProfileDocument profile =
        profileRepo.findByUserId(userId).orElse(new FinancialProfileDocument());
    UserDocument user = userRepo.findById(userId).orElse(null);
    UserSettingsDocument settings = (user != null) ? user.getSettings() : null;

    // ── 7.1  Total Assets ──────────────────────────────────────────────
    double totalInvestments = sum(profile.getInvestments(), i -> nvl(i.getCurrentValueINR()));
    double totalAssetValue = sum(profile.getAssets(), a -> nvl(a.getCurrentValueINR()));
    double totalAssets = totalInvestments + totalAssetValue;

    // ── 7.2  Total Liabilities ─────────────────────────────────────────
    double totalLiabilities = sum(profile.getLiabilities(), l -> nvl(l.getOutstandingAmount()));

    // ── 7.3  Net Worth ─────────────────────────────────────────────────
    double netWorth = totalAssets - totalLiabilities;

    // ── 7.4  Liquid Assets (LIQUID category) ──────────────────────────
    double liquidAssets =
        profile.getInvestments().stream()
            .filter(i -> i.getCategories() != null && i.getCategories().contains("LIQUID"))
            .mapToDouble(i -> nvl(i.getCurrentValueINR()))
            .sum();

    final double totalRealEstate =
        profile.getAssets().stream()
            .filter(a -> "REAL_ESTATE".equals(a.getType()))
            .mapToDouble(a -> nvl(a.getCurrentValueINR()))
            .sum();

    // ── Monthly EMI ───────────────────────────────────────────────────
    final double totalMonthlyEmi = sum(profile.getLiabilities(), l -> nvl(l.getEmi()));
    final double totalAnnualEmi = totalMonthlyEmi * 12.0;

    // ── 7.5  Income & Savings ─────────────────────────────────────────
    final double incomePerAnnum =
        profile.getIncomes().stream()
            .mapToDouble(i -> nvl(i.getAmountInr()) * freqMultiplier(i.getFrequency()))
            .sum();

    // Liabilities are the sole source of truth for loan EMIs, so expensePA includes
    // annual EMIs; finite EMIs stay OUT of the perpetual 25× fireAmount below.
    final double nonSavingsExpensePerAnnum =
        profile.getExpenses().stream()
            .filter(e -> !"SAVINGS".equals(e.getCategory()))
            .mapToDouble(e -> nvl(e.getAnnualAmountINR()))
            .sum();
    final double expensePerAnnum = nonSavingsExpensePerAnnum + totalAnnualEmi;
    final double basicExpensePerAnnum =
        profile.getExpenses().stream()
            .filter(e -> "NEED".equals(e.getCategory()))
            .mapToDouble(e -> nvl(e.getAnnualAmountINR()))
            .sum();

    final double savingsPerAnnum = incomePerAnnum - expensePerAnnum;
    final double currentMonthlyNetSavings = savingsPerAnnum / 12.0;
    final double savingsRate =
        incomePerAnnum > 0 ? (savingsPerAnnum / incomePerAnnum) * 100.0 : 0.0;

    // ── 7.6 & 7.7  Emergency Fund & Runway (NEED with includeInRunway + EMIs) ──
    double monthlyNeedRunwayExpenses =
        profile.getExpenses().stream()
            .filter(
                e ->
                    "NEED".equals(e.getCategory())
                        && (e.getIncludeInRunway() == null || e.getIncludeInRunway()))
            .mapToDouble(e -> nvl(e.getMonthlyAmountINR()))
            .sum();
    double monthlyExpenses = monthlyNeedRunwayExpenses + totalMonthlyEmi;
    double emergencyFundTarget = monthlyExpenses * 6.0;
    final double emergencySurplus = liquidAssets - emergencyFundTarget;

    double runwayMonths = monthlyExpenses > 0 ? liquidAssets / monthlyExpenses : 0.0;
    final double runwayYears = runwayMonths / 12.0;

    // ── 7.8  FIRE Amount (25× rule) ───────────────────────────────────
    double annualNonSavingsExp =
        profile.getExpenses().stream()
            .filter(
                e ->
                    !"SAVINGS".equals(e.getCategory())
                        && (e.getIncludeInFIRE() == null || e.getIncludeInFIRE()))
            .mapToDouble(e -> nvl(e.getAnnualAmountINR()))
            .sum();
    double fireAmount = annualNonSavingsExp * 25.0;
    final double fireDiff = Math.max(0.0, fireAmount - netWorth);
    final double fireProgress =
        fireAmount > 0 ? Math.min(100.0, (netWorth / fireAmount) * 100.0) : 0.0;

    // ── 7.10  Retirement Countdown ──────────────────────────────────────────
    int retirementAge =
        (settings != null && settings.getRetirementAge() != null)
            ? settings.getRetirementAge()
            : 60;
    Integer currentAge = null;
    Integer retirementMonthsLeft = null;
    Double yearsToRetirement = null;
    if (settings != null
        && settings.getDateOfBirth() != null
        && !settings.getDateOfBirth().isBlank()) {
      try {
        LocalDate dob = LocalDate.parse(settings.getDateOfBirth());
        long ageMonths = ChronoUnit.MONTHS.between(dob, LocalDate.now());
        currentAge = (int) (ageMonths / 12);
        retirementMonthsLeft = (retirementAge * 12) - (int) ageMonths;
        yearsToRetirement = Math.max(0.0, retirementMonthsLeft / 12.0);
      } catch (Exception ex) {
        log.debug("Cannot parse DOB '{}': {}", settings.getDateOfBirth(), ex.getMessage());
      }
    }

    // ── 7.9  Years to FIRE & FIRE pace (Coast-aware TVM) ──────────────
    double expectedReturn =
        settings != null && settings.getExpectedReturnRate() != null
            ? settings.getExpectedReturnRate() / 100.0
            : 0.12;
    double inflation =
        settings != null && settings.getInflationRate() != null
            ? settings.getInflationRate() / 100.0
            : 0.06;

    final Double yearsToFire =
        FinancialMath.yearsToFire(
            fireAmount, netWorth, currentMonthlyNetSavings, expectedReturn, inflation);
    final Double fireRequiredMonthlySavings =
        FinancialMath.requiredMonthlySavingsForFire(
            fireAmount,
            netWorth,
            retirementMonthsLeft != null ? retirementMonthsLeft : 0,
            expectedReturn,
            inflation);
    final Double fireMonthlySavingsSurplus =
        fireRequiredMonthlySavings != null
            ? currentMonthlyNetSavings - fireRequiredMonthlySavings
            : null;

    // ── 7.11  Investment Category Breakdown ─────────────────────────────────
    Map<String, Double> investmentByCategory = new LinkedHashMap<>();
    for (String cat : List.of("DOMESTIC", "INTERNATIONAL", "LIQUID", "METALS")) {
      double val =
          profile.getInvestments().stream()
              .filter(i -> i.getCategories() != null && i.getCategories().contains(cat))
              .mapToDouble(i -> nvl(i.getCurrentValueINR()))
              .sum();
      investmentByCategory.put(cat, val);
    }

    // ── 7.12  Investment Type Breakdown (for risk chart) ────────────────────
    Map<String, Double> investmentByType = new LinkedHashMap<>();
    for (String type :
        List.of(
            "EQUITY",
            "MUTUAL_FUND",
            "ETF",
            "CRYPTO",
            "RETIRALS",
            "FIXED_DEPOSITS",
            "BONDS",
            "DEBT",
            "CASH_EQUIVALENT",
            "METALS")) {
      double val =
          profile.getInvestments().stream()
              .filter(i -> type.equals(i.getInvestmentType()))
              .mapToDouble(i -> nvl(i.getCurrentValueINR()))
              .sum();
      if (val > 0) {
        investmentByType.put(type, val);
      }
    }

    // ── Expense Category Breakdown ────────────────────────────────────
    Map<String, Double> expenseByCategory = new LinkedHashMap<>();
    for (String cat : List.of("NEED", "WANT", "SAVINGS")) {
      double val =
          profile.getExpenses().stream()
              .filter(e -> cat.equals(e.getCategory()))
              .mapToDouble(e -> nvl(e.getAnnualAmountINR()))
              .sum();
      expenseByCategory.put(cat, val);
    }

    // ── Liabilities Breakdown ─────────────────────────────────────────
    Map<String, Double> liabilitiesBreakdown = new LinkedHashMap<>();
    liabilitiesBreakdown.put(
        "homeLoans",
        profile.getLiabilities().stream()
            .filter(l -> "HOME_LOAN".equals(l.getType()))
            .mapToDouble(l -> nvl(l.getOutstandingAmount()))
            .sum());
    liabilitiesBreakdown.put(
        "personalLoans",
        profile.getLiabilities().stream()
            .filter(l -> "PERSONAL_LOAN".equals(l.getType()))
            .mapToDouble(l -> nvl(l.getOutstandingAmount()))
            .sum());
    liabilitiesBreakdown.put(
        "otherDebts",
        profile.getLiabilities().stream()
            .filter(l -> !List.of("HOME_LOAN", "PERSONAL_LOAN").contains(l.getType()))
            .mapToDouble(l -> nvl(l.getOutstandingAmount()))
            .sum());

    // ── Goals Summary (Issue #34) ───────────────────────────────────────
    GoalsSummary goalsSummary = buildGoalsSummary(profile.getGoals(), expectedReturn);

    return DashboardSummary.builder()
        .totalAssets(totalAssets)
        .totalLiabilities(totalLiabilities)
        .netWorth(netWorth)
        .totalInvestments(totalInvestments)
        .totalAssetValue(totalAssetValue)
        .totalRealEstate(totalRealEstate)
        .liquidAssets(liquidAssets)
        .incomePA(incomePerAnnum)
        .expensePA(expensePerAnnum)
        .basicExpensePA(basicExpensePerAnnum)
        .savingsPA(savingsPerAnnum)
        .savingsRate(savingsRate)
        .monthlyExpenses(monthlyExpenses)
        .totalMonthlyEmi(totalMonthlyEmi)
        .emergencyFundTarget(emergencyFundTarget)
        .emergencySurplus(emergencySurplus)
        .runwayMonths(runwayMonths)
        .runwayYears(runwayYears)
        .fireAmount(fireAmount)
        .fireDiff(fireDiff)
        .fireProgress(fireProgress)
        .yearsToFire(yearsToFire)
        .fireRequiredMonthlySavings(fireRequiredMonthlySavings)
        .fireMonthlySavingsSurplus(fireMonthlySavingsSurplus)
        .retirementAge(retirementAge)
        .currentAge(currentAge)
        .retirementMonthsLeft(retirementMonthsLeft)
        .yearsToRetirement(yearsToRetirement)
        .investmentByCategory(investmentByCategory)
        .investmentByType(investmentByType)
        .expenseByCategory(expenseByCategory)
        .liabilitiesBreakdown(liabilitiesBreakdown)
        .goalsSummary(goalsSummary)
        .build();
  }

  // ── helpers ──────────────────────────────────────────────────────────────

  private static double nvl(Double v) {
    return v != null ? v : 0.0;
  }

  /**
   * Aggregates the user's goals into a {@link GoalsSummary}, computing each item's derived metrics
   * from the live goal entry (Issue #34). An absent or empty goal list yields an empty summary with
   * all-zero totals. INR values are used as-is when present; a foreign-currency goal without a
   * stored INR fallback counts its raw amounts.
   */
  private GoalsSummary buildGoalsSummary(List<GoalEntry> goals, double expectedReturn) {
    List<GoalEntry> source = goals != null ? goals : List.of();
    if (source.isEmpty()) {
      return GoalsSummary.builder()
          .total(0)
          .onTrack(0)
          .behind(0)
          .completed(0)
          .totalTargetInr(0.0)
          .totalCurrentInr(0.0)
          .items(List.of())
          .build();
    }

    final LocalDate today = LocalDate.now();
    int onTrack = 0;
    int behind = 0;
    int completed = 0;
    double totalTargetInr = 0.0;
    double totalCurrentInr = 0.0;
    List<GoalSummaryItem> items = new ArrayList<>();
    for (GoalEntry goal : source) {
      double current = nvl(goal.getCurrentValue());
      double target = nvl(goal.getTargetAmount());
      // Derived metrics are computed on INR-normalized amounts so a foreign-currency goal's
      // requiredMonthlyContribution (and status/projection) are never off by the FX rate.
      double targetInr =
          goal.getTargetAmountInr() != null ? goal.getTargetAmountInr() : target;
      double currentInr =
          goal.getCurrentValueInr() != null ? goal.getCurrentValueInr() : current;
      LocalDate targetDate = goal.getTargetDate();
      boolean targetDatePassed = targetDate == null || targetDate.isBefore(today);
      int monthsRemaining =
          Math.max(
              0,
              (int)
                  ChronoUnit.MONTHS.between(today, targetDate != null ? targetDate : today));
      totalTargetInr += targetInr;
      totalCurrentInr += currentInr;

      String status =
          FinancialMath.goalStatus(
              currentInr, targetInr, monthsRemaining, expectedReturn, targetDatePassed);
      if ("ON_TRACK".equals(status)) {
        onTrack++;
      } else if ("COMPLETED".equals(status)) {
        completed++;
      } else {
        behind++;
      }

      items.add(
          GoalSummaryItem.builder()
              .id(goal.getId())
              .name(goal.getName())
              .category(goal.getCategory())
              .targetDate(targetDate)
              .targetAmount(target)
              .currentValue(current)
              .currency(goal.getCurrency())
              .targetAmountInr(targetInr)
              .currentValueInr(currentInr)
              .fundedPct(FinancialMath.goalFundedPct(current, target))
              .requiredMonthlyContribution(
                  FinancialMath.goalRequiredMonthlyContribution(
                      currentInr, targetInr, monthsRemaining, expectedReturn, targetDatePassed))
              .status(status)
              .projectedCompletion(
                  FinancialMath.goalProjectedCompletion(
                      currentInr, targetInr, expectedReturn, today))
              .monthsRemaining(monthsRemaining)
              .build());
    }

    return GoalsSummary.builder()
        .total(items.size())
        .onTrack(onTrack)
        .behind(behind)
        .completed(completed)
        .totalTargetInr(totalTargetInr)
        .totalCurrentInr(totalCurrentInr)
        .items(items)
        .build();
  }

  @FunctionalInterface
  interface ToDouble<T> {
    double apply(T t);
  }

  private static <T> double sum(List<T> list, ToDouble<T> fn) {
    if (list == null) {
      return 0.0;
    }
    return list.stream().mapToDouble(fn::apply).sum();
  }

  /** Annual multiplier for an income/expense frequency (design.md §11.6). */
  private static double freqMultiplier(String freq) {
    if (freq == null) {
      return 12;
    }
    return switch (freq.toUpperCase()) {
      case "YEARLY" -> 1;
      case "HALF_YEARLY" -> 2;
      case "QUARTERLY" -> 4;
      case "MONTHLY" -> 12;
      case "BI_WEEKLY" -> 26;
      case "WEEKLY" -> 52;
      default -> 12;
    };
  }
}
