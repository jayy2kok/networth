package com.networth.math;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Known-value and edge-case tests for the shared financial maths (Issue #35). */
class FinancialMathTest {

  // ── Real monthly rate ─────────────────────────────────────────────────

  /** 12% nominal / 6% inflation → the canonical ~0.4599% real monthly rate. */
  @Test
  void realMonthlyRateForTwelveAndSixPercent() {
    assertEquals(0.0045989, FinancialMath.realMonthlyRate(0.12, 0.06), 1e-7);
  }

  /** Zero inflation leaves the real rate equal to the monthly nominal rate. */
  @Test
  void realMonthlyRateWithZeroInflation() {
    assertEquals(Math.pow(1.12, 1.0 / 12) - 1, FinancialMath.realMonthlyRate(0.12, 0.0), 1e-12);
  }

  // ── yearsToFire ───────────────────────────────────────────────────────

  /** Already at FIRE returns 0 years regardless of savings pace. */
  @Test
  void yearsToFireZeroWhenAlreadyAtTarget() {
    assertEquals(0.0, FinancialMath.yearsToFire(1_000_000, 1_000_000, 0, 0.12, 0.06), 1e-12);
  }

  /** A non-positive fire target is uncomputable (null). */
  @Test
  void yearsToFireNullForNonPositiveTarget() {
    assertNull(FinancialMath.yearsToFire(0, 100, 10_000, 0.12, 0.06));
  }

  /** Zero real return reduces the TVM to a linear equation. */
  @Test
  void yearsToFireLinearAtZeroRealReturn() {
    assertEquals(
        83.333, FinancialMath.yearsToFire(2_000_000, 1_000_000, 1000, 0.05, 0.05), 0.01);
  }

  /** A negative savings pace (spending exceeds income) is unreachable. */
  @Test
  void yearsToFireNullWhenTrajectoryMovesAway() {
    assertNull(FinancialMath.yearsToFire(1_000_000, 0, -1000, 0.12, 0.06));
  }

  /** Inflation above return gives a negative real rate; monthly savings still reach the target. */
  @Test
  void yearsToFireReachableWithNegativeRealReturn() {
    Double years = FinancialMath.yearsToFire(1_000_000, 0, 20_000, 0.04, 0.08);
    assertTrue(years != null && years > 0);
  }

  /** Inflation above return with no savings erodes the corpus and can never reach the target. */
  @Test
  void yearsToFireNullWhenNegativeRealReturnMovesAway() {
    assertNull(FinancialMath.yearsToFire(1_000_000, 500_000, 0, 0.04, 0.08));
  }

  // ── requiredMonthlySavingsForFire ─────────────────────────────────────

  /** Already at FIRE needs nothing more. */
  @Test
  void requiredSavingsZeroWhenAlreadyAtTarget() {
    assertEquals(
        0.0,
        FinancialMath.requiredMonthlySavingsForFire(1_000_000, 1_000_000, 60, 0.12, 0.06),
        1e-12);
  }

  /** A passed horizon that hasn't reach the target is uncomputable. */
  @Test
  void requiredSavingsNullWhenHorizonPassed() {
    assertNull(FinancialMath.requiredMonthlySavingsForFire(3_000_000, 1_000_000, 0, 0.12, 0.06));
  }

  /** Compounding alone reaches the target → Coast FIRE, zero required savings. */
  @Test
  void requiredSavingsZeroWhenCoastFireComesFree() {
    assertEquals(
        0.0,
        FinancialMath.requiredMonthlySavingsForFire(3_000_000, 2_000_000, 180, 0.12, 0.06),
        1e-9);
  }

  /** Zero real return splits the remaining gap evenly across the months. */
  @Test
  void requiredSavingsLinearAtZeroRealReturn() {
    assertEquals(
        8333.333,
        FinancialMath.requiredMonthlySavingsForFire(2_000_000, 1_000_000, 120, 0.05, 0.05),
        0.01);
  }

  // ── EMI ───────────────────────────────────────────────────────────────

  /** ₹10,00,000 @ 8.5% p.a. for 20 years → ≈ ₹8,678/month (standard amortization). */
  @Test
  void emiKnownVectorTenLakhEightyFiveExTwentyYears() {
    assertEquals(8678.0, FinancialMath.money(FinancialMath.emi(1_000_000, 8.5, 240)), 1.0);
  }

  /** Zero interest → principal split evenly across the tenure. */
  @Test
  void emiAtZeroRateIsPrincipalOverMonths() {
    assertEquals(1_000_000.0 / 240, FinancialMath.emi(1_000_000, 0, 240), 1e-9);
  }

  /** A one-month horizon repays capital plus a single month of interest. */
  @Test
  void emiOneMonthTenure() {
    double expected = 1_000_000 * (1 + 0.12 / 12);
    assertEquals(expected, FinancialMath.emi(1_000_000, 12, 1), 0.01);
  }

  @Test
  void emiRejectsNonPositivePrincipal() {
    assertThrows(IllegalArgumentException.class, () -> FinancialMath.emi(0, 8.5, 240));
    assertThrows(IllegalArgumentException.class, () -> FinancialMath.emi(-100, 8.5, 240));
  }

  @Test
  void emiRejectsNonPositiveTenure() {
    assertThrows(IllegalArgumentException.class, () -> FinancialMath.emi(1_000_000, 8.5, 0));
  }

  // ── SIP growth ────────────────────────────────────────────────────────

  /** ₹10,000/mo @ 12% for 10 years → ≈ ₹23.2L, of which ₹12L invested. */
  @Test
  void sipGrowthKnownVectorTenThousandAtTwelvePercentTenYears() {
    FinancialMath.SipResult result = FinancialMath.sipGrowth(10_000, 12, 0, 10);
    assertEquals(1_200_000, result.invested(), 1e-9);
    assertEquals(2_323_391, result.futureValue(), 50);
  }

  /** Contributions step up by the year; the invested amount stays exact. */
  @Test
  void sipGrowthStepUpInvestedIsExact() {
    FinancialMath.SipResult result = FinancialMath.sipGrowth(10_000, 12, 10, 3);
    assertEquals(397_200, result.invested(), 1e-9);
    assertTrue(result.futureValue() > result.invested());
  }

  /** The minimum horizon of one year = 12 monthly contributions; the first compounds 12 months. */
  @Test
  void sipGrowthOneYearTenure() {
    FinancialMath.SipResult result = FinancialMath.sipGrowth(10_000, 12, 0, 1);
    assertEquals(120_000, result.invested(), 1e-9);
    assertEquals(128_093.27, result.futureValue(), 1.0);
  }

  @Test
  void sipGrowthRejectsNonPositiveInputs() {
    assertThrows(IllegalArgumentException.class, () -> FinancialMath.sipGrowth(0, 12, 0, 10));
    assertThrows(IllegalArgumentException.class, () -> FinancialMath.sipGrowth(10_000, 12, 0, 0));
  }

  /** Fractional years round to whole months: 1.5 years = 18 contributions. */
  @Test
  void sipGrowthFractionalYearsRoundsToWholeMonths() {
    FinancialMath.SipResult result = FinancialMath.sipGrowth(10_000, 12, 0, 1.5);
    assertEquals(180_000, result.invested(), 1e-9);
  }

  // ── money rounding ────────────────────────────────────────────────────

  @Test
  void moneyRoundsToPaise() {
    assertEquals(1234.57, FinancialMath.money(1234.5651), 1e-9);
    assertEquals(1234.56, FinancialMath.money(1234.564), 1e-9);
    assertEquals(1_000_000.0, FinancialMath.money(1_000_000.004), 1e-9);
  }

  /** Non-finite values can never be valid money; guard against NaN/Infinity results. */
  @Test
  void moneyRejectsNonFiniteValues() {
    assertThrows(IllegalArgumentException.class, () -> FinancialMath.money(Double.NaN));
    assertThrows(
        IllegalArgumentException.class, () -> FinancialMath.money(Double.POSITIVE_INFINITY));
  }
}