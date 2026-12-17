package com.networth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.networth.calculator.CalculatorDefinition;
import com.networth.calculator.CalculatorExecution;
import com.networth.calculator.CalculatorInfo;
import com.networth.calculator.CalculatorRegistry;
import com.networth.calculator.EmiCalculator;
import com.networth.calculator.FireCalculator;
import com.networth.calculator.SipGrowthCalculator;
import com.networth.exception.InvalidArgumentsException;
import com.networth.exception.UnknownCalculatorException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Registry wiring, DTO mapping, and validation/execution of the three seed calculators against the
 * real definitions (Issue #35). The service is constructed directly — no Spring context needed —
 * because both collaborators are plain objects.
 */
class PublicCalculatorServiceTest {

  private static final List<CalculatorDefinition> DEFINITIONS =
      List.of(
          new FireCalculator().fireCalculatorDefinition(),
          new EmiCalculator().emiCalculatorDefinition(),
          new SipGrowthCalculator().sipGrowthCalculatorDefinition());

  private CalculatorRegistry registry;
  private PublicCalculatorService service;

  @BeforeEach
  void setUp() {
    registry = new CalculatorRegistry(DEFINITIONS);
    service = new PublicCalculatorService(registry, "http://localhost:5050");
  }

  // ── Registry ──────────────────────────────────────────────────────────

  @Test
  void catalogueIsSortedByCategoryThenId() {
    assertEquals(
        List.of("sip-growth", "emi", "fire"),
        registry.all().stream().map(CalculatorDefinition::id).toList());
  }

  @Test
  void getMapsFullDefinitionWithDefaults() {
    CalculatorInfo fire = service.get("fire");
    assertEquals("fire", fire.id());
    assertEquals(5, fire.inputSchema().size());
    assertEquals("12.0", fire.defaults().get("expectedReturn"));
    assertEquals("6.0", fire.defaults().get("inflation"));
    assertEquals("0.0", fire.defaults().get("currentCorpus"));
    assertEquals("http://localhost:5050/calculators/fire", fire.url());
    assertTrue(fire.assumptions().size() >= 3);
  }

  @Test
  void unknownCalculatorThrows() {
    assertThrows(UnknownCalculatorException.class, () -> service.get("nope"));
    assertThrows(UnknownCalculatorException.class, () -> service.execute("nope", Map.of()));
  }

  // ── FIRE calculator ───────────────────────────────────────────────────

  @Test
  void fireComputesTargetGapAndYears() {
    CalculatorExecution execution =
        service.execute(
            "fire",
            Map.of(
                "monthlyExpenses", 100_000.0,
                "currentCorpus", 1_000_000.0,
                "monthlySavings", 50_000.0));

    Map<String, Object> result = execution.result();
    assertEquals(30_000_000.0, result.get("fireTarget"));
    assertEquals(29_000_000.0, result.get("fireGap"));
    assertEquals(3.33, (double) result.get("fireProgressPercent"), 0.01);
    assertEquals(22.46, (double) result.get("yearsToFire"), 1.0);
  }

  @Test
  void fireAppliesDefaultsAndEchoesValidatedInputs() {
    CalculatorExecution execution = service.execute("fire", Map.of("monthlyExpenses", 50_000.0));

    assertEquals(0.0, execution.inputs().get("currentCorpus"));
    assertEquals(0.0, execution.inputs().get("monthlySavings"));
    assertEquals(12.0, execution.inputs().get("expectedReturn"));
    assertEquals(6.0, execution.inputs().get("inflation"));
    assertEquals(15_000_000.0, execution.result().get("fireTarget"));
  }

  @Test
  void fireMissingRequiredFieldIsRejected() {
    InvalidArgumentsException ex =
        assertThrows(InvalidArgumentsException.class, () -> service.execute("fire", Map.of()));
    assertTrue(ex.getErrors().stream().anyMatch(e -> "monthlyExpenses".equals(e.field())));
  }

  @Test
  void fireOutOfRangeFieldIsRejected() {
    InvalidArgumentsException ex =
        assertThrows(
            InvalidArgumentsException.class,
            () ->
                service.execute(
                    "fire", Map.of("monthlyExpenses", 50_000.0, "expectedReturn", 45.0)));
    assertTrue(
        ex.getErrors().stream()
            .anyMatch(
                e -> "expectedReturn".equals(e.field()) && e.message().contains("40")));
  }

  /** Negative savings spend exceeds income: yearsToFire is null; the rest still holds. */
  @Test
  void fireUnreachableYieldsNullYears() {
    // Zero corpus and zero savings can never compound toward a positive target.
    CalculatorExecution execution =
        service.execute(
            "fire",
            Map.of(
                "monthlyExpenses", 200_000.0,
                "currentCorpus", 0.0,
                "monthlySavings", 0.0));
    assertNull(execution.result().get("yearsToFire"));
    assertEquals(60_000_000.0, execution.result().get("fireTarget"));
  }

  // ── EMI calculator ────────────────────────────────────────────────────

  @Test
  void emiComputesMonthlyPaymentAndTotalInterest() {
    CalculatorExecution execution =
        service.execute(
            "emi",
            Map.of("principal", 1_000_000.0, "annualRate", 8.5, "tenureYears", 20.0));

    Map<String, Object> result = execution.result();
    assertEquals(240, result.get("tenureMonths"));
    assertEquals(8678.0, (double) result.get("monthlyEmi"), 2.0);
    double totalPayment = (double) result.get("totalPayment");
    double monthlyEmi = (double) result.get("monthlyEmi");
    assertEquals(totalPayment, monthlyEmi * 240, 10.0);
    assertEquals(totalPayment - 1_000_000.0, (double) result.get("totalInterest"), 1.0);
  }

  /** Numeric strings are coerced; coerced values are echoed back. */
  @Test
  void emiCoercesNumericStrings() {
    CalculatorExecution execution =
        service.execute(
            "emi",
            Map.of(
                "principal",
                "1000000",
                "annualRate",
                "8.5",
                "tenureYears",
                "20"));

    assertEquals(1_000_000.0, execution.inputs().get("principal"));
    assertEquals(8.5, execution.inputs().get("annualRate"));
    assertEquals(20.0, execution.inputs().get("tenureYears"));
    assertEquals(8678.0, (double) execution.result().get("monthlyEmi"), 2.0);
  }

  @Test
  void emiNonNumericStringIsRejected() {
    InvalidArgumentsException ex =
        assertThrows(
            InvalidArgumentsException.class,
            () ->
                service.execute(
                    "emi",
                    Map.of("principal", "abc", "annualRate", "8.5", "tenureYears", "20")));
    assertEquals("principal", ex.getErrors().get(0).field());
    assertTrue(ex.getErrors().get(0).message().contains("number"));
  }

  // ── SIP calculator ────────────────────────────────────────────────────

  @Test
  void sipComputesFutureValueAndWealthGained() {
    CalculatorExecution execution =
        service.execute("sip-growth", Map.of("monthlyInvestment", 50_000.0, "years", 10.0));

    Map<String, Object> result = execution.result();
    assertEquals(6_000_000.0, result.get("investedAmount"));
    assertEquals(11_616_955.0, (double) result.get("futureValue"), 1000.0);
    double wealthGained = (double) result.get("wealthGained");
    assertEquals(
        wealthGained,
        (double) result.get("futureValue") - (double) result.get("investedAmount"),
        1e-9);
  }

  /** A fractional horizon is treated as whole months, not silently truncated to whole years. */
  @Test
  void sipFractionalYearsComputesWholeMonths() {
    CalculatorExecution execution =
        service.execute("sip-growth", Map.of("monthlyInvestment", 10_000.0, "years", 1.5));
    assertEquals(1.5, execution.inputs().get("years"));
    // 1.5 years = 18 monthly contributions of ₹10,000 (18 months, not the 12 a truncation would).
    assertEquals(180_000.0, execution.result().get("investedAmount"));
  }

  /** IEEE 754 NaN passes no min/max check, so it must be rejected explicitly. */
  @Test
  void fireRejectsNanString() {
    InvalidArgumentsException ex =
        assertThrows(
            InvalidArgumentsException.class,
            () -> service.execute("fire", Map.of("monthlyExpenses", "NaN")));
    assertTrue(ex.getErrors().stream().anyMatch(e -> "monthlyExpenses".equals(e.field())));
  }

  /** A string that overflows to infinity must not reach the compute function. */
  @Test
  void fireRejectsNonFiniteNumber() {
    InvalidArgumentsException ex =
        assertThrows(
            InvalidArgumentsException.class,
            () -> service.execute("fire", Map.of("monthlyExpenses", "1e309")));
    assertTrue(ex.getErrors().stream().anyMatch(e -> "monthlyExpenses".equals(e.field())));
  }

  /** Fractional EMI tenure is rounded to whole months: 1.5 years → 18 instalments. */
  @Test
  void emiFractionalTenureComputesWholeMonths() {
    CalculatorExecution execution =
        service.execute(
            "emi", Map.of("principal", 1_000_000.0, "annualRate", 8.5, "tenureYears", 1.5));
    assertEquals(18, execution.result().get("tenureMonths"));
  }
}