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
    mockProfile(new Document("userId", OWNER).append("goals", List.of(goal1)));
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
    mockProfile(new Document("userId", OWNER).append("goals", List.of(goal)));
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
    mockProfile(new Document("userId", OWNER).append("goals", List.of()));
    mockUser(12.0);

    Map<String, Object> result = new PortfolioReadService(mongoTemplate).goals(OWNER);

    assertEquals(0, result.get("returned"));
    assertEquals(List.of(), result.get("goals"));
  }

  @Test
  void scopesReadToOwner() {
    mockProfile(new Document("userId", OWNER).append("goals", List.of()));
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
    mockProfile(new Document("userId", OWNER).append("goals", List.of(goal)));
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
    mockProfile(new Document("userId", OWNER).append("goals", List.of(goal)));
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
    mockProfile(new Document("userId", OWNER).append("goals", List.of(goal)));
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
    mockProfile(new Document("userId", OWNER).append("goals", List.of(goal)));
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
    mockProfile(new Document("userId", OWNER).append("goals", manyGoals));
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
    mockProfile(new Document("userId", OWNER).append("goals", List.of(goal)));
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
    mockProfile(new Document("userId", OWNER).append("goals", List.of(goal)));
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
    mockProfile(new Document("userId", OWNER).append("goals", List.of(goal)));
    mockUser(12.0);

    Map<String, Object> result = new PortfolioReadService(mongoTemplate).goals(OWNER);

    List<?> goals = (List<?>) result.get("goals");
    Map<?, ?> item = (Map<?, ?>) goals.get(0);
    assertEquals(objectId.toHexString(), item.get("id"));
    assertEquals(today.plusMonths(12), LocalDate.parse((String) item.get("targetDate")));
    assertNotNull(item.get("requiredMonthlyContribution"));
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