package com.networth.init;

import com.networth.model.document.AssetEntry;
import com.networth.model.document.ExpenseEntry;
import com.networth.model.document.FinancialProfileDocument;
import com.networth.model.document.GoalEntry;
import com.networth.model.document.IncomeEntry;
import com.networth.model.document.InvestmentEntry;
import com.networth.model.document.LiabilityEntry;
import com.networth.model.document.NewsArticleDocument;
import com.networth.model.document.SnapshotDocument;
import com.networth.model.document.UserSettingsDocument;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Single source of truth for the canonical {@code docs/design.md} §16 "Aarav Mehta" dataset and its
 * sample news. Shared by the local {@code dev} seeder and the public demo-account seeder so the
 * persona, portfolio, snapshot history, and news are defined exactly once.
 */
public final class SampleDatasetFactory {

  /** First name of the §16 persona. */
  public static final String PERSONA_FIRST_NAME = "Aarav";

  /** Last name of the §16 persona. */
  public static final String PERSONA_LAST_NAME = "Mehta";

  private static final int PERSONA_AGE = 34;
  private static final int PERSONA_RETIREMENT_AGE = 52;
  private static final double PERSONA_EXPECTED_RETURN = 12.0;
  private static final double PERSONA_INFLATION = 6.0;
  private static final int SNAPSHOT_MONTHS = 36;

  private SampleDatasetFactory() {}

  /** Builds the §16 persona settings (age 34, retirement 52, 12% return, 6% inflation, INR). */
  public static UserSettingsDocument personaSettings() {
    return UserSettingsDocument.builder()
        .dateOfBirth(LocalDate.now().minusYears(PERSONA_AGE).toString())
        .currencyCode("INR")
        .retirementAge(PERSONA_RETIREMENT_AGE)
        .expectedReturnRate(PERSONA_EXPECTED_RETURN)
        .inflationRate(PERSONA_INFLATION)
        .build();
  }

  /**
   * Builds the §16 financial profile: investments, assets, liabilities, income, expenses.
   */
  public static FinancialProfileDocument buildProfile(String userId) {
    return FinancialProfileDocument.builder()
        .userId(userId)
        .investments(buildInvestments())
        .assets(buildAssets())
        .liabilities(buildLiabilities())
        .incomes(buildIncomes())
        .expenses(buildExpenses())
        .goals(buildGoals())
        .build();
  }

  /**
   * Builds 36 months of monthly snapshots (design.md §11.3 net-worth-over-time chart), ramping
   * linearly to today's §16 values; the latest snapshot exactly matches the computed summary.
   */
  public static List<SnapshotDocument> buildSnapshots(String userId) {
    double startNetWorth = 10500000;
    double endNetWorth = 14860000;
    double startLiabilities = 3800000;
    double endLiabilities = 3380000;
    double startInvestments = 8200000;
    double endInvestments = 11200000;
    double startLiquid = 6000000;
    double endLiquid = 8546000;

    LocalDate today = LocalDate.now();
    List<SnapshotDocument> snapshots = new ArrayList<>();
    for (int i = SNAPSHOT_MONTHS - 1; i >= 0; i--) {
      double t = (double) (SNAPSHOT_MONTHS - 1 - i) / (SNAPSHOT_MONTHS - 1);
      double netWorth = startNetWorth + (endNetWorth - startNetWorth) * t;
      double liabilities = startLiabilities + (endLiabilities - startLiabilities) * t;
      double investments = startInvestments + (endInvestments - startInvestments) * t;
      double liquid = startLiquid + (endLiquid - startLiquid) * t;
      double realEstate = 5800000; // 3BHK apartment value (REAL_ESTATE assets only)
      snapshots.add(
          buildSnapshot(
              userId,
              today.minusMonths(i),
              netWorth,
              liabilities,
              investments,
              liquid,
              realEstate));
    }
    return snapshots;
  }

  /**
   * Builds four analyzed portfolio news articles aligned with the seeded holdings. Holding names
   * match the profile's investment names so {@code NewsService} computes portfolio weights on read.
   */
  public static List<NewsArticleDocument> buildSampleNews(String userId) {
    Instant now = Instant.now();
    Instant expiresAt = now.plus(30, ChronoUnit.DAYS);

    return List.of(
        NewsArticleDocument.builder()
            .userId(userId)
            .source("Zerodha Pulse")
            .title("Reliance Industries beats estimates as retail and telecom arms accelerate")
            .link("https://pulse.zerodha.com/reliance-q3-demo-sample")
            .summary(
                "Reliance reported stronger-than-expected quarterly earnings, led by retail and"
                    + " telecom segment expansion.")
            .publishedAt(now.minus(2, ChronoUnit.HOURS))
            .fetchedAt(now)
            .expiresAt(expiresAt)
            .pinned(true)
            .relevanceScore(95)
            .matchedHoldings(List.of("Reliance Industries"))
            .matchedTopics(List.of("Earnings", "Retail"))
            .analysisStatus("COMPLETED")
            .analysisSummary(
                "Broad-based beat across retail and telecom supports the domestic equity holding.")
            .sentiment("BULLISH")
            .affectedHoldings(
                List.of(
                    affectedHolding(
                        "Reliance Industries",
                        "BUY",
                        "Earnings beat and retail momentum support continued upside.",
                        "12 months")))
            .evidence(List.of("Quarterly revenue above consensus", "Retail segment growth"))
            .caveats("Sample data for demo purposes; not investment advice.")
            .build(),
        NewsArticleDocument.builder()
            .userId(userId)
            .source("Zerodha Pulse")
            .title("IT services face margin pressure as clients defer discretionary spend")
            .link("https://pulse.zerodha.com/it-services-margin-demo-sample")
            .summary("Deferred discretionary spending is squeezing IT services margins.")
            .publishedAt(now.minus(6, ChronoUnit.HOURS))
            .fetchedAt(now)
            .expiresAt(expiresAt)
            .pinned(false)
            .relevanceScore(82)
            .matchedHoldings(List.of("Tata Consultancy Services"))
            .matchedTopics(List.of("IT Services", "Margins"))
            .analysisStatus("COMPLETED")
            .analysisSummary("Near-term margin pressure argues for caution on the IT holding.")
            .sentiment("BEARISH")
            .affectedHoldings(
                List.of(
                    affectedHolding(
                        "Tata Consultancy Services",
                        "SELL",
                        "Deal ramp-downs and pricing pressure weigh on near-term margins.",
                        "6 months")))
            .evidence(List.of("Discretionary spend deferrals", "Pricing pressure commentary"))
            .caveats("Sample data for demo purposes; not investment advice.")
            .build(),
        NewsArticleDocument.builder()
            .userId(userId)
            .source("Zerodha Pulse")
            .title("US tech rally pauses as Fed signals higher-for-longer rates")
            .link("https://pulse.zerodha.com/us-tech-fed-demo-sample")
            .summary("A hawkish Fed tone cooled the US tech rally underpinning Nasdaq 100.")
            .publishedAt(now.minus(1, ChronoUnit.DAYS))
            .fetchedAt(now)
            .expiresAt(expiresAt)
            .pinned(false)
            .relevanceScore(70)
            .matchedHoldings(List.of("Motilal Oswal Nasdaq 100 FoF"))
            .matchedTopics(List.of("US Equities", "Interest Rates"))
            .analysisStatus("COMPLETED")
            .analysisSummary("Rate sensitivity keeps the international FoF range-bound near term.")
            .sentiment("NEUTRAL")
            .affectedHoldings(
                List.of(
                    affectedHolding(
                        "Motilal Oswal Nasdaq 100 FoF",
                        "HOLD",
                        "Long-term US tech exposure remains intact despite rate-driven volatility.",
                        "3 years")))
            .evidence(List.of("Fed dot plot unchanged", "US tech valuations elevated"))
            .caveats("Sample data for demo purposes; not investment advice.")
            .build(),
        NewsArticleDocument.builder()
            .userId(userId)
            .source("NSE Corporate Actions")
            .title("RBI holds repo rate; liquid funds stay attractive for parking surplus cash")
            .link("https://www.nseindia.com/companies-listing/corporate-filings-actions#rbi-repo-hold-demo-sample")
            .summary("An unchanged policy rate keeps liquid funds a steady cash park.")
            .publishedAt(now.minus(3, ChronoUnit.DAYS))
            .fetchedAt(now)
            .expiresAt(expiresAt)
            .pinned(false)
            .relevanceScore(64)
            .matchedHoldings(List.of("ICICI Prudential Liquid Fund"))
            .matchedTopics(List.of("RBI Policy", "Liquid Funds"))
            .analysisStatus("COMPLETED")
            .analysisSummary("Stable rates support the liquidity role of the liquid fund holding.")
            .sentiment("BULLISH")
            .affectedHoldings(
                List.of(
                    affectedHolding(
                        "ICICI Prudential Liquid Fund",
                        "HOLD",
                        "Steady yields and high liquidity make it a reliable cash buffer.",
                        "3 months")))
            .evidence(List.of("Repo rate held", "Liquidity surplus"))
            .caveats("Sample data for demo purposes; not investment advice.")
            .build());
  }

  // ─── Financial profile (design.md §16) ───────────────────────────────────

  /**
   * Investment portfolio: current ₹1,12,00,000 (DOMESTIC ₹87,80,000 + INTERNATIONAL ₹24,20,000),
   * invested ₹84,20,000, liquid (LIQUID-tagged) ₹85,46,000.
   */
  private static List<InvestmentEntry> buildInvestments() {
    List<InvestmentEntry> list = new ArrayList<>();
    // Liquid holdings (LIQUID + DOMESTIC) — total ₹85,46,000.
    list.add(investment("HDFC Bank Savings Account", "CASH_EQUIVALENT", 450000, 450000));
    list.add(investment("SBI Fixed Deposit — 5 Year", "FIXED_DEPOSITS", 1200000, 1020000));
    list.add(investment("HDFC Bank Fixed Deposit", "FIXED_DEPOSITS", 800000, 660000));
    list.add(investment("ICICI Prudential Liquid Fund", "MUTUAL_FUND", 1800000, 1420000));
    list.add(investment("Aditya Birla SL Liquid Fund", "MUTUAL_FUND", 996000, 800000));
    list.add(investment("Kotak Equity Arbitrage Fund", "MUTUAL_FUND", 1500000, 1240000));
    list.add(investment("Nippon India Liquid Fund", "MUTUAL_FUND", 1800000, 1410000));
    // International (locked) — total ₹24,20,000. FoFs/feeders are mutual funds, not direct equity.
    list.add(
        investment(
            "Motilal Oswal Nasdaq 100 FoF", "MUTUAL_FUND", 1200000, 640000, "INTERNATIONAL"));
    list.add(
        investment("Navi US Total Market FoF", "MUTUAL_FUND", 740000, 420000, "INTERNATIONAL"));
    list.add(
        investment(
            "Franklin US Opportunities Feeder", "MUTUAL_FUND", 480000, 290000, "INTERNATIONAL"));
    // Domestic (locked) — total ₹2,34,000.
    list.add(investment("Reliance Industries", "EQUITY", 124000, 40000, "DOMESTIC"));
    list.add(investment("Tata Consultancy Services", "EQUITY", 110000, 30000, "DOMESTIC"));
    return list;
  }

  private static InvestmentEntry investment(
      String name, String type, double current, double invested) {
    return investment(name, type, current, invested, "LIQUID", "DOMESTIC");
  }

  private static InvestmentEntry investment(
      String name, String type, double current, double invested, String... categories) {
    Instant now = Instant.now();
    return InvestmentEntry.builder()
        .id(UUID.randomUUID().toString())
        .name(name)
        .investmentType(type)
        .investedValue(invested)
        .investedValueINR(invested)
        .currentValue(current)
        .currentValueINR(current)
        .currency("INR")
        .source("MANUAL")
        .transactionsLinked(false)
        .categories(new ArrayList<>(List.of(categories)))
        .createdAt(now)
        .updatedAt(now)
        .build();
  }

  /**
   * Savings goals (Issue #34): three realistic INR goals for the §16 persona with future target
   * dates computed relative to today. The retirement goal is on-track at the persona's 12% expected
   * return; the near-term goals are mid-progress.
   */
  private static List<GoalEntry> buildGoals() {
    Instant now = Instant.now();
    return List.of(
        goal(
            "Emergency Reserve Fund",
            "EMERGENCY",
            900000,
            750000,
            LocalDate.now().plusMonths(9),
            "6-9 months of runway parked in liquid instruments.",
            now),
        goal(
            "New Car Downpayment",
            "CAR",
            800000,
            352000,
            LocalDate.now().plusMonths(24),
            "20% downpayment for the next car purchase.",
            now),
        goal(
            "Retirement Corpus",
            "RETIREMENT",
            50000000,
            15000000,
            LocalDate.now().plusYears(18),
            "Long-horizon retirement nest egg.",
            now));
  }

  private static GoalEntry goal(
      String name,
      String category,
      double target,
      double current,
      LocalDate targetDate,
      String notes,
      Instant now) {
    return GoalEntry.builder()
        .id(UUID.randomUUID().toString())
        .name(name)
        .category(category)
        .targetAmount(target)
        .targetAmountInr(target)
        .currency("INR")
        .currentValue(current)
        .currentValueInr(current)
        .targetDate(targetDate)
        .notes(notes)
        .createdAt(now)
        .updatedAt(now)
        .build();
  }

  /** Physical assets: apartment ₹58,00,000 · car ₹11,20,000 · gold ₹1,20,000 = ₹70,40,000. */
  private static List<AssetEntry> buildAssets() {
    Instant now = Instant.now();
    return List.of(
        asset("3BHK Apartment — Whitefield", "REAL_ESTATE", 4200000, 5800000, now),
        asset("Hyundai Creta Asta", "VEHICLE", 1450000, 1120000, now),
        asset("Gold jewellery", "GOLD", 80000, 120000, now));
  }

  private static AssetEntry asset(
      String name, String type, double acquisitionCost, double currentValue, Instant now) {
    double pct =
        acquisitionCost > 0 ? ((currentValue - acquisitionCost) / acquisitionCost) * 100 : 0;
    return AssetEntry.builder()
        .id(UUID.randomUUID().toString())
        .name(name)
        .type(type)
        .acquisitionCost(acquisitionCost)
        .currentValue(currentValue)
        .currentValueINR(currentValue)
        .currency("INR")
        .percentChange(Math.round(pct * 100.0) / 100.0)
        .createdAt(now)
        .updatedAt(now)
        .build();
  }

  /** Liabilities: home loan ₹31,20,000 + car loan ₹2,60,000; EMI ₹28,000 + ₹4,000 = ₹32,000. */
  private static List<LiabilityEntry> buildLiabilities() {
    Instant now = Instant.now();
    return List.of(
        LiabilityEntry.builder()
            .id(UUID.randomUUID().toString())
            .name("HDFC Home Loan")
            .type("HOME_LOAN")
            .outstandingAmount(3120000.0)
            .emi(28000.0)
            .roi(8.5)
            .loanType("REGULAR")
            .currency("INR")
            .firstEmiDate(LocalDate.now().minusYears(4).withDayOfMonth(1))
            .tenureYears(20)
            .remainingEmis(192)
            .createdAt(now)
            .updatedAt(now)
            .build(),
        LiabilityEntry.builder()
            .id(UUID.randomUUID().toString())
            .name("Hyundai Creta Car Loan")
            .type("CAR_LOAN")
            .outstandingAmount(260000.0)
            .emi(4000.0)
            .roi(9.2)
            .loanType("REGULAR")
            .currency("INR")
            .firstEmiDate(LocalDate.now().minusMonths(28).withDayOfMonth(1))
            .tenureYears(5)
            .remainingEmis(32)
            .createdAt(now)
            .updatedAt(now)
            .build());
  }

  /** Income: salary ₹2,60,000 + rent ₹38,000 + dividends ₹12,000 = ₹3,10,000 / month. */
  private static List<IncomeEntry> buildIncomes() {
    Instant now = Instant.now();
    return List.of(
        income("Salary — Infotech Pvt Ltd", "SALARY", 260000, now),
        income("Rental income — 2BHK HSR Layout", "RENTAL", 38000, now),
        income("Dividends & interest", "OTHER", 12000, now));
  }

  private static IncomeEntry income(String source, String type, double amount, Instant now) {
    return IncomeEntry.builder()
        .id(UUID.randomUUID().toString())
        .source(type)
        .amount(amount)
        .amountInr(amount)
        .currency("INR")
        .frequency("MONTHLY")
        .createdAt(now)
        .updatedAt(now)
        .build();
  }

  /**
   * Expenses per month: NEED ₹1,17,800 (38%) · WANT ₹49,700 (16%) · SAVINGS ₹1,42,500 (46%).
   *
   * <p>WANT rows are excluded from the emergency runway ({@code includeInRunway=false}). Adding
   * the ₹32,000 monthly loan EMIs gives ₹1,49,800 of monthly runway spend, so the emergency
   * target is 6 × ₹1,49,800 = ₹8,98,800 and the sample runway divisor is {@code liquid / 149800}.
   * NEED rows totalling ₹67,500 are excluded from FIRE ({@code includeInFIRE=false}) so FIRE =
   * 25 × 12 × ₹1,00,000 = ₹3,00,00,000.
   */
  private static List<ExpenseEntry> buildExpenses() {
    List<ExpenseEntry> list = new ArrayList<>();
    // NEED — in runway and in FIRE (₹50,300).
    list.add(expense("Groceries & household", "NEED", 28000, true, true));
    list.add(expense("Utilities & bills", "NEED", 12300, true, true));
    list.add(expense("Fuel & commute", "NEED", 10000, true, true));
    // NEED — in runway but excluded from FIRE (₹67,500).
    list.add(expense("School fees", "NEED", 22000, true, false));
    list.add(expense("Insurance premiums", "NEED", 18000, true, false));
    list.add(expense("Staff & home maintenance", "NEED", 11300, true, false));
    list.add(expense("Medical contingency", "NEED", 8000, true, false));
    list.add(expense("Society & misc upkeep", "NEED", 8200, true, false));
    // WANT — excluded from runway, included in FIRE (₹49,700).
    list.add(expense("Dining & entertainment", "WANT", 18000, false, true));
    list.add(expense("Travel & vacation fund", "WANT", 15000, false, true));
    list.add(expense("Subscriptions & gadgets", "WANT", 9700, false, true));
    list.add(expense("Shopping", "WANT", 7000, false, true));
    // SAVINGS — monthly investment commitments (₹1,42,500).
    list.add(expense("Equity MF SIPs", "SAVINGS", 60000, false, false));
    list.add(expense("Debt fund SIP", "SAVINGS", 25000, false, false));
    list.add(expense("PPF contribution", "SAVINGS", 20000, false, false));
    list.add(expense("NPS contribution", "SAVINGS", 15000, false, false));
    list.add(expense("Direct equity lumpsum", "SAVINGS", 22500, false, false));
    return list;
  }

  private static ExpenseEntry expense(
      String name, String category, double amount, boolean inRunway, boolean inFire) {
    return ExpenseEntry.builder()
        .id(UUID.randomUUID().toString())
        .name(name)
        .category(category)
        .amount(amount)
        .monthlyAmountINR(amount)
        .annualAmountINR(amount * 12.0)
        .currency("INR")
        .frequency("MONTHLY")
        .isProjected(false)
        .includeInRunway(inRunway)
        .includeInFIRE(inFire)
        .build();
  }

  private static SnapshotDocument buildSnapshot(
      String userId,
      LocalDate date,
      double netWorth,
      double liabilities,
      double investments,
      double liquid,
      double realEstate) {
    double totalAssets = netWorth + liabilities;
    return SnapshotDocument.builder()
        .userId(userId)
        .snapshotDate(date)
        .totalAssets(totalAssets)
        .totalLiabilities(liabilities)
        .netWorth(netWorth)
        .liquidAssets(liquid)
        .totalInvestments(investments)
        .totalRealEstate(realEstate)
        .savingsRate(35.6)
        .liabilitiesBreakdown(
            Map.of(
                "homeLoans", liabilities - 260000,
                "personalLoans", 0.0,
                "otherDebts", 260000.0))
        .fireAmount(30000000)
        .fireDiff(Math.max(0, 30000000 - netWorth))
        .runwayMonths(liquid / 149800)
        .build();
  }

  private static NewsArticleDocument.AffectedHolding affectedHolding(
      String holding, String stance, String hypothesis, String horizon) {
    return NewsArticleDocument.AffectedHolding.builder()
        .holding(holding)
        .stance(stance)
        .hypothesis(hypothesis)
        .horizon(horizon)
        .build();
  }
}
