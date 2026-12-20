package com.networth.mcp.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

/** Reads only owner-scoped, minimized financial data from Atlas. */
@Service
public class PortfolioReadService {
  private static final int MAX_LIMIT = 100;
  private static final Logger log = LoggerFactory.getLogger(PortfolioReadService.class);
  private final MongoTemplate mongoTemplate;

  /**
   * Creates the read service bound to the shared Mongo template.
   *
   * @param mongoTemplate template used for owner-scoped reads
   */
  public PortfolioReadService(MongoTemplate mongoTemplate) {
    this.mongoTemplate = mongoTemplate;
  }

  /**
   * Builds the aggregate financial summary for one owner.
   *
   * @param ownerId owner whose stored profile is read
   * @return totals, metadata, and data-quality warnings
   */
  public Map<String, Object> summary(String ownerId) {
    Document profile = profile(ownerId);
    List<Document> investments = documents(profile, "investments");
    List<Document> assets = documents(profile, "assets");
    List<Document> liabilities = documents(profile, "liabilities");
    double investmentTotal = sum(investments, "currentValueINR");
    double assetTotal = sum(assets, "currentValueINR");
    double liabilityTotal = sum(liabilities, "outstandingAmount");
    Map<String, Object> response = metadata(profile);
    response.put("totalInvestments", investmentTotal);
    response.put("totalAssets", investmentTotal + assetTotal);
    response.put("totalLiabilities", liabilityTotal);
    response.put("netWorth", investmentTotal + assetTotal - liabilityTotal);
    response.put(
        "warnings",
        List.of("Totals use INR-valued fields only; entries without INR valuations are excluded."));
    return response;
  }

  /**
   * Lists the owner's portfolio holdings with an optional type filter.
   *
   * @param ownerId owner whose stored profile is read
   * @param investmentType case-insensitive investment type filter, or {@code null}
   * @param limit maximum number of holdings to return
   * @return bounded holdings, metadata, and data-quality warnings
   */
  public Map<String, Object> holdings(String ownerId, String investmentType, int limit) {
    Document profile = profile(ownerId);
    List<Map<String, Object>> results =
        documents(profile, "investments").stream()
            .filter(
                entry ->
                    investmentType == null
                        || investmentType.isBlank()
                        || investmentType.equalsIgnoreCase(entry.getString("investmentType")))
            .limit(normalizeLimit(limit))
            .map(
                entry ->
                    Map.<String, Object>of(
                        "id",
                        entry.getString("id"),
                        "name",
                        value(entry, "name"),
                        "investmentType",
                        value(entry, "investmentType"),
                        "currentValueINR",
                        value(entry, "currentValueINR"),
                        "currency",
                        value(entry, "currency"),
                        "valuationDate",
                        value(entry, "navDate")))
            .toList();
    Map<String, Object> response = metadata(profile);
    response.put("holdings", results);
    response.put("returned", results.size());
    response.put("warnings", List.of("Values are stored observations, not live quotes."));
    return response;
  }

  /**
   * Reads a bounded history of aggregate net-worth snapshots.
   *
   * @param ownerId owner whose snapshots are read
   * @param from optional inclusive ISO-8601 start date
   * @param to optional inclusive ISO-8601 end date
   * @param limit maximum number of snapshots to return
   * @return snapshot values, metadata, and data-quality warnings
   */
  public Map<String, Object> history(String ownerId, String from, String to, int limit) {
    Query query =
        new Query(Criteria.where("userId").is(ownerId))
            .with(Sort.by("snapshotDate").ascending())
            .limit(normalizeLimit(limit));
    if (from != null && !from.isBlank()) {
      query.addCriteria(Criteria.where("snapshotDate").gte(LocalDate.parse(from)));
    }
    if (to != null && !to.isBlank()) {
      query.addCriteria(Criteria.where("snapshotDate").lte(LocalDate.parse(to)));
    }
    List<Document> snapshots = mongoTemplate.find(query, Document.class, "snapshots");
    List<Map<String, Object>> values =
        snapshots.stream()
            .map(
                snapshot ->
                    Map.<String, Object>of(
                        "snapshotDate",
                        value(snapshot, "snapshotDate"),
                        "netWorth",
                        value(snapshot, "netWorth"),
                        "totalAssets",
                        value(snapshot, "totalAssets"),
                        "totalLiabilities",
                        value(snapshot, "totalLiabilities")))
            .toList();
    return Map.of(
        "schemaVersion",
        "1",
        "generatedAt",
        Instant.now().toString(),
        "snapshots",
        values,
        "warnings",
        List.of(
            "Net-worth changes include contributions, withdrawals, and edits; they are not"
                + " investment returns."));
  }

  private Document profile(String ownerId) {
    Document profile =
        mongoTemplate
            .getCollection("financial_profiles")
            .find(new Document("userId", ownerId))
            .first();
    return profile == null ? new Document() : profile;
  }

  /**
   * Lists the owner's savings goals (Issue #34) with derived progress metrics computed from the
   * stored values, mirroring the backend {@code CalculationService} formulas. The projection uses
   * the owner's expected annual return from {@code users.settings.expectedReturnRate} (percent;
   * defaults to {@code 12.0}) and assumes zero additional contributions.
   *
   * @param ownerId owner whose stored goals are read
   * @return bounded goals with metadata, and data-quality warnings
   */
  public Map<String, Object> goals(String ownerId) {
    Document profile = profile(ownerId);
    List<Document> goalEntries = documents(profile, "goals");
    double expectedReturn = expectedReturnAnnual(ownerId);
    LocalDate today = LocalDate.now();
    List<Map<String, Object>> results = new ArrayList<>();
    for (Document goal : goalEntries) {
      if (results.size() >= MAX_LIMIT) {
        break;
      }
      Double target = amount(goal, "targetAmount");
      Double current = amount(goal, "currentValue");
      LocalDate targetDate = date(goal, "targetDate");
      double currentValue = current == null ? 0.0 : current;
      double targetAmount = target == null ? 0.0 : target;
      // Derived metrics are computed on INR-normalized amounts (mirroring the backend
      // CalculationService) so a foreign-currency goal's requiredMonthlyContribution, status, and
      // projection are never off by the FX rate. The ratio-based fundedPct is invariant and stays
      // on the stored values.
      Double storedTargetInr = amount(goal, "targetAmountInr");
      Double storedCurrentInr = amount(goal, "currentValueInr");
      double targetInr = storedTargetInr != null ? storedTargetInr : targetAmount;
      double currentInr = storedCurrentInr != null ? storedCurrentInr : currentValue;
      boolean targetDatePassed = targetDate == null || targetDate.isBefore(today);
      LocalDate effectiveTarget = targetDate != null ? targetDate : today;
      int monthsRemaining = Math.max(0, (int) ChronoUnit.MONTHS.between(today, effectiveTarget));

      String status =
          goalStatus(currentInr, targetInr, monthsRemaining, expectedReturn, targetDatePassed);
      Map<String, Object> item = new LinkedHashMap<>();
      // Spring Data MongoDB persists GoalEntry.id inside embedded goals[] subdocuments as BSON
      // _id; raw/test documents may use "id". Read either, stringifying ObjectId safely.
      Object rawId = goal.get("id") != null ? goal.get("id") : goal.get("_id");
      item.put("id", rawId != null ? rawId.toString() : null);
      item.put("name", value(goal, "name"));
      item.put("category", value(goal, "category"));
      item.put("targetDate", targetDate == null ? "unknown" : targetDate.toString());
      item.put("targetAmount", target);
      item.put("currentValue", current);
      item.put("currency", value(goal, "currency"));
      item.put("targetAmountInr", amount(goal, "targetAmountInr"));
      item.put("currentValueInr", amount(goal, "currentValueInr"));
      item.put("fundedPct", goalFundedPct(currentValue, targetAmount));
      item.put(
          "requiredMonthlyContribution",
          goalRequiredMonthlyContribution(
              currentInr, targetInr, monthsRemaining, expectedReturn, targetDatePassed));
      item.put("status", status);
      item.put(
          "projectedCompletion",
          goalProjectedCompletion(currentInr, targetInr, expectedReturn, today));
      item.put("monthsRemaining", monthsRemaining);
      results.add(item);
    }

    Map<String, Object> response = metadata(profile);
    response.put("goals", results);
    response.put("returned", results.size());
    response.put(
        "warnings",
        List.of(
            "Projections assume the owner's expected annual return and zero additional"
                + " contributions; dates are ISO YYYY-MM-DD."));
    return response;
  }

  /**
   * Annual-return fraction for the owner, from {@code users.settings.expectedReturnRate} (percent).
   * Defaults to {@code 0.12} when the user, settings, or rate is absent.
   */
  private double expectedReturnAnnual(String ownerId) {
    try {
      Document user = mongoTemplate.findById(ownerId, Document.class, "users");
      if (user == null) {
        return 0.12;
      }
      Document settings = user.get("settings", Document.class);
      if (settings == null) {
        return 0.12;
      }
      Object rate = settings.get("expectedReturnRate");
      if (rate instanceof Number number) {
        return number.doubleValue() / 100.0;
      }
      return 0.12;
    } catch (RuntimeException ex) {
      log.warn(
          "Fallback to default expected return for owner {}: {}",
          ownerId,
          ex.getMessage(),
          ex);
      return 0.12;
    }
  }

  private static Double amount(Document document, String field) {
    Object value = document.get(field);
    return value instanceof Number number ? number.doubleValue() : null;
  }

  /**
   * Reads an ISO {@code LocalDate} out of a document field. Spring Data MongoDB persists {@code
   * LocalDate} as a BSON {@code ISODate} (a {@code java.util.Date} at start-of-day in the
   * system-default zone), which the driver surfaces as {@code java.util.Date} in a raw {@code
   * Document}; some writes may surface {@code Instant} or stay {@code LocalDate}. String-framed
   * ISO dates are still accepted for raw/test documents.
   */
  private static LocalDate date(Document document, String field) {
    Object value = document.get(field);
    if (value instanceof java.util.Date dateValue) {
      return dateValue.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
    }
    if (value instanceof Instant instant) {
      return instant.atZone(ZoneId.systemDefault()).toLocalDate();
    }
    if (value instanceof LocalDate localDate) {
      return localDate;
    }
    if (value instanceof String text && !text.isBlank()) {
      try {
        return LocalDate.parse(text);
      } catch (DateTimeParseException ex) {
        return null;
      }
    }
    return null;
  }

  private Map<String, Object> metadata(Document profile) {
    Map<String, Object> response = new LinkedHashMap<>();
    response.put("schemaVersion", "1");
    response.put("generatedAt", Instant.now().toString());
    response.put("profileUpdatedAt", value(profile, "updatedAt"));
    response.put("reportingCurrency", "INR");
    return response;
  }

  @SuppressWarnings("unchecked")
  private static List<Document> documents(Document document, String field) {
    Object value = document.get(field);
    if (!(value instanceof List<?> values)) {
      return List.of();
    }
    List<Document> documents = new ArrayList<>();
    for (Object element : values) {
      if (element instanceof Document entry) {
        documents.add(entry);
      }
    }
    return documents;
  }

  private static double sum(List<Document> entries, String field) {
    return entries.stream()
        .map(entry -> entry.get(field))
        .filter(Number.class::isInstance)
        .mapToDouble(value -> ((Number) value).doubleValue())
        .sum();
  }

  private static Object value(Document document, String field) {
    Object value = document.get(field);
    return value == null ? "unknown" : value;
  }

  private static int normalizeLimit(int limit) {
    return limit <= 0 ? 50 : Math.min(limit, MAX_LIMIT);
  }

  // ── Goal math (mirrors backend FinancialMath, Issue #34) ────────────────

  /** Funding percentage: clamp(current / target * 100, 0, 100), rounded to one decimal place. */
  private static Double goalFundedPct(double currentValue, double targetAmount) {
    if (targetAmount <= 0) {
      return 0.0;
    }
    double pct = Math.max(0.0, Math.min(100.0, (currentValue / targetAmount) * 100.0));
    return Math.round(pct * 10.0) / 10.0;
  }

  /**
   * Monthly contribution to close the gap by the target date; 0 when already funded, null when the
   * target date has passed, {@code (target - current) / n} for a near-zero return, else the
   * TVM-consistent payment, rounded to the nearest rupee.
   */
  private static Double goalRequiredMonthlyContribution(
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

  /** COMPLETED when funded; BEHIND when the date passed or the corpus cannot compound to target. */
  private static String goalStatus(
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

  /** ISO YYYY-MM month when the corpus alone compounds to target; null when unreachable. */
  private static String goalProjectedCompletion(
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
}
