package com.networth.mcp.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.mongodb.client.FindIterable;
import com.mongodb.client.MongoCollection;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.MongoTemplate;

class PortfolioReadServiceGoalsTest {

  private static final String OWNER = "owner-1";

  private final MongoTemplate mongoTemplate = mock(MongoTemplate.class);

  private void mockProfile(Document profile) {
    mockProfile(OWNER, profile);
  }

  private void mockProfile(String ownerId, Document profile) {
    MongoCollection<Document> collection = mock(MongoCollection.class);
    @SuppressWarnings("unchecked")
    FindIterable<Document> iterable = mock(FindIterable.class);
    when(mongoTemplate.getCollection("financial_profiles")).thenReturn(collection);
    when(collection.find(new Document("userId", ownerId))).thenReturn(iterable);
    when(iterable.first()).thenReturn(profile);
  }

  /**
   * A profile carrying only the given goals with auto-assign disabled, so derived metrics fall back
   * to the tracked current value exactly as the non-allocation tests expect (Issue #37).
   */
  private void mockGoalsOnlyProfile(List<?> goals) {
    mockProfile(
        new Document("userId", OWNER).append("autoAssignGoals", false).append("goals", goals));
  }

  private void mockUser(Double expectedReturnRate) {
    Document user = new Document();
    if (expectedReturnRate != null) {
      user.put("settings", new Document("expectedReturnRate", expectedReturnRate));
    }
    when(mongoTemplate.findById(OWNER, Document.class, "users")).thenReturn(user);
  }

  @Test
  void computesDerivedMetricsForEachGoal() {
    LocalDate today = LocalDate.now();
    Document goal1 =
        goal(
            "g1",
            "Emergency Reserve",
            "EMERGENCY",
            900000.0,
            750000.0,
            today.plusMonths(9).toString());
    mockGoalsOnlyProfile(List.of(goal1));
    mockUser(12.0);

    Map<String, Object> result = new PortfolioReadService(mongoTemplate).goals(OWNER);

    assertEquals(1, result.get("returned"));
    List<?> goals = (List<?>) result.get("goals");
    assertEquals(1, goals.size());
    Map<?, ?> item = (Map<?, ?>) goals.get(0);
    assertEquals("g1", item.get("id"));
    assertEquals("Emergency Reserve", item.get("name"));
    assertEquals("EMERGENCY", item.get("category"));
    assertEquals(900000.0, item.get("targetAmount"));
    assertEquals(750000.0, item.get("currentValue"));
    // 750000 / 900000 * 100, one decimal place.
    assertEquals(83.3, item.get("fundedPct"));
    assertEquals(9, item.get("monthsRemaining"));
    assertEquals("BEHIND", item.get("status"));
    // Contribution is non-null (date in the future) and positive.
    assertNotNull(item.get("requiredMonthlyContribution"));
    assertEquals(YearMonth.from(today).plusMonths(19).toString(), item.get("projectedCompletion"));
  }

  @Test
  void returnsOnTrackStatusWhenCompoundingReachesTarget() {
    LocalDate today = LocalDate.now();
    Document goal =
        goal(
            "g2",
            "Retirement Corpus",
            "RETIREMENT",
            50000000.0,
            15000000.0,
            today.plusYears(18).toString());
    mockGoalsOnlyProfile(List.of(goal));
    mockUser(12.0);

    Map<String, Object> result = new PortfolioReadService(mongoTemplate).goals(OWNER);

    List<?> goals = (List<?>) result.get("goals");
    Map<?, ?> item = (Map<?, ?>) goals.get(0);
    assertEquals("ON_TRACK", item.get("status"));
    // Compounding already covers the gap, so no monthly contribution is required.
    assertEquals(0.0, item.get("requiredMonthlyContribution"));
    assertEquals(30.0, item.get("fundedPct"));
    assertEquals(216, item.get("monthsRemaining"));
  }

  @Test
  void returnsEmptyListWhenNoGoals() {
    mockGoalsOnlyProfile(List.of());
    mockUser(12.0);

    Map<String, Object> result = new PortfolioReadService(mongoTemplate).goals(OWNER);

    assertEquals(0, result.get("returned"));
    assertEquals(List.of(), result.get("goals"));
  }

  @Test
  void scopesReadToOwner() {
    mockGoalsOnlyProfile(List.of());
    mockUser(12.0);

    new PortfolioReadService(mongoTemplate).goals(OWNER);

    verify(mongoTemplate.getCollection("financial_profiles"))
        .find(new Document("userId", OWNER));
  }

  @Test
  void defaultsExpectedReturnToTwelvePercentWhenUserMissing() {
    mockProfile(new Document("userId", OWNER));
    mockUser(null);

    Map<String, Object> result = new PortfolioReadService(mongoTemplate).goals(OWNER);

    assertEquals(0, result.get("returned"));
    assertEquals(List.of(), result.get("goals"));
  }

  @Test
  void marksGoalBehindWhenTargetDatePassed() {
    LocalDate today = LocalDate.now();
    Document goal =
        goal(
            "g3",
            "Lapsed Goal",
            "CUSTOM",
            100000.0,
            50000.0,
            today.minusMonths(2).toString());
    mockGoalsOnlyProfile(List.of(goal));
    mockUser(12.0);

    Map<String, Object> result = new PortfolioReadService(mongoTemplate).goals(OWNER);

    List<?> goals = (List<?>) result.get("goals");
    Map<?, ?> item = (Map<?, ?>) goals.get(0);
    assertEquals("BEHIND", item.get("status"));
    assertEquals(0, item.get("monthsRemaining"));
    assertNull(item.get("requiredMonthlyContribution"));
    // Completion is still projected from the corpus alone, ignoring the passed target date.
    assertNotNull(item.get("projectedCompletion"));
  }

  @Test
  void marksGoalCompletedWhenFullyFunded() {
    LocalDate today = LocalDate.now();
    Document goal =
        goal(
            "g4",
            "Fully Funded",
            "CAR",
            500000.0,
            500000.0,
            today.plusYears(2).toString());
    mockGoalsOnlyProfile(List.of(goal));
    mockUser(12.0);

    Map<String, Object> result = new PortfolioReadService(mongoTemplate).goals(OWNER);

    List<?> goals = (List<?>) result.get("goals");
    Map<?, ?> item = (Map<?, ?>) goals.get(0);
    assertEquals("COMPLETED", item.get("status"));
    assertEquals(100.0, item.get("fundedPct"));
    assertEquals(0.0, item.get("requiredMonthlyContribution"));
    assertEquals(YearMonth.from(today).toString(), item.get("projectedCompletion"));
  }

  /** A zero expected return forces a linear contribution and cannot project a finish date. */
  @Test
  void zeroExpectedReturnUsesLinearContributionAndNoProjection() {
    LocalDate today = LocalDate.now();
    Document goal =
        goal("g5", "Linear Goal", "CUSTOM", 120000.0, 0.0, today.plusMonths(12).toString());
    mockGoalsOnlyProfile(List.of(goal));
    mockUser(0.0);

    Map<String, Object> result = new PortfolioReadService(mongoTemplate).goals(OWNER);

    List<?> goals = (List<?>) result.get("goals");
    Map<?, ?> item = (Map<?, ?>) goals.get(0);
    assertEquals("BEHIND", item.get("status"));
    assertEquals(10000.0, item.get("requiredMonthlyContribution")); // 120000 / 12 linear
    assertNull(item.get("projectedCompletion"));
  }

  /** An unfunded goal (zero corpus) reports a positive contribution but no completion date. */
  @Test
  void zeroCurrentValueYieldsPositiveContributionAndNoProjection() {
    LocalDate today = LocalDate.now();
    Document goal =
        goal("g6", "Fresh Goal", "CUSTOM", 200000.0, 0.0, today.plusMonths(24).toString());
    mockGoalsOnlyProfile(List.of(goal));
    mockUser(12.0);

    Map<String, Object> result = new PortfolioReadService(mongoTemplate).goals(OWNER);

    List<?> goals = (List<?>) result.get("goals");
    Map<?, ?> item = (Map<?, ?>) goals.get(0);
    assertEquals(0.0, item.get("fundedPct"));
    assertEquals("BEHIND", item.get("status"));
    assertNotNull(item.get("requiredMonthlyContribution"));
    assertNull(item.get("projectedCompletion")); // zero corpus cannot compound
  }

  /** More than MAX_LIMIT goals are truncated to MAX_LIMIT results. */
  @Test
  void truncatesResultsToMaxLimit() {
    LocalDate targetDate = LocalDate.now().plusMonths(12);
    List<Document> manyGoals = new ArrayList<>();
    for (int i = 0; i < 120; i++) {
      manyGoals.add(goal("g-" + i, "Goal " + i, "CUSTOM", 100000.0, 0.0, targetDate.toString()));
    }
    mockGoalsOnlyProfile(manyGoals);
    mockUser(12.0);

    Map<String, Object> result = new PortfolioReadService(mongoTemplate).goals(OWNER);

    assertEquals(100, result.get("returned"));
    assertEquals(100, ((List<?>) result.get("goals")).size());
  }

  /** An ObjectId-shaped owner id is resolved through findById, never a string _id mismatch. */
  @Test
  void objectIdShapedOwnerResolvesUserViaFindById() {
    String ownerId = "64a1b2c3d4e5f60718293a4b"; // 24 hex chars, like a Mongo ObjectId
    LocalDate today = LocalDate.now();
    Document goal =
        goal("g7", "Renovation", "HOME", 200000.0, 0.0, today.plusMonths(12).toString());
    mockProfile(ownerId, new Document("userId", ownerId).append("goals", List.of(goal)));
    when(mongoTemplate.findById(ownerId, Document.class, "users"))
        .thenReturn(new Document("settings", new Document("expectedReturnRate", 12.0)));

    Map<String, Object> result = new PortfolioReadService(mongoTemplate).goals(ownerId);

    List<?> goals = (List<?>) result.get("goals");
    Map<?, ?> item = (Map<?, ?>) goals.get(0);
    assertEquals("g7", item.get("id"));
    verify(mongoTemplate).findById(ownerId, Document.class, "users");
  }

  /** Foreign-currency goals derive monthly contribution on INR amounts, not raw FX values. */
  @Test
  void foreignCurrencyGoalUsesInrForDerivedMetrics() {
    LocalDate today = LocalDate.now();
    Document goal =
        new Document("id", "g8")
            .append("name", "US Savings")
            .append("category", "CUSTOM")
            .append("targetAmount", 2000.0)
            .append("currentValue", 1000.0)
            .append("currency", "USD")
            .append("targetAmountInr", 170000.0)
            .append("currentValueInr", 85000.0)
            .append("targetDate", today.plusMonths(36).toString());
    mockGoalsOnlyProfile(List.of(goal));
    mockUser(12.0);

    Map<String, Object> result = new PortfolioReadService(mongoTemplate).goals(OWNER);

    List<?> goals = (List<?>) result.get("goals");
    Map<?, ?> item = (Map<?, ?>) goals.get(0);
    assertEquals("g8", item.get("id"));
    assertEquals(50.0, item.get("fundedPct"));
    assertEquals("BEHIND", item.get("status"));
    // Derived on INR: 36 months at 1% → ₹1123 (raw USD ≈ 13).
    assertEquals(1123.0, item.get("requiredMonthlyContribution"));
  }

  /**
   * Spring Data MongoDB persists GoalEntry.id inside embedded goals[] subdocuments as BSON _id
   * (with no "id" field) and LocalDate targetDate as a BSON ISODate (java.util.Date at
   * start-of-day in the system zone). The reader must map both persisted shapes back into the API
   * model: a real id, an ISO YYYY-MM-DD targetDate, and accurate derived metrics.
   */
  @Test
  void readsSpringDataPersistedBsonShapeWithUnderscoreIdAndIsoDate() {
    LocalDate today = LocalDate.now();
    LocalDate targetDate = today.plusYears(18);
    Date storedTargetDate =
        Date.from(targetDate.atStartOfDay(ZoneId.systemDefault()).toInstant());
    Document goal =
        new Document("_id", "adc89524-95d1-4890-bc9c-5d90fe8d175c")
            .append("name", "Retirement Corpus")
            .append("category", "RETIREMENT")
            .append("targetAmount", 50000000.0)
            .append("currentValue", 15000000.0)
            .append("currency", "INR")
            .append("targetAmountInr", 50000000.0)
            .append("currentValueInr", 15000000.0)
            .append("targetDate", storedTargetDate);
    mockGoalsOnlyProfile(List.of(goal));
    mockUser(12.0);

    Map<String, Object> result = new PortfolioReadService(mongoTemplate).goals(OWNER);

    List<?> goals = (List<?>) result.get("goals");
    Map<?, ?> item = (Map<?, ?>) goals.get(0);
    assertEquals("adc89524-95d1-4890-bc9c-5d90fe8d175c", item.get("id"));
    assertEquals(targetDate.toString(), item.get("targetDate")); // ISO YYYY-MM-DD, not "unknown"
    assertEquals(216, item.get("monthsRemaining"));
    assertEquals("ON_TRACK", item.get("status")); // adequately funded future goal
    assertEquals(0.0, item.get("requiredMonthlyContribution")); // compounding already covers gap
    assertEquals(30.0, item.get("fundedPct"));
    assertEquals(YearMonth.from(today).plusMonths(121).toString(), item.get("projectedCompletion"));
  }

  /** A BSON ObjectId _id (no "id" field) is safely stringified into the goal id. */
  @Test
  void readsObjectIdShapedUnderscoreIdAsStringId() {
    LocalDate today = LocalDate.now();
    ObjectId objectId = new ObjectId();
    Document goal =
        new Document("_id", objectId)
            .append("name", "Trip Fund")
            .append("category", "CUSTOM")
            .append("targetAmount", 200000.0)
            .append("currentValue", 50000.0)
            .append("currency", "INR")
            .append("targetAmountInr", 200000.0)
            .append("currentValueInr", 50000.0)
            .append(
                "targetDate",
                Date.from(
                    today.plusMonths(12).atStartOfDay(ZoneId.systemDefault()).toInstant()));
    mockGoalsOnlyProfile(List.of(goal));
    mockUser(12.0);

    Map<String, Object> result = new PortfolioReadService(mongoTemplate).goals(OWNER);

    List<?> goals = (List<?>) result.get("goals");
    Map<?, ?> item = (Map<?, ?>) goals.get(0);
    assertEquals(objectId.toHexString(), item.get("id"));
    assertEquals(today.plusMonths(12), LocalDate.parse((String) item.get("targetDate")));
    assertNotNull(item.get("requiredMonthlyContribution"));
  }

  /**
   * Manual links (INVESTMENT + ASSET) are honored first and never crowd out the tracked fallback:
   * with auto-assign off the goal reports MANUAL_LINKS, the effective corpus is the allocated INR
   * sum, and only the residual investment pool stays unallocated.
   */
  @Test
  void manualAllocationsAttributeInvestmentAndAssetCorpus() {
    LocalDate today = LocalDate.now();
    Document homeGoal =
        goal("g-home", "Home", "HOME", 100000.0, 10000.0, today.plusMonths(24).toString())
            .append(
                "allocations",
                List.of(
                    new Document("assetType", "INVESTMENT")
                        .append("assetId", "inv-liquid")
                        .append("allocationPct", 40.0),
                    new Document("assetType", "ASSET")
                        .append("assetId", "ast-gold")
                        .append("allocationPct", 30.0)));
    Document profile =
        new Document("userId", OWNER)
            .append("autoAssignGoals", false)
            .append(
                "investments",
                List.of(
                    investment("inv-liquid", "Liquid Fund", "MUTUAL_FUND", 200000.0),
                    investment("inv-fd", "Fixed Deposit", "FIXED_DEPOSITS", 50000.0)))
            .append("assets", List.of(asset("ast-gold", "Gold", 100000.0)))
            .append("goals", List.of(homeGoal));
    mockProfile(profile);
    mockUser(12.0);

    Map<String, Object> result = new PortfolioReadService(mongoTemplate).goals(OWNER);

    assertEquals(Boolean.FALSE, result.get("autoAssignGoals"));
    // 200000 - 80000 (liquid) + 50000 untouched (FD) = 170000.
    assertEquals(170000.0, result.get("unallocatedInvestmentsInr"));
    Map<?, ?> item = (Map<?, ?>) ((List<?>) result.get("goals")).get(0);
    assertEquals("MANUAL_LINKS", item.get("fundingMode"));
    assertEquals(110000.0, item.get("manualAllocatedInr"));
    assertEquals(0.0, item.get("autoAllocatedInr"));
    assertEquals(110000.0, item.get("effectiveCurrentInr"));
    assertEquals(100.0, item.get("fundedPct")); // over target clamps
    List<?> allocs = (List<?>) item.get("allocations");
    assertEquals(2, allocs.size());
    Map<?, ?> investmentLink = (Map<?, ?>) allocs.get(0);
    assertEquals("INVESTMENT", investmentLink.get("assetType"));
    assertEquals("inv-liquid", investmentLink.get("assetId"));
    assertEquals("Liquid Fund", investmentLink.get("name"));
    assertEquals("MANUAL", investmentLink.get("allocationMode"));
    assertEquals(40.0, investmentLink.get("allocationPct"));
    assertEquals(80000.0, investmentLink.get("allocatedAmountInr"));
    assertEquals(200000.0, investmentLink.get("assetCurrentValueInr"));
    Map<?, ?> assetLink = (Map<?, ?>) allocs.get(1);
    assertEquals("ASSET", assetLink.get("assetType"));
    assertEquals("ast-gold", assetLink.get("assetId"));
    assertEquals(30.0, assetLink.get("allocationPct"));
    assertEquals(30000.0, assetLink.get("allocatedAmountInr"));
  }

  /** Auto-assign draws the most liquid tiers first (T1 cash-equivalent before T3 fund). */
  @Test
  void autoAssignDrawsLiquidTierBeforeMutualFund() {
    LocalDate today = LocalDate.now();
    Document goal =
        goal("g-auto", "Emergency", "EMERGENCY", 150000.0, 0.0, today.plusMonths(12).toString());
    Document profile =
        new Document("userId", OWNER)
            .append(
                "investments",
                List.of(
                    investment("inv-mf", "Equity Mutual Fund", "MUTUAL_FUND", 100000.0),
                    investment("inv-cash", "Cash Sweep", "CASH_EQUIVALENT", 100000.0)))
            .append("goals", List.of(goal));
    mockProfile(profile);
    mockUser(12.0);

    Map<String, Object> result = new PortfolioReadService(mongoTemplate).goals(OWNER);

    assertEquals(Boolean.TRUE, result.get("autoAssignGoals")); // absent → legacy default true
    assertEquals(50000.0, result.get("unallocatedInvestmentsInr")); // 200000 pool, 150000 needed
    Map<?, ?> item = (Map<?, ?>) ((List<?>) result.get("goals")).get(0);
    assertEquals("AUTO_ASSIGNED", item.get("fundingMode"));
    assertEquals(0.0, item.get("manualAllocatedInr"));
    assertEquals(150000.0, item.get("autoAllocatedInr"));
    assertEquals(150000.0, item.get("effectiveCurrentInr"));
    assertEquals(100.0, item.get("fundedPct"));
    assertEquals("COMPLETED", item.get("status"));
    List<?> allocs = (List<?>) item.get("allocations");
    assertEquals(2, allocs.size());
    Map<?, ?> cash = (Map<?, ?>) allocs.get(0);
    assertEquals("inv-cash", cash.get("assetId"));
    assertEquals("AUTO", cash.get("allocationMode"));
    assertEquals(100.0, cash.get("allocationPct"));
    assertEquals(100000.0, cash.get("allocatedAmountInr"));
    Map<?, ?> fund = (Map<?, ?>) allocs.get(1);
    assertEquals("inv-mf", fund.get("assetId"));
    assertEquals(50.0, fund.get("allocationPct"));
    assertEquals(50000.0, fund.get("allocatedAmountInr"));
  }

  /** When the pool is short, the nearest-maturity goal is funded before the farther one. */
  @Test
  void autoAssignFundsNearestTargetDateFirst() {
    LocalDate today = LocalDate.now();
    Document near =
        goal("g-near", "Near", "CUSTOM", 100000.0, 0.0, today.plusMonths(12).toString());
    Document far = goal("g-far", "Far", "CUSTOM", 100000.0, 0.0, today.plusMonths(36).toString());
    Document profile =
        new Document("userId", OWNER)
            .append("investments", List.of(investment("inv-fd", "FD", "FIXED_DEPOSITS", 150000.0)))
            .append("goals", List.of(far, near)); // persisted out of priority order on purpose
    mockProfile(profile);
    mockUser(12.0);

    Map<String, Object> result = new PortfolioReadService(mongoTemplate).goals(OWNER);

    Map<?, ?> nearItem = goalItem(result, "g-near");
    assertEquals(100000.0, nearItem.get("autoAllocatedInr"));
    assertEquals(100.0, nearItem.get("fundedPct"));
    assertEquals("COMPLETED", nearItem.get("status"));
    Map<?, ?> farItem = goalItem(result, "g-far");
    assertEquals(50000.0, farItem.get("autoAllocatedInr"));
    assertEquals(50.0, farItem.get("fundedPct"));
    assertEquals(0.0, result.get("unallocatedInvestmentsInr"));
  }

  /**
   * Manual links reduce the auto-assigned need, and the waterfall spills across multiple pools: the
   * residual of a manually-partly-linked investment is still available to auto-assign → MIXED.
   */
  @Test
  void manualLinksCombineWithAutoWaterfallIntoMixedFunding() {
    LocalDate today = LocalDate.now();
    Document goal =
        goal("g-mixed", "Education", "CUSTOM", 300000.0, 0.0, today.plusMonths(24).toString())
            .append(
                "allocations",
                List.of(
                    new Document("assetType", "INVESTMENT")
                        .append("assetId", "inv-fund")
                        .append("allocationPct", 50.0)));
    Document profile =
        new Document("userId", OWNER)
            .append(
                "investments",
                List.of(
                    investment("inv-fund", "Balanced Fund", "MUTUAL_FUND", 100000.0),
                    investment("inv-cash", "Cash", "CASH_EQUIVALENT", 200000.0)))
            .append("goals", List.of(goal));
    mockProfile(profile);
    mockUser(12.0);

    Map<String, Object> result = new PortfolioReadService(mongoTemplate).goals(OWNER);

    Map<?, ?> item = (Map<?, ?>) ((List<?>) result.get("goals")).get(0);
    assertEquals("MIXED", item.get("fundingMode"));
    assertEquals(50000.0, item.get("manualAllocatedInr"));
    // need 300000 − 50000 = 250000: cash 200000 + residual fund 50000.
    assertEquals(250000.0, item.get("autoAllocatedInr"));
    assertEquals(300000.0, item.get("effectiveCurrentInr"));
    assertEquals("COMPLETED", item.get("status"));
    assertEquals(0.0, result.get("unallocatedInvestmentsInr"));
    List<?> allocs = (List<?>) item.get("allocations");
    assertEquals(3, allocs.size());
    assertEquals("MANUAL", ((Map<?, ?>) allocs.get(0)).get("allocationMode"));
    assertEquals("inv-cash", ((Map<?, ?>) allocs.get(1)).get("assetId")); // T1 first
    assertEquals(200000.0, ((Map<?, ?>) allocs.get(1)).get("allocatedAmountInr"));
    assertEquals("inv-fund", ((Map<?, ?>) allocs.get(2)).get("assetId")); // residual slice
    assertEquals(50000.0, ((Map<?, ?>) allocs.get(2)).get("allocatedAmountInr"));
  }

  /** A manual link whose asset was deleted is skipped silently and never counts as attributed. */
  @Test
  void skipsManualAllocationWhoseTargetWasDeleted() {
    LocalDate today = LocalDate.now();
    Document goal =
        goal("g-dangling", "Trip", "CUSTOM", 100000.0, 0.0, today.plusMonths(12).toString())
            .append(
                "allocations",
                List.of(
                    new Document("assetType", "INVESTMENT")
                        .append("assetId", "inv-gone")
                        .append("allocationPct", 100.0)));
    Document profile =
        new Document("userId", OWNER)
            .append("autoAssignGoals", false)
            .append(
                "investments",
                List.of(investment("inv-other", "Other", "MUTUAL_FUND", 50000.0)))
            .append("goals", List.of(goal));
    mockProfile(profile);
    mockUser(12.0);

    Map<String, Object> result = new PortfolioReadService(mongoTemplate).goals(OWNER);

    assertEquals(50000.0, result.get("unallocatedInvestmentsInr"));
    Map<?, ?> item = (Map<?, ?>) ((List<?>) result.get("goals")).get(0);
    assertEquals("MANUAL_FALLBACK", item.get("fundingMode"));
    assertEquals(0.0, item.get("effectiveCurrentInr"));
    assertEquals(List.of(), item.get("allocations"));
  }

  /** BSON _id + ISODate persisted shapes still resolve manual allocations (parity with backend). */
  @Test
  void resolvesManualAllocationAgainstBsonUnderscoreIdInvestment() {
    ObjectId investmentId = new ObjectId();
    LocalDate today = LocalDate.now();
    Date targetDate =
        Date.from(today.plusMonths(12).atStartOfDay(ZoneId.systemDefault()).toInstant());
    Date createdAt =
        Date.from(today.minusYears(1).atStartOfDay(ZoneId.systemDefault()).toInstant());
    Document goal =
        new Document("_id", "g-bson")
            .append("name", "Stocks Goal")
            .append("category", "CUSTOM")
            .append("targetAmount", 100000.0)
            .append("currentValue", 0.0)
            .append("currency", "INR")
            .append("targetAmountInr", 100000.0)
            .append("currentValueInr", 0.0)
            .append("targetDate", targetDate)
            .append("createdAt", createdAt)
            .append(
                "allocations",
                List.of(
                    new Document("assetType", "INVESTMENT")
                        .append("assetId", investmentId.toHexString())
                        .append("allocationPct", 50.0)));
    Document investmentDoc =
        new Document("_id", investmentId)
            .append("name", "Stocks")
            .append("investmentType", "EQUITY")
            .append("currentValue", 200000.0)
            .append("currentValueINR", 200000.0)
            .append("currency", "INR");
    Document profile =
        new Document("userId", OWNER)
            .append("investments", List.of(investmentDoc))
            .append("goals", List.of(goal));
    mockProfile(profile);
    mockUser(12.0);

    Map<String, Object> result = new PortfolioReadService(mongoTemplate).goals(OWNER);

    Map<?, ?> item = (Map<?, ?>) ((List<?>) result.get("goals")).get(0);
    assertEquals("g-bson", item.get("id"));
    assertEquals("MANUAL_LINKS", item.get("fundingMode"));
    assertEquals(100000.0, item.get("manualAllocatedInr"));
    assertEquals(100000.0, item.get("effectiveCurrentInr"));
    List<?> allocs = (List<?>) item.get("allocations");
    assertEquals(1, allocs.size());
    Map<?, ?> link = (Map<?, ?>) allocs.get(0);
    assertEquals("Stocks", link.get("name"));
    assertEquals(50.0, link.get("allocationPct"));
    assertEquals(100000.0, link.get("allocatedAmountInr"));
    assertEquals(100000.0, result.get("unallocatedInvestmentsInr")); // residual after manual link
  }

  /**
   * Equal targetDate/createdAt tie along the waterfall; the BSON {@code _id} decides (engine
   * parity: GoalsPage sticks to {@code GoalAllocationEngine.goalPriorityComparator}).
   */
  @Test
  void underscoreIdBreaksEqualTargetDateAndCreatedAtTie() {
    LocalDate today = LocalDate.now();
    // Both goals share the same targetDate and the same ISO-string createdAt, so the only
    // distinguishing key is their persisted BSON _id (no "id" field at all).
    Date isoTarget =
        Date.from(today.plusMonths(12).atStartOfDay(ZoneId.systemDefault()).toInstant());
    String sharedCreatedAt = "2025-06-01T00:00:00Z";
    Document goalZ =
        new Document("_id", "z-goal-id")
            .append("name", "Z Goal")
            .append("category", "CUSTOM")
            .append("targetAmount", 100000.0)
            .append("currentValue", 0.0)
            .append("currency", "INR")
            .append("targetAmountInr", 100000.0)
            .append("currentValueInr", 0.0)
            .append("targetDate", isoTarget)
            .append("createdAt", sharedCreatedAt);
    Document goalA =
        new Document("_id", "a-goal-id")
            .append("name", "A Goal")
            .append("category", "CUSTOM")
            .append("targetAmount", 100000.0)
            .append("currentValue", 0.0)
            .append("currency", "INR")
            .append("targetAmountInr", 100000.0)
            .append("currentValueInr", 0.0)
            .append("targetDate", isoTarget)
            .append("createdAt", sharedCreatedAt);
    Document profile =
        new Document("userId", OWNER)
            .append("investments", List.of(investment("inv-fd", "FD", "FIXED_DEPOSITS", 150000.0)))
            .append("goals", List.of(goalZ, goalA)); // deliberately stored out of priority order
    mockProfile(profile);
    mockUser(12.0);

    Map<String, Object> result = new PortfolioReadService(mongoTemplate).goals(OWNER);

    // "a-goal-id" < "z-goal-id" lexicographically, so it is funded first despite being stored last.
    assertEquals(100000.0, goalItem(result, "a-goal-id").get("autoAllocatedInr"));
    assertEquals(50000.0, goalItem(result, "z-goal-id").get("autoAllocatedInr"));
    assertEquals(0.0, result.get("unallocatedInvestmentsInr"));
  }

  /**
   * A raw/test ISO-string {@code createdAt} parses to an Instant, so earlier-created goals win
   * ties before the {@code _id} fallback (NIT #13).
   */
  @Test
  void createdAtIsoStringOrdersGoalsBeforeIdTieBreak() {
    LocalDate today = LocalDate.now();
    Date isoTarget =
        Date.from(today.plusMonths(12).atStartOfDay(ZoneId.systemDefault()).toInstant());
    // The earlier-created goal carries the LARGER _id, so only a parsed createdAt can put it first.
    Document earlierCreated =
        new Document("_id", "z-created-earlier")
            .append("name", "Earlier Created")
            .append("category", "CUSTOM")
            .append("targetAmount", 100000.0)
            .append("currentValue", 0.0)
            .append("currency", "INR")
            .append("targetAmountInr", 100000.0)
            .append("currentValueInr", 0.0)
            .append("targetDate", isoTarget)
            .append("createdAt", "2025-01-01T00:00:00Z");
    Document laterCreated =
        new Document("_id", "a-created-later")
            .append("name", "Later Created")
            .append("category", "CUSTOM")
            .append("targetAmount", 100000.0)
            .append("currentValue", 0.0)
            .append("currency", "INR")
            .append("targetAmountInr", 100000.0)
            .append("currentValueInr", 0.0)
            .append("targetDate", isoTarget)
            .append("createdAt", "2026-01-01T00:00:00Z");
    Document profile =
        new Document("userId", OWNER)
            .append("investments", List.of(investment("inv-fd", "FD", "FIXED_DEPOSITS", 150000.0)))
            .append("goals", List.of(laterCreated, earlierCreated));
    mockProfile(profile);
    mockUser(12.0);

    Map<String, Object> result = new PortfolioReadService(mongoTemplate).goals(OWNER);

    assertEquals(100000.0, goalItem(result, "z-created-earlier").get("autoAllocatedInr"));
    assertEquals(50000.0, goalItem(result, "a-created-later").get("autoAllocatedInr"));
  }

  /**
   * With auto-assign off and a dangling allocation (the linked holding was sold/deleted), the goal
   * falls back to its tracked current value (MANUAL_FALLBACK) — never a forced zero corpus.
   */
  @Test
  void danglingAllocationWithAutoAssignOffFallsBackToTrackedValue() {
    LocalDate today = LocalDate.now();
    Document goal =
        goal(
            "g-dangling2",
            "Dangling",
            "CUSTOM",
            100000.0,
            50000.0,
            today.plusMonths(12).toString())
            .append(
                "allocations",
                List.of(
                    new Document("assetType", "INVESTMENT")
                        .append("assetId", "inv-gone")
                        .append("allocationPct", 50.0)));
    Document profile =
        new Document("userId", OWNER)
            .append("autoAssignGoals", false)
            .append(
                "investments",
                List.of(investment("inv-other", "Other", "MUTUAL_FUND", 40000.0)))
            .append("goals", List.of(goal));
    mockProfile(profile);
    mockUser(12.0);

    Map<String, Object> result = new PortfolioReadService(mongoTemplate).goals(OWNER);

    Map<?, ?> item = goalItem(result, "g-dangling2");
    assertEquals("MANUAL_FALLBACK", item.get("fundingMode"));
    assertEquals(50000.0, item.get("effectiveCurrentInr"));
    assertEquals(50.0, item.get("fundedPct")); // 50000 / 100000
    assertEquals(List.of(), item.get("allocations"));
  }

  /**
   * A ₹0-valued linked investment resolves to zero slices, so with auto-assign off the goal reads
   * its tracked current value (MANUAL_FALLBACK) rather than a zero corpus.
   */
  @Test
  void zeroValueAllocationWithAutoAssignOffFallsBackToTrackedValue() {
    LocalDate today = LocalDate.now();
    Document goal =
        goal("g-zero2", "Zero", "CUSTOM", 100000.0, 50000.0, today.plusMonths(12).toString())
            .append(
                "allocations",
                List.of(
                    new Document("assetType", "INVESTMENT")
                        .append("assetId", "inv-zero")
                        .append("allocationPct", 50.0)));
    Document profile =
        new Document("userId", OWNER)
            .append("autoAssignGoals", false)
            .append("investments", List.of(investment("inv-zero", "Worthless", "MUTUAL_FUND", 0.0)))
            .append("goals", List.of(goal));
    mockProfile(profile);
    mockUser(12.0);

    Map<String, Object> result = new PortfolioReadService(mongoTemplate).goals(OWNER);

    Map<?, ?> item = goalItem(result, "g-zero2");
    assertEquals("MANUAL_FALLBACK", item.get("fundingMode"));
    assertEquals(50000.0, item.get("effectiveCurrentInr"));
    assertEquals(50.0, item.get("fundedPct")); // 50000 / 100000
    assertEquals(List.of(), item.get("allocations"));
  }

  /**
   * Returns the response goal item with the given id, so assertions do not depend on list order.
   */
  private static Map<?, ?> goalItem(Map<String, Object> result, String id) {
    for (Object raw : (List<?>) result.get("goals")) {
      Map<?, ?> item = (Map<?, ?>) raw;
      if (id.equals(item.get("id"))) {
        return item;
      }
    }
    throw new AssertionError("No goal item with id " + id);
  }

  private static Document investment(
      String id, String name, String investmentType, double valueInr) {
    return new Document("id", id)
        .append("name", name)
        .append("investmentType", investmentType)
        .append("currentValue", valueInr)
        .append("currentValueINR", valueInr)
        .append("currency", "INR");
  }

  private static Document asset(String id, String name, double valueInr) {
    return new Document("id", id)
        .append("name", name)
        .append("currentValue", valueInr)
        .append("currentValueINR", valueInr)
        .append("currency", "INR");
  }

  private static Document goal(
      String id, String name, String category, double target, double current, String targetDate) {
    return new Document("id", id)
        .append("name", name)
        .append("category", category)
        .append("targetAmount", target)
        .append("currentValue", current)
        .append("currency", "INR")
        .append("targetAmountInr", target)
        .append("currentValueInr", current)
        .append("targetDate", targetDate);
  }
}