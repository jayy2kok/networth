package com.networth.service;

import com.networth.model.DashboardSummary;
import com.networth.model.document.FinancialProfileDocument;
import com.networth.model.document.UserDocument;
import com.networth.model.document.UserSettingsDocument;
import com.networth.repository.FinancialProfileRepository;
import com.networth.repository.UserRepository;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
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
        computeYearsToFire(
            fireAmount, netWorth, currentMonthlyNetSavings, expectedReturn, inflation);
    final Double fireRequiredMonthlySavings =
        computeRequiredMonthlySavingsForFire(
            fireAmount, netWorth, retirementMonthsLeft, expectedReturn, inflation);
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
        .build();
  }

  // ── helpers ──────────────────────────────────────────────────────────────

  private static double nvl(Double v) {
    return v != null ? v : 0.0;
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

  /**
   * Coast-aware TVM: solves W0·(1+r)^n + PMT·((1+r)^n − 1)/r = F for n (months) and returns n/12,
   * compounding current netWorth at the real monthly rate with current monthly net savings. Null
   * when inputs are missing, FIRE is unreachable, or the trajectory moves away from the target.
   */
  private static Double computeYearsToFire(
      double fireAmount,
      double netWorth,
      double monthlyPmt,
      double annualReturn,
      double annualInflation) {
    if (fireAmount <= 0) {
      return null; // no FIRE expenses configured
    }
    if (netWorth >= fireAmount) {
      return 0.0; // already at FIRE
    }
    double realMonthly = realMonthlyRate(annualReturn, annualInflation);
    if (Math.abs(realMonthly) < 1e-12) {
      if (monthlyPmt <= 0) {
        return null; // no savings, can't project at zero real return
      }
      return (fireAmount - netWorth) / monthlyPmt / 12.0;
    }
    double numerator = fireAmount * realMonthly + monthlyPmt;
    double denominator = netWorth * realMonthly + monthlyPmt;
    if (numerator <= 0 || denominator <= 0) {
      return null; // infeasible inputs (spending exceeds income, or sign reversal)
    }
    double ratio = numerator / denominator;
    if (realMonthly > 0 && ratio <= 1) {
      return null; // moving away from the FIRE target
    }
    if (realMonthly < 0 && (ratio <= 0 || ratio >= 1)) {
      return null; // negative real return with insufficient pace
    }
    double months = Math.log(ratio) / Math.log(1 + realMonthly);
    return months / 12.0;
  }

  /**
   * Coast-aware TVM: solves for the monthly net savings required to reach fireAmount by
   * retirementMonthsLeft, assuming current netWorth compounds at the real monthly rate. Returns 0.0
   * when FIRE or Coast FIRE is already achieved; null when fireAmount <= 0, DOB is unset, or
   * retirement age has passed with netWorth < fireAmount.
   */
  private static Double computeRequiredMonthlySavingsForFire(
      double fireAmount,
      double netWorth,
      Integer retirementMonthsLeft,
      double annualReturn,
      double annualInflation) {
    if (fireAmount <= 0) {
      return null; // no FIRE expenses configured
    }
    if (netWorth >= fireAmount) {
      return 0.0; // FIRE already achieved
    }
    if (retirementMonthsLeft == null || retirementMonthsLeft <= 0) {
      return null; // DOB missing or retirement age passed
    }
    double realMonthly = realMonthlyRate(annualReturn, annualInflation);
    double remainingGap = fireAmount - netWorth * Math.pow(1 + realMonthly, retirementMonthsLeft);
    if (remainingGap <= 0) {
      return 0.0; // Coast FIRE achieved — netWorth alone reaches the target
    }
    if (Math.abs(realMonthly) < 1e-12) {
      return remainingGap / retirementMonthsLeft;
    }
    return (remainingGap * realMonthly)
        / (Math.pow(1 + realMonthly, retirementMonthsLeft) - 1.0);
  }

  /** Real monthly rate ((1 + r)/(1 + i))^(1/12) − 1 from annual nominal return and inflation. */
  private static double realMonthlyRate(double annualReturn, double annualInflation) {
    double realAnnual = (1 + annualReturn) / (1 + annualInflation) - 1;
    return Math.pow(1 + realAnnual, 1.0 / 12) - 1;
  }
}
