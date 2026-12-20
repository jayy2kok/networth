package com.networth.math;

import java.time.LocalDate;
import java.time.YearMonth;

/**
 * Pure financial maths shared by the internal {@code CalculationService} and the public calculator
 * registry (Issue #35). Every method is deterministic and side-effect free so registry compute
 * functions are trivially unit-testable. Rates are fractions (0.12 = 12%) where noted; percent
 * inputs from schemas must be divided by 100 before calling these.
 */
public final class FinancialMath {

  private FinancialMath() {
    // utility class
  }

  /**
   * Real monthly rate ((1 + r)/(1 + i))^(1/12) − 1 from an annual nominal return and annual
   * inflation (both fractions). The rate used by the Coast-aware TVM FIRE equations.
   */
  public static double realMonthlyRate(double annualReturn, double annualInflation) {
    double realAnnual = (1 + annualReturn) / (1 + annualInflation) - 1;
    return Math.pow(1 + realAnnual, 1.0 / 12) - 1;
  }

  /**
   * Coast-aware TVM: solves W₀·(1+r)ⁿ + PMT·((1+r)ⁿ − 1)/r = F for n (months) and returns n/12,
   * compounding current netWorth at the real monthly rate with monthly net savings monthlyPmt.
   *
   * <p>Returns {@code 0.0} when already at FIRE, {@code null} when fireAmount ≤ 0, FIRE is
   * unreachable, or the trajectory moves away from the target.
   */
  public static Double yearsToFire(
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
   * Coast-aware TVM: required monthly net savings to reach fireAmount in {@code monthsLeft},
   * assuming current netWorth compounds at the real monthly rate. Returns {@code 0.0} when FIRE or
   * Coast FIRE is already achieved; {@code null} when fireAmount ≤ 0 or when monthsLeft ≤ 0 and
   * netWorth hasn't reached the target.
   */
  public static Double requiredMonthlySavingsForFire(
      double fireAmount,
      double netWorth,
      int monthsLeft,
      double annualReturn,
      double annualInflation) {
    if (fireAmount <= 0) {
      return null; // no FIRE expenses configured
    }
    if (netWorth >= fireAmount) {
      return 0.0; // FIRE already achieved
    }
    if (monthsLeft <= 0) {
      return null; // horizon passed
    }
    double realMonthly = realMonthlyRate(annualReturn, annualInflation);
    double remainingGap = fireAmount - netWorth * Math.pow(1 + realMonthly, monthsLeft);
    if (remainingGap <= 0) {
      return 0.0; // Coast FIRE achieved — netWorth alone reaches the target
    }
    if (Math.abs(realMonthly) < 1e-12) {
      return remainingGap / monthsLeft;
    }
    return (remainingGap * realMonthly) / (Math.pow(1 + realMonthly, monthsLeft) - 1.0);
  }

  /**
   * Standard amortized monthly EMI: P·r·(1+r)ⁿ / ((1+r)ⁿ − 1) with r = annualRatePercent/1200 and n
   * = months. Returns P/n when the rate is zero. Throws when principal or months are non-positive.
   */
  public static double emi(double principal, double annualRatePercent, int months) {
    if (principal <= 0) {
      throw new IllegalArgumentException("principal must be positive");
    }
    if (months <= 0) {
      throw new IllegalArgumentException("months must be positive");
    }
    if (annualRatePercent == 0) {
      return principal / months;
    }
    double monthlyRate = annualRatePercent / 100.0 / 12.0;
    double factor = Math.pow(1 + monthlyRate, months);
    return principal * monthlyRate * factor / (factor - 1);
  }

  /**
   * Future value of a monthly SIP whose contribution steps up by annualStepUpPercent each year,
   * with monthly compounding. Contributions are made at the start of each month; the amount in
   * year y is monthlyInvestment·(1+stepUp)ʸ, compounded for the months remaining in the tenure.
   * Also returns the total invested amount via the out-parameter-free pair in the returned record.
   *
   * @param years the horizon in years; fractional values are rounded to whole months
   */
  public static SipResult sipGrowth(
      double monthlyInvestment,
      double annualReturnPercent,
      double annualStepUpPercent,
      double years) {
    if (monthlyInvestment <= 0) {
      throw new IllegalArgumentException("monthlyInvestment must be positive");
    }
    if (years <= 0) {
      throw new IllegalArgumentException("years must be positive");
    }
    int totalMonths = (int) Math.round(years * 12.0);
    if (totalMonths <= 0) {
      throw new IllegalArgumentException("years is too short for a single month");
    }
    double monthlyRate = annualReturnPercent / 100.0 / 12.0;
    double stepFactor = 1 + annualStepUpPercent / 100.0;
    double invested = 0.0;
    double futureValue = 0.0;
    for (int month = 0; month < totalMonths; month++) {
      double contribution = monthlyInvestment * Math.pow(stepFactor, month / 12);
      invested += contribution;
      futureValue += contribution * Math.pow(1 + monthlyRate, totalMonths - month);
    }
    return new SipResult(futureValue, invested);
  }

  /** Rounds to paise (2 decimal places), the precision the public API returns for money. */
  public static double money(double value) {
    if (!Double.isFinite(value)) {
      throw new IllegalArgumentException("value must be a finite number");
    }
    return Math.round(value * 100.0) / 100.0;
  }

  /**
   * Goal funding progress: {@code currentValue / targetAmount * 100}, clamped to [0, 100] and
   * rounded to one decimal place. Returns {@code 0.0} when the target is non-positive (avoiding a
   * divide-by-zero). Formula (Issue #34): {@code clamp(current / target * 100, 0, 100)}.
   */
  public static double goalFundedPct(double currentValue, double targetAmount) {
    if (targetAmount <= 0) {
      return 0.0;
    }
    double pct = Math.max(0.0, Math.min(100.0, (currentValue / targetAmount) * 100.0));
    return Math.round(pct * 10.0) / 10.0;
  }

  /**
   * Monthly contribution required to close the gap between {@code currentValue} and
   * {@code targetAmount} by the target date, assuming the current corpus compounds at
   * {@code annualReturn} (fraction, 0.12 = 12%).
   *
   * <p>Formula (Issue #34): with {@code n = max(1, monthsRemaining)} and {@code r = annualReturn /
   * 12}, returns 0 when already funded (or coast-funded); null when the target date has passed;
   * {@code (target - current) / n} when {@code r ≈ 0}; else {@code (target - futureCurrent) * r /
   * (factor - 1)} where {@code futureCurrent = current * (1+r)^n} and {@code factor = (1+r)^n}.
   * The result is rounded to the nearest rupee. Returns {@code null} for a non-positive target
   * (a corrupt entry can never be funded) and {@code 0.0} when a huge horizon overflows
   * {@code (1 + r)^n} to {@code Infinity}.
   */
  public static Double goalRequiredMonthlyContribution(
      double currentValue,
      double targetAmount,
      int monthsRemaining,
      double annualReturn,
      boolean targetDatePassed) {
    if (targetAmount <= 0) {
      return null; // corrupt/non-positive target: nothing to fund
    }
    if (currentValue >= targetAmount) {
      return 0.0;
    }
    if (targetDatePassed) {
      return null;
    }
    int n = Math.max(1, monthsRemaining);
    double r = annualReturn / 12.0;
    double payment;
    if (Math.abs(r) < 1e-12) {
      payment = (targetAmount - currentValue) / n;
    } else {
      double factor = Math.pow(1 + r, n);
      if (!Double.isFinite(factor)) {
        return 0.0; // horizon so long that (1+r)^n overflows; compounding alone closes the gap
      }
      double futureCurrent = currentValue * factor;
      if (futureCurrent >= targetAmount) {
        payment = 0.0;
      } else {
        payment = (targetAmount - futureCurrent) * r / (factor - 1.0);
      }
    }
    return (double) Math.round(Math.max(0.0, payment));
  }

  /**
   * Derived goal status (Issue #34): BEHIND when the target is non-positive (a corrupt entry);
   * COMPLETED when {@code currentValue >= targetAmount}; BEHIND when the target date has passed,
   * the monthly return is (near) zero (a zero return cannot compound the corpus up to the target),
   * or the compounded corpus falls short; otherwise ON_TRACK when {@code currentValue * (1+r)^n >=
   * targetAmount} with {@code n = max(1, monthsRemaining)} and {@code r = annualReturn / 12}.
   */
  public static String goalStatus(
      double currentValue,
      double targetAmount,
      int monthsRemaining,
      double annualReturn,
      boolean targetDatePassed) {
    if (targetAmount <= 0) {
      return "BEHIND"; // corrupt/non-positive target is never on-track or completed
    }
    if (currentValue >= targetAmount) {
      return "COMPLETED";
    }
    if (targetDatePassed) {
      return "BEHIND";
    }
    double r = annualReturn / 12.0;
    if (Math.abs(r) < 1e-12) {
      return "BEHIND";
    }
    int n = Math.max(1, monthsRemaining);
    return currentValue * Math.pow(1 + r, n) >= targetAmount ? "ON_TRACK" : "BEHIND";
  }

  /**
   * Projected completion month (ISO {@code YYYY-MM}) when {@code currentValue} compounds to
   * {@code targetAmount} at {@code annualReturn} with zero additional contributions.
   *
   * <p>Formula (Issue #34): {@code months = ceil(ln(target / current) / ln(1 + r))} with
   * {@code r = annualReturn / 12}; returns the current month when already funded, null when the
   * target is non-positive (corrupt entry) or the corpus is non-positive or {@code r <= 1e-12}
   * (unreachable), or when {@code months} is non-finite or exceeds 1200.
   */
  public static String goalProjectedCompletion(
      double currentValue, double targetAmount, double annualReturn, LocalDate today) {
    if (targetAmount <= 0) {
      return null; // corrupt/non-positive target: nothing to project towards
    }
    if (currentValue >= targetAmount) {
      return YearMonth.from(today).toString();
    }
    double r = annualReturn / 12.0;
    if (currentValue <= 0 || r <= 1e-12) {
      return null;
    }
    double months = Math.ceil(Math.log(targetAmount / currentValue) / Math.log(1.0 + r));
    if (!Double.isFinite(months) || months > 1200) {
      return null;
    }
    return YearMonth.from(today).plusMonths((long) months).toString();
  }

  /** Result of {@link #sipGrowth}: future value and the total amount invested. */
  public record SipResult(double futureValue, double invested) {}
}