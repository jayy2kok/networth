package com.networth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.networth.init.SampleDatasetFactory;
import com.networth.model.DashboardSummary;
import com.networth.model.GoalSummaryItem;
import com.networth.model.GoalsSummary;
import com.networth.model.document.ExpenseEntry;
import com.networth.model.document.FinancialProfileDocument;
import com.networth.model.document.GoalEntry;
import com.networth.model.document.IncomeEntry;
import com.networth.model.document.InvestmentEntry;
import com.networth.model.document.LiabilityEntry;
import com.networth.model.document.SnapshotDocument;
import com.networth.model.document.UserDocument;
import com.networth.model.document.UserSettingsDocument;
import com.networth.repository.FinancialProfileRepository;
import com.networth.repository.UserRepository;
import java.time.LocalDate;
import java.time.YearMonth;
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

  // ── Goals summary (Issue #34) ─────────────────────────────────────────

  /** A profile without goals yields an empty, all-zero summary. */
  @Test
  void noGoalsYieldsEmptySummary() {
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder().investments(List.of(liquidInvestment(100000.0))).build();
    GoalsSummary goals = calculate(profile, settings(30, 40, 12.0, 6.0)).getGoalsSummary();

    assertNotNull(goals);
    assertEquals(0, goals.getTotal());
    assertEquals(0, goals.getOnTrack());
    assertEquals(0, goals.getBehind());
    assertEquals(0, goals.getCompleted());
    assertEquals(0.0, goals.getTotalTargetInr(), 1e-9);
    assertEquals(0.0, goals.getTotalCurrentInr(), 1e-9);
    assertEquals(List.of(), goals.getItems());
  }

  /** Unfunded goal: 0.0% funded, positive contribution, projection unreachable at 0 corpus. */
  @Test
  void zeroPercentFundedGoal() {
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .goals(List.of(goal("Emergency", "EMERGENCY", 100000.0, 0.0, now().plusMonths(12))))
            .build();
    GoalSummaryItem item = single(profile);

    assertEquals(0.0, item.getFundedPct());
    assertEquals(12, item.getMonthsRemaining());
    assertEquals("BEHIND", item.getStatus());
    // (target - 0) * r / ((1+r)^n - 1) with r = 0.01, n = 12.
    assertEquals(7885.0, item.getRequiredMonthlyContribution());
    assertNull(item.getProjectedCompletion());
  }

  /** Mid-progress goal: 250000/300000 clamps to 83.3% and compounds on-track at 12% p.a. */
  @Test
  void midProgressGoalRoundedToOneDecimal() {
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .goals(List.of(goal("Home", "HOME", 300000.0, 250000.0, now().plusMonths(24))))
            .build();
    GoalSummaryItem item = single(profile);

    assertEquals(83.3, item.getFundedPct());
    assertEquals(24, item.getMonthsRemaining());
    assertEquals("ON_TRACK", item.getStatus());
    assertEquals(0.0, item.getRequiredMonthlyContribution()); // compounds past target
  }

  /** Over-funded goal clamps funding to 100% and reports COMPLETED with no contribution. */
  @Test
  void overFundedClampsAtHundredAndIsCompleted() {
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .goals(List.of(goal("Car", "CAR", 300000.0, 400000.0, now().plusMonths(24))))
            .build();
    GoalSummaryItem item = single(profile);

    assertEquals(100.0, item.getFundedPct());
    assertEquals("COMPLETED", item.getStatus());
    assertEquals(0.0, item.getRequiredMonthlyContribution());
    assertEquals(YearMonth.from(LocalDate.now()).toString(), item.getProjectedCompletion());
  }

  /** A passed target date is BEHIND with zero months left and a null contribution. */
  @Test
  void pastTargetDateIsBehindWithNullContribution() {
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .goals(List.of(goal("Trip", "VACATION", 100000.0, 50000.0, now().minusMonths(2))))
            .build();
    GoalSummaryItem item = single(profile);

    assertEquals(0, item.getMonthsRemaining());
    assertEquals("BEHIND", item.getStatus());
    assertNull(item.getRequiredMonthlyContribution());
    assertNotNull(item.getProjectedCompletion());
  }

  /** Zero expected return forces a linear contribution and cannot project a finish date. */
  @Test
  void zeroExpectedReturnUsesLinearContribution() {
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .goals(List.of(goal("College", "EDUCATION", 120000.0, 0.0, now().plusMonths(12))))
            .build();
    GoalSummaryItem item = single(profile, settings(30, 40, 0.0, 6.0));

    assertEquals("BEHIND", item.getStatus());
    assertEquals(10000.0, item.getRequiredMonthlyContribution()); // 120000 / 12 linear
    assertNull(item.getProjectedCompletion());
  }

  /** A one-month horizon requires the full gap in a single month. */
  @Test
  void oneMonthHorizonContributionCoversGap() {
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .goals(List.of(goal("Ring", "WEDDING", 12000.0, 0.0, now().plusMonths(1))))
            .build();
    GoalSummaryItem item = single(profile);

    assertEquals(1, item.getMonthsRemaining());
    assertEquals(12000.0, item.getRequiredMonthlyContribution());
  }

  /** A future target date less than a whole month away still counts as 0 months remaining. */
  @Test
  void subMonthFutureTargetCountsAsZeroMonths() {
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .goals(List.of(goal("Bumper", "CUSTOM", 100000.0, 0.0, now().plusDays(1))))
            .build();
    GoalSummaryItem item = single(profile);

    assertEquals(0, item.getMonthsRemaining()); // not yet passed, but this calendar month
    assertEquals("BEHIND", item.getStatus());
    // n clamps to 1 so the single month's contribution covers the full gap.
    assertEquals(100000.0, item.getRequiredMonthlyContribution());
    assertNull(item.getProjectedCompletion()); // zero corpus cannot compound
  }

  /** A corpus far too small to reach the target inside 1200 months has no projected finish date. */
  @Test
  void unreachableCorpusHasNoProjectedCompletion() {
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .goals(
                List.of(
                    GoalEntry.builder()
                        .id("g-horizon")
                        .name("Far Horizon")
                        .category("CUSTOM")
                        .targetAmount(1_000_000_000.0)
                        .targetAmountInr(1_000_000_000.0)
                        .currency("INR")
                        .currentValue(1.0)
                        .currentValueInr(1.0)
                        .targetDate(now().plusMonths(36))
                        .build()))
            .build();
    GoalSummaryItem item = single(profile);

    assertEquals(0.0, item.getFundedPct());
    // ln(1e9) / ln(1.01) ≈ 2083 months, beyond the 1200-month cap.
    assertNull(item.getProjectedCompletion());
    assertEquals("BEHIND", item.getStatus());
    // Contributions still close the 36-month gap; only the corpus projection caps.
    assertNotNull(item.getRequiredMonthlyContribution());
    assertTrue(item.getRequiredMonthlyContribution() > 0.0);
  }

  /** A corrupt non-positive target is never funded: BEHIND with null contribution/projection. */
  @Test
  void corruptNonPositiveTargetIsBehind() {
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .goals(List.of(goal("Corrupt", "CUSTOM", -100.0, 200.0, now().plusMonths(6))))
            .build();
    GoalSummaryItem item = single(profile);

    assertEquals(0.0, item.getFundedPct()); // clamps instead of dividing by zero
    assertEquals("BEHIND", item.getStatus());
    assertNull(item.getRequiredMonthlyContribution());
    assertNull(item.getProjectedCompletion());
  }

  /** Foreign-currency goals still aggregate in INR via the stored INR-normalized amounts. */
  @Test
  void foreignCurrencyGoalAggregatesInrNormals() {
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .goals(
                List.of(
                    GoalEntry.builder()
                        .id("g-usd")
                        .name("US Savings")
                        .category("CUSTOM")
                        .targetAmount(2000.0)
                        .targetAmountInr(170000.0)
                        .currency("USD")
                        .currentValue(1000.0)
                        .currentValueInr(85000.0)
                        .targetDate(now().plusMonths(36))
                        .build()))
            .build();
    GoalsSummary goals = calculate(profile, settings(30, 40, 12.0, 6.0)).getGoalsSummary();

    assertEquals(1, goals.getTotal());
    assertEquals(170000.0, goals.getTotalTargetInr(), 1e-9);
    assertEquals(85000.0, goals.getTotalCurrentInr(), 1e-9);
    GoalSummaryItem item = goals.getItems().get(0);
    assertEquals(50.0, item.getFundedPct());
    assertEquals("BEHIND", item.getStatus());
    // Derived on INR amounts: 36 months at 1% → 1123 rounds to ₹1123 (raw USD ≈ 13).
    assertEquals(1123.0, item.getRequiredMonthlyContribution());
  }

  /** The canonical §16 persona goals aggregate to 3 goals with the expected status split. */
  @Test
  void sampleDatasetGoalsSummaryMatchesExpected() {
    FinancialProfileDocument profile = SampleDatasetFactory.buildProfile(USER_ID);
    GoalsSummary goals =
        calculate(profile, SampleDatasetFactory.personaSettings()).getGoalsSummary();

    assertEquals(3, goals.getTotal());
    assertEquals(1, goals.getOnTrack());
    assertEquals(2, goals.getBehind());
    assertEquals(0, goals.getCompleted());
    assertEquals(51700000.0, goals.getTotalTargetInr(), 1e-9);
    assertEquals(16102000.0, goals.getTotalCurrentInr(), 1e-9);
    assertEquals(3, goals.getItems().size());
    // Emergency Reserve Fund: 750000/900000 → 83.3% funded.
    GoalSummaryItem emergency = goals.getItems().get(0);
    assertEquals("Emergency Reserve Fund", emergency.getName());
    assertEquals("EMERGENCY", emergency.getCategory());
    assertEquals(83.3, emergency.getFundedPct());
    // Retirement Corpus compounds on-track at 12% p.a. over 18 years.
    GoalSummaryItem retirement = goals.getItems().get(2);
    assertEquals("ON_TRACK", retirement.getStatus());
    assertEquals(30.0, retirement.getFundedPct());
    assertEquals(0.0, retirement.getRequiredMonthlyContribution());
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

  private static LocalDate now() {
    return LocalDate.now();
  }

  private static GoalEntry goal(
      String name, String category, double target, double current, LocalDate targetDate) {
    return GoalEntry.builder()
        .id("g-" + name)
        .name(name)
        .category(category)
        .targetAmount(target)
        .targetAmountInr(target)
        .currency("INR")
        .currentValue(current)
        .currentValueInr(current)
        .targetDate(targetDate)
        .build();
  }

  private GoalSummaryItem single(FinancialProfileDocument profile) {
    return single(profile, settings(30, 40, 12.0, 6.0));
  }

  private GoalSummaryItem single(
      FinancialProfileDocument profile, UserSettingsDocument settings) {
    GoalsSummary summary = calculate(profile, settings).getGoalsSummary();
    assertNotNull(summary);
    assertEquals(1, summary.getTotal());
    assertEquals(1, summary.getItems().size());
    return summary.getItems().get(0);
  }
}