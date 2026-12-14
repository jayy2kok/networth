package com.networth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.networth.init.SampleDatasetFactory;
import com.networth.model.DashboardSummary;
import com.networth.model.document.ExpenseEntry;
import com.networth.model.document.FinancialProfileDocument;
import com.networth.model.document.IncomeEntry;
import com.networth.model.document.InvestmentEntry;
import com.networth.model.document.LiabilityEntry;
import com.networth.model.document.SnapshotDocument;
import com.networth.model.document.UserDocument;
import com.networth.model.document.UserSettingsDocument;
import com.networth.repository.FinancialProfileRepository;
import com.networth.repository.UserRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Coast-aware FIRE, EMI, and runway/Emergency-Fund unit tests for {@link CalculationService}. */
class CalculationServiceTest {

  private static final String USER_ID = "u";

  private final FinancialProfileRepository profileRepo = mock(FinancialProfileRepository.class);
  private final UserRepository userRepo = mock(UserRepository.class);
  private CalculationService service;

  @BeforeEach
  void setUp() {
    service = new CalculationService(profileRepo, userRepo);
  }

  // ── Coast-aware yearsToFire & fireRequiredMonthlySavings symmetry ─────

  /**
   * With expectedReturn == inflation (zero real return) the Coast-aware TVM reduces to a linear
   * equation, so sinking exactly the required monthly amount must give yearsToFire ==
   * yearsToRetirement.
   */
  @Test
  void yearsToFireMatchesRetirementWhenCurrentSavingsEqualRequired() {
    DashboardSummary s = calculate(buildZeroRealReturnProfile(15000.0), settings(30, 40, 6.0, 6.0));
    assertEquals(2000000.0, s.getFireAmount(), 1.0);
    assertEquals(8333.33, s.getSavingsPA() / 12.0, 0.1);
    assertEquals(8333.33, s.getFireRequiredMonthlySavings(), 0.1);
    assertEquals(0.0, s.getFireMonthlySavingsSurplus(), 0.1);
    assertEquals(10.0, s.getYearsToRetirement(), 0.01);
    assertEquals(10.0, s.getYearsToFire(), 0.01);
  }

  /** Sinking less than required must push yearsToFire beyond the retirement horizon. */
  @Test
  void shortfallPushesYearsToFirePastRetirement() {
    DashboardSummary s = calculate(buildZeroRealReturnProfile(12000.0), settings(30, 40, 6.0, 6.0));
    assertEquals(5333.33, s.getSavingsPA() / 12.0, 0.1);
    assertTrue(s.getFireMonthlySavingsSurplus() < 0);
    assertTrue(s.getYearsToFire() > s.getYearsToRetirement());
  }

  /** Sinking more than required must pull yearsToFire inside the retirement horizon. */
  @Test
  void surplusPullsYearsToFireInsideRetirement() {
    DashboardSummary s = calculate(buildZeroRealReturnProfile(17000.0), settings(30, 40, 6.0, 6.0));
    assertEquals(10333.33, s.getSavingsPA() / 12.0, 0.1);
    assertTrue(s.getFireMonthlySavingsSurplus() > 0);
    assertTrue(s.getYearsToFire() < s.getYearsToRetirement());
  }

  /**
   * Coast FIRE: netWorth compounds past the target before retirement, so the required monthly
   * savings is 0.0 — and yearsToFire stays finite even when monthly net savings is exactly 0.
   */
  @Test
  void coastFireNeedsZeroMonthlySavingsAndFiniteYearsToFire() {
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .incomes(List.of(monthlyIncome(10000.0)))
            .expenses(List.of(expense("Essentials", "NEED", 10000.0, true, true)))
            .investments(List.of(liquidInvestment(2000000.0)))
            .build();
    DashboardSummary s = calculate(profile, settings(35, 50, 12.0, 6.0));
    assertEquals(3000000.0, s.getFireAmount(), 1.0);
    assertEquals(0.0, s.getSavingsPA(), 1.0); // income == expense → ₹0 monthly net savings
    assertEquals(0.0, s.getFireRequiredMonthlySavings(), 1e-9); // Coast FIRE achieved
    assertEquals(0.0, s.getFireMonthlySavingsSurplus(), 0.001);
    assertNotNull(s.getYearsToFire());
    assertTrue(s.getYearsToFire() > 0);
    assertTrue(s.getYearsToFire() < s.getYearsToRetirement());
    assertEquals(15.0, s.getYearsToRetirement(), 0.01);
  }

  /** FIRE achieved (netWorth >= fireAmount) yields 0 years/required even past retirement age. */
  @Test
  void fireAlreadyAchievedReturnsZeroEvenPastRetirementAge() {
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .incomes(List.of(monthlyIncome(10000.0)))
            .expenses(List.of(expense("Essentials", "NEED", 10000.0, true, true)))
            .investments(List.of(liquidInvestment(3500000.0)))
            .build();
    DashboardSummary s = calculate(profile, settings(55, 50, 12.0, 6.0)); // retirement age passed
    assertEquals(3000000.0, s.getFireAmount(), 1.0);
    assertEquals(0.0, s.getYearsToFire(), 1e-9);
    assertEquals(0.0, s.getFireRequiredMonthlySavings(), 1e-9);
    assertEquals(0.0, s.getYearsToRetirement(), 0.01);
  }

  /** Spending exceeds income: yearsToFire is unreachable but the required savings stay positive. */
  @Test
  void negativeMonthlySavingsMakesYearsToFireNullButRequiredPositive() {
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .incomes(List.of(monthlyIncome(5000.0)))
            .expenses(List.of(expense("Essentials", "NEED", 10000.0, true, true)))
            .investments(List.of(liquidInvestment(1000000.0)))
            .build();
    DashboardSummary s = calculate(profile, settings(30, 40, 12.0, 6.0));
    assertEquals(3000000.0, s.getFireAmount(), 1.0);
    assertEquals(-5000.0, s.getSavingsPA() / 12.0, 0.01);
    assertNull(s.getYearsToFire());
    assertNotNull(s.getFireRequiredMonthlySavings());
    assertTrue(s.getFireRequiredMonthlySavings() > 0);
    assertNotNull(s.getFireMonthlySavingsSurplus());
    assertTrue(s.getFireMonthlySavingsSurplus() < 0);
  }

  /** Negative net worth still yields a finite projection when savings pace supports it. */
  @Test
  void negativeNetWorthStillYieldsFiniteProjection() {
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .incomes(List.of(monthlyIncome(30000.0)))
            .expenses(List.of(expense("Essentials", "NEED", 10000.0, true, true)))
            .investments(List.of(liquidInvestment(500000.0)))
            .liabilities(List.of(liability(0.0, 800000.0)))
            .build();
    DashboardSummary s = calculate(profile, settings(30, 40, 12.0, 6.0));
    assertTrue(s.getNetWorth() < 0);
    assertEquals(20000.0, s.getSavingsPA() / 12.0, 0.01);
    assertNotNull(s.getYearsToFire());
    assertTrue(s.getYearsToFire() > 0);
    assertNotNull(s.getFireRequiredMonthlySavings());
    assertTrue(s.getFireRequiredMonthlySavings() > 0);
    assertTrue(s.getFireMonthlySavingsSurplus() < 0);
  }

  /** Inflation above expected return (negative real rate) still resolves a required pace. */
  @Test
  void negativeRealReturnStillComputesRequiredAndFiniteYears() {
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .incomes(List.of(monthlyIncome(25000.0)))
            .expenses(List.of(expense("Essentials", "NEED", 10000.0, true, true)))
            .investments(List.of(liquidInvestment(2000000.0)))
            .build();
    DashboardSummary s = calculate(profile, settings(30, 40, 4.0, 8.0));
    assertEquals(3000000.0, s.getFireAmount(), 1.0);
    assertEquals(15000.0, s.getSavingsPA() / 12.0, 0.01);
    assertNotNull(s.getYearsToFire());
    assertTrue(s.getYearsToFire() > 0);
    assertNotNull(s.getFireRequiredMonthlySavings());
    assertTrue(s.getFireRequiredMonthlySavings() > 0);
    assertTrue(s.getFireMonthlySavingsSurplus() < 0);
  }

  // ── Null / uncomputable edge cases ────────────────────────────────────

  /** A zero fireAmount (no in-FIRE expenses) makes every FIRE-pace field null. */
  @Test
  void noFireExpensesYieldsNullFirePace() {
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .investments(List.of(liquidInvestment(100000.0)))
            .build();
    DashboardSummary s = calculate(profile, settings(30, 40, 12.0, 6.0));
    assertEquals(0.0, s.getFireAmount(), 1e-9);
    assertNull(s.getYearsToFire());
    assertNull(s.getFireRequiredMonthlySavings());
    assertNull(s.getFireMonthlySavingsSurplus());
  }

  /** Missing DOB blocks the required-savings computation but not yearsToFire. */
  @Test
  void missingDobYieldsNullRequiredButFiniteYearsToFire() {
    UserSettingsDocument noDob =
        UserSettingsDocument.builder()
            .retirementAge(40)
            .expectedReturnRate(12.0)
            .inflationRate(6.0)
            .build();
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .incomes(List.of(monthlyIncome(20000.0)))
            .expenses(List.of(expense("Essentials", "NEED", 10000.0, true, true)))
            .investments(List.of(liquidInvestment(1000000.0)))
            .build();
    DashboardSummary s = calculate(profile, noDob);
    assertNull(s.getYearsToRetirement());
    assertNull(s.getFireRequiredMonthlySavings());
    assertNull(s.getFireMonthlySavingsSurplus());
    assertNotNull(s.getYearsToFire());
    assertTrue(s.getYearsToFire() > 0);
  }

  /** Retirement age passed (netWorth < fireAmount) yields null required savings. */
  @Test
  void pastRetirementAgeYieldsNullRequired() {
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .incomes(List.of(monthlyIncome(20000.0)))
            .expenses(List.of(expense("Essentials", "NEED", 10000.0, true, true)))
            .investments(List.of(liquidInvestment(1000000.0)))
            .build();
    DashboardSummary s = calculate(profile, settings(55, 40, 12.0, 6.0));
    assertEquals(0.0, s.getYearsToRetirement(), 0.01);
    assertNull(s.getFireRequiredMonthlySavings());
    assertNull(s.getFireMonthlySavingsSurplus());
    assertNotNull(s.getYearsToFire());
  }

  // ── EMI & runway / Emergency-Fund consistency ─────────────────────────

  /** EMI drains savingsPA/savingsRate and tightens the runway, but never inflates fireAmount. */
  @Test
  void emiReducesSavingsAndTightensRunwayButStaysOutOfFireAmount() {
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .incomes(List.of(monthlyIncome(30000.0)))
            .expenses(List.of(expense("Essentials", "NEED", 10000.0, true, true)))
            .investments(List.of(liquidInvestment(1000000.0)))
            .liabilities(List.of(liability(5000.0, 200000.0)))
            .build();
    DashboardSummary s = calculate(profile, settings(30, 40, 12.0, 6.0));
    assertEquals(5000.0, s.getTotalMonthlyEmi(), 0.01);
    assertEquals(180000.0, s.getExpensePA(), 1.0); // 12 × 10000 + 12 × 5000
    assertEquals(180000.0, s.getSavingsPA(), 1.0); // 360000 - 180000
    assertEquals(50.0, s.getSavingsRate(), 0.1);
    assertEquals(15000.0, s.getMonthlyExpenses(), 0.01); // 10000 + 5000 EMI
    assertEquals(90000.0, s.getEmergencyFundTarget(), 0.01); // 6 × 15000
    assertEquals(1000000.0 / 15000.0, s.getRunwayMonths(), 0.001);
    assertEquals(3000000.0, s.getFireAmount(), 1.0); // 25 × 120000 — EMI excluded
  }

  /**
   * Runway/Emergency-Fund count only NEED-with-includeInRunway + EMIs: WANT/SAVINGS with
   * includeInRunway=true and NEED with includeInRunway=false stay out.
   */
  @Test
  void runwayFiltersToNeedWithIncludeInRunwayAndFireToNonSavingsInFire() {
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .incomes(List.of(monthlyIncome(30000.0)))
            .expenses(
                List.of(
                    expense("Essentials", "NEED", 10000.0, true, true),
                    expense("Dining", "WANT", 5000.0, true, true), // WANT → excluded from runway
                    expense("SIP", "SAVINGS", 3000.0, true, false), // SAVINGS → excluded from both
                    expense("Insurance", "NEED", 2000.0, false, true))) // in FIRE, not runway
            .investments(List.of(liquidInvestment(1000000.0)))
            .build();
    DashboardSummary s = calculate(profile, settings(30, 40, 12.0, 6.0));
    assertEquals(10000.0, s.getMonthlyExpenses(), 0.01);
    assertEquals(60000.0, s.getEmergencyFundTarget(), 0.01); // 6 × 10000
    assertEquals(1000000.0 / 10000.0, s.getRunwayMonths(), 0.001);
    assertEquals(5100000.0, s.getFireAmount(), 1.0); // (10000 + 5000 + 2000) × 12 × 25
    assertEquals(13000.0, s.getSavingsPA() / 12.0, 0.01); // (360000 − 204000) / 12
  }

  // ── Canonical sample dataset (design.md §16) ──────────────────────────

  /** The latest §16 snapshot must match the live computed summary on the aligned formulas. */
  @Test
  void sampleDatasetLatestSnapshotMatchesComputedSummary() {
    FinancialProfileDocument profile = SampleDatasetFactory.buildProfile(USER_ID);
    DashboardSummary s = calculate(profile, SampleDatasetFactory.personaSettings());

    // Income & Savings with EMI included: ₹3,10,000/mo → ₹1,10,500/mo net, 35.6% rate.
    assertEquals(3720000.0, s.getIncomePA(), 1.0);
    assertEquals(2394000.0, s.getExpensePA(), 1.0);
    assertEquals(1326000.0, s.getSavingsPA(), 1.0);
    assertEquals(110500.0, s.getSavingsPA() / 12.0, 0.01);
    assertEquals(35.645, s.getSavingsRate(), 0.01);

    // Runway / Emergency Fund with EMI: ₹1,17,800 NEED + ₹32,000 EMI = ₹1,49,800/mo.
    assertEquals(32000.0, s.getTotalMonthlyEmi(), 0.01);
    assertEquals(149800.0, s.getMonthlyExpenses(), 0.01);
    assertEquals(898800.0, s.getEmergencyFundTarget(), 0.01);
    assertEquals(8546000.0, s.getLiquidAssets(), 1.0);
    assertEquals(8546000.0 / 149800.0, s.getRunwayMonths(), 1e-9);

    // 25× fireAmount excludes finite EMIs (₹1,00,000/mo FIRE-eligible → ₹3,00,00,000).
    assertEquals(30000000.0, s.getFireAmount(), 1.0);

    // Coast FIRE on the canonical dataset: required ₹0/mo, surplus equals current net savings.
    assertEquals(0.0, s.getFireRequiredMonthlySavings(), 1e-9);
    assertEquals(110500.0, s.getFireMonthlySavingsSurplus(), 0.01);
    assertNotNull(s.getYearsToFire());
    assertTrue(s.getYearsToFire() > 0);
    assertEquals(18.0, s.getYearsToRetirement(), 0.01);

    // Latest canonical snapshot matches the computed summary.
    List<SnapshotDocument> snapshots = SampleDatasetFactory.buildSnapshots(USER_ID);
    SnapshotDocument latest = snapshots.get(snapshots.size() - 1);
    assertEquals(35.6, latest.getSavingsRate(), 0.1);
    assertEquals(s.getSavingsRate(), latest.getSavingsRate(), 0.1);
    assertEquals(s.getRunwayMonths(), latest.getRunwayMonths(), 1e-9);
  }

  // ── Helpers ───────────────────────────────────────────────────────────

  /** Zero real return: ₹80k/yr spend → ₹20L FIRE target, ₹10L net worth. */
  private static FinancialProfileDocument buildZeroRealReturnProfile(double monthlyIncome) {
    return FinancialProfileDocument.builder()
        .incomes(List.of(monthlyIncome(monthlyIncome)))
        .expenses(List.of(expense("Essentials", "NEED", 6666.6667, true, true)))
        .investments(List.of(liquidInvestment(1000000.0)))
        .build();
  }

  private DashboardSummary calculate(
      FinancialProfileDocument profile, UserSettingsDocument settings) {
    when(profileRepo.findByUserId(USER_ID))
        .thenReturn(Optional.ofNullable(profile));
    when(userRepo.findById(USER_ID))
        .thenReturn(
            Optional.of(UserDocument.builder().id(USER_ID).settings(settings).build()));
    return service.calculate(USER_ID);
  }

  private static UserSettingsDocument settings(
      int currentAge, int retirementAge, double expectedReturnRate, double inflationRate) {
    return UserSettingsDocument.builder()
        .dateOfBirth(LocalDate.now().minusYears(currentAge).toString())
        .retirementAge(retirementAge)
        .expectedReturnRate(expectedReturnRate)
        .inflationRate(inflationRate)
        .build();
  }

  private static IncomeEntry monthlyIncome(double monthly) {
    return IncomeEntry.builder()
        .source("SALARY")
        .amount(monthly)
        .amountInr(monthly)
        .currency("INR")
        .frequency("MONTHLY")
        .build();
  }

  private static ExpenseEntry expense(
      String name,
      String category,
      double monthly,
      boolean includeInRunway,
      boolean includeInFire) {
    return ExpenseEntry.builder()
        .name(name)
        .category(category)
        .amount(monthly)
        .monthlyAmountINR(monthly)
        .annualAmountINR(monthly * 12.0)
        .currency("INR")
        .frequency("MONTHLY")
        .isProjected(false)
        .includeInRunway(includeInRunway)
        .includeInFIRE(includeInFire)
        .build();
  }

  private static LiabilityEntry liability(double emi, double outstandingAmount) {
    return LiabilityEntry.builder()
        .name("HDFC Loan")
        .type("HOME_LOAN")
        .outstandingAmount(outstandingAmount)
        .emi(emi)
        .build();
  }

  private static InvestmentEntry liquidInvestment(double currentValue) {
    return InvestmentEntry.builder()
        .name("Liquid Fund")
        .investmentType("CASH_EQUIVALENT")
        .currentValue(currentValue)
        .currentValueINR(currentValue)
        .investedValue(currentValue)
        .investedValueINR(currentValue)
        .categories(List.of("LIQUID"))
        .build();
  }
}