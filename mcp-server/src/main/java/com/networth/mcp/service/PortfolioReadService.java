package com.networth.mcp.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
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
   * stored values, mirroring the backend {@code CalculationService}. The projection uses the
   * owner's expected annual return from {@code users.settings.expectedReturnRate} (percent;
   * defaults to {@code 12.0}) and assumes zero additional contributions.
   *
   * <p>Mirrors the backend two-pass linked-asset attribution engine (Issue #37): explicit manual
   * {@code allocations[]} links pin investment/asset INR value to goals first (Pass 1); when {@code
   * autoAssignGoals} is enabled, the remaining unallocated investment pool spills into goals by
   * nearest target date, drawn from liquidity tiers (Pass 2). Effective current values drive every
   * derived metric; {@code fundingMode} and the resolved {@code allocations[]} are returned per
   * goal.
   *
   * @param ownerId owner whose stored goals are read
   * @return bounded goals with metadata, and data-quality warnings
   */
  public Map<String, Object> goals(String ownerId) {
    Document profile = profile(ownerId);
    List<Document> goalEntries = documents(profile, "goals");
    List<Document> investmentDocs = documents(profile, "investments");
    List<Document> assetDocs = documents(profile, "assets");
    boolean autoAssign = isAutoAssign(profile);
    Allocation allocation = allocate(goalEntries, investmentDocs, assetDocs, autoAssign);
    double unallocatedInvestmentsInr = allocation.unallocatedInvestmentsInr();
    double expectedReturn = expectedReturnAnnual(ownerId);
    LocalDate today = LocalDate.now();
    List<Map<String, Object>> results =
        goalItems(goalEntries, allocation, autoAssign, expectedReturn, today);

    Map<String, Object> response = metadata(profile);
    response.put("autoAssignGoals", autoAssign);
    response.put("unallocatedInvestmentsInr", unallocatedInvestmentsInr);
    response.put("goals", results);
    response.put("returned", results.size());
    response.put(
        "warnings",
        List.of(
            "Projections assume the owner's expected annual return and zero additional"
                + " contributions; dates are ISO YYYY-MM-DD."));
    return response;
  }

  /** Legacy profiles without the flag auto-assign by default; an explicit false disables it. */
  private static boolean isAutoAssign(Document profile) {
    return profile.get("autoAssignGoals") == null
        || Boolean.TRUE.equals(profile.get("autoAssignGoals"));
  }

  /**
   * Two-pass linked-asset attribution mirroring the backend {@code GoalAllocationEngine}: explicit
   * manual INR links first, then (when auto-assign is on) the residual investment pool by nearest
   * target date, drawn from liquidity tiers. Pure and deterministic.
   */
  private static Allocation allocate(
      List<Document> goalEntries,
      List<Document> investmentDocs,
      List<Document> assetDocs,
      boolean autoAssign) {
    Map<String, String> investmentNames = new HashMap<>();
    Map<String, Double> investmentValues = new HashMap<>();
    List<InvestmentPool> pools = new ArrayList<>();
    for (Document inv : investmentDocs) {
      String id = entryId(inv);
      if (id != null) {
        double valueInr = clampedInr(investmentInr(inv));
        investmentNames.put(id, name(inv));
        investmentValues.put(id, valueInr);
        pools.add(new InvestmentPool(id, name(inv), valueInr, tierOf(inv)));
      }
    }
    Map<String, String> assetNames = new HashMap<>();
    Map<String, Double> assetValues = new HashMap<>();
    for (Document asset : assetDocs) {
      String id = entryId(asset);
      if (id != null) {
        assetNames.put(id, name(asset));
        assetValues.put(id, clampedInr(assetInr(asset)));
      }
    }

    Map<Document, GoalTally> tallyByGoal = new IdentityHashMap<>();
    // Pass 1 — manual linked-asset attribution first, silently skipping deleted targets.
    for (Document goalDoc : goalEntries) {
      GoalTally tally = new GoalTally();
      tallyByGoal.put(goalDoc, tally);
      for (Document allocationDoc : documents(goalDoc, "allocations")) {
        String assetType = allocationDoc.getString("assetType");
        String assetId = allocationDoc.getString("assetId");
        boolean investment = "INVESTMENT".equals(assetType);
        boolean asset = "ASSET".equals(assetType);
        if (!investment && !asset) {
          continue;
        }
        Double valueInr = investment ? investmentValues.get(assetId) : assetValues.get(assetId);
        if (valueInr == null) {
          continue;
        }
        Double rawPct = amount(allocationDoc, "allocationPct");
        double pct = rawPct != null ? rawPct : 0.0;
        double allocated = valueInr * pct / 100.0;
        if (allocated <= 1e-6) {
          continue;
        }
        tally.manualAllocatedInr += allocated;
        tally.manualItems.add(
            allocationItem(
                assetType,
                assetId,
                investment ? investmentNames.get(assetId) : assetNames.get(assetId),
                "MANUAL",
                pct,
                allocated,
                valueInr));
        if (investment) {
          InvestmentPool pool = poolOf(pools, assetId);
          if (pool != null) {
            pool.remaining = Math.max(0.0, pool.remaining - allocated);
          }
        }
      }
    }

    // Pass 2 — auto-assign maturity waterfall when enabled.
    if (autoAssign) {
      List<Document> ordered = new ArrayList<>(goalEntries);
      ordered.sort(goalPriorityComparator());
      pools.sort(poolPriorityComparator());
      for (Document goalDoc : ordered) {
        GoalTally tally = tallyByGoal.get(goalDoc);
        double need = Math.max(0.0, targetInr(goalDoc) - tally.manualAllocatedInr);
        for (InvestmentPool pool : pools) {
          if (need <= 1e-6) {
            break;
          }
          if (pool.remaining <= 1e-6) {
            continue;
          }
          double slice = Math.min(need, pool.remaining);
          pool.remaining = Math.max(0.0, pool.remaining - slice);
          need -= slice;
          tally.autoAllocatedInr += slice;
          double pct = pool.valueInr > 0.0 ? roundPct(slice / pool.valueInr * 100.0) : 0.0;
          tally.autoItems.add(
              allocationItem("INVESTMENT", pool.id, pool.name, "AUTO", pct, slice, pool.valueInr));
        }
      }
    }
    return new Allocation(tallyByGoal, pools);
  }

  /** Deterministic result of the two-pass engine: per-goal tallies plus the drained pool. */
  private record Allocation(Map<Document, GoalTally> tallyByGoal, List<InvestmentPool> pools) {

    double unallocatedInvestmentsInr() {
      return pools.stream().mapToDouble(p -> p.remaining).sum();
    }

    double manualAllocated(Document goal) {
      return tally(goal).manualAllocatedInr;
    }

    double autoAllocated(Document goal) {
      return tally(goal).autoAllocatedInr;
    }

    GoalTally tally(Document goal) {
      return tallyByGoal.get(goal);
    }

    List<Object> allocations(Document goal) {
      GoalTally tally = tally(goal);
      List<Object> items = new ArrayList<>();
      items.addAll(tally.manualItems);
      items.addAll(tally.autoItems);
      return items;
    }
  }

  /** Builds the bounded per-goal API items in stored order. */
  private static List<Map<String, Object>> goalItems(
      List<Document> goalEntries,
      Allocation allocation,
      boolean autoAssign,
      double expectedReturn,
      LocalDate today) {
    List<Map<String, Object>> results = new ArrayList<>();
    for (Document goalDoc : goalEntries) {
      if (results.size() >= MAX_LIMIT) {
        break;
      }
      results.add(goalItem(goalDoc, allocation, autoAssign, expectedReturn, today));
    }
    return results;
  }

  /** One goal's API item, driven by the effective (allocated) corpus when auto-assign is on. */
  private static Map<String, Object> goalItem(
      Document goalDoc,
      Allocation allocation,
      boolean autoAssign,
      double expectedReturn,
      LocalDate today) {
    Double target = amount(goalDoc, "targetAmount");
    Double current = amount(goalDoc, "currentValue");
    LocalDate targetDate = date(goalDoc, "targetDate");
    Double storedTargetInr = amount(goalDoc, "targetAmountInr");
    Double storedCurrentInr = amount(goalDoc, "currentValueInr");
    double targetAmount = target == null ? 0.0 : target;
    double currentValue = current == null ? 0.0 : current;
    double targetInr = storedTargetInr != null ? storedTargetInr : targetAmount;
    double currentInr = storedCurrentInr != null ? storedCurrentInr : currentValue;
    int monthsRemaining = goalMonthsRemaining(targetDate, today);
    double effectiveCurrentInr = effectiveCorpus(goalDoc, allocation, autoAssign, currentInr);
    boolean allocatedCorpus =
        autoAssign || !allocation.tally(goalDoc).manualItems.isEmpty();
    double fundedPct =
        allocatedCorpus
            ? goalFundedPct(effectiveCurrentInr, targetInr)
            : goalFundedPct(currentValue, targetAmount);
    String status =
        goalStatus(
            effectiveCurrentInr,
            targetInr,
            monthsRemaining,
            expectedReturn,
            isPastTargetDate(targetDate, today));
    Map<String, Object> item = new LinkedHashMap<>();
    item.put("id", goalId(goalDoc));
    item.put("name", value(goalDoc, "name"));
    item.put("category", value(goalDoc, "category"));
    item.put("targetDate", targetDate == null ? "unknown" : targetDate.toString());
    item.put("targetAmount", target);
    item.put("currentValue", current);
    item.put("currency", value(goalDoc, "currency"));
    item.put("targetAmountInr", amount(goalDoc, "targetAmountInr"));
    item.put("currentValueInr", amount(goalDoc, "currentValueInr"));
    item.put("manualAllocatedInr", allocation.manualAllocated(goalDoc));
    item.put("autoAllocatedInr", allocation.autoAllocated(goalDoc));
    item.put("effectiveCurrentInr", effectiveCurrentInr);
    item.put("fundingMode", fundingMode(allocation, goalDoc, autoAssign));
    item.put("allocations", allocation.allocations(goalDoc));
    item.put("fundedPct", fundedPct);
    item.put(
        "requiredMonthlyContribution",
        goalRequiredMonthlyContribution(
            effectiveCurrentInr,
            targetInr,
            monthsRemaining,
            expectedReturn,
            isPastTargetDate(targetDate, today)));
    item.put("status", status);
    item.put(
        "projectedCompletion",
        goalProjectedCompletion(effectiveCurrentInr, targetInr, expectedReturn, today));
    item.put("monthsRemaining", monthsRemaining);
    return item;
  }

  /** Goal entry id whether stored as {@code id} (raw/test docs) or BSON {@code _id}. */
  private static String goalId(Document goalDoc) {
    Object rawId = goalDoc.get("id") != null ? goalDoc.get("id") : goalDoc.get("_id");
    return rawId != null ? rawId.toString() : null;
  }

  /**
   * Effective corpus: the manually + auto allocated INR sum when a manual link resolved or
   * auto-assign is on; otherwise the tracked current INR value (MANUAL_FALLBACK).
   */
  private static double effectiveCorpus(
      Document goal, Allocation allocation, boolean autoAssign, double currentInr) {
    // A dangling or zero-value allocation (sold holding, ₹0 asset) resolves to no manual slice, so
    // "allocated corpus" is determined by what actually resolved — matching the backend engine.
    GoalTally tally = allocation.tally(goal);
    boolean allocatedCorpus = autoAssign || !tally.manualItems.isEmpty();
    if (allocatedCorpus) {
      return tally.manualAllocatedInr + tally.autoAllocatedInr;
    }
    return clampedInr(currentInr);
  }

  /**
   * MANUAL_FALLBACK when auto-assign is off and no manual link resolved; MIXED with both manual and
   * auto slices; MANUAL_LINKS when only explicit links; otherwise AUTO_ASSIGNED.
   */
  private static String fundingMode(Allocation allocation, Document goal, boolean autoAssign) {
    GoalTally tally = allocation.tally(goal);
    boolean hasManual = !tally.manualItems.isEmpty();
    boolean hasAuto = !tally.autoItems.isEmpty();
    if (!autoAssign && !hasManual) {
      return "MANUAL_FALLBACK";
    }
    if (hasManual && hasAuto) {
      return "MIXED";
    }
    if (hasManual) {
      return "MANUAL_LINKS";
    }
    return "AUTO_ASSIGNED";
  }

  /** Whole months until the target date, floored at zero; a missing date yields zero. */
  private static int goalMonthsRemaining(LocalDate targetDate, LocalDate today) {
    LocalDate effectiveTarget = targetDate != null ? targetDate : today;
    return Math.max(0, (int) ChronoUnit.MONTHS.between(today, effectiveTarget));
  }

  /** A null target date counts as already passed. */
  private static boolean isPastTargetDate(LocalDate targetDate, LocalDate today) {
    return targetDate == null || targetDate.isBefore(today);
  }

  /** Per-goal accumulator for Pass-1 manual links and Pass-2 auto-assigned slices. */
  private static final class GoalTally {
    double manualAllocatedInr;
    double autoAllocatedInr;
    final List<Object> manualItems = new ArrayList<>();
    final List<Object> autoItems = new ArrayList<>();
  }

  /** One investment's drawable INR pool; {@code remaining} is drained by both passes. */
  private static final class InvestmentPool {
    final String id;
    final String name;
    final double valueInr;
    final int tier;
    double remaining;

    InvestmentPool(String id, String name, double valueInr, int tier) {
      this.id = id;
      this.name = name;
      this.valueInr = valueInr;
      this.tier = tier;
      this.remaining = valueInr;
    }
  }

  private static InvestmentPool poolOf(List<InvestmentPool> pools, String id) {
    for (InvestmentPool pool : pools) {
      if (id.equals(pool.id)) {
        return pool;
      }
    }
    return null;
  }

  /** Nearest target date first (null last), then earliest createdAt, then id. */
  private static Comparator<Document> goalPriorityComparator() {
    return Comparator.comparing(
            (Document d) -> date(d, "targetDate"), Comparator.nullsLast(Comparator.naturalOrder()))
        .thenComparing(
            (Document d) -> createdAtInstant(d), Comparator.nullsLast(Comparator.naturalOrder()))
        .thenComparing(
            PortfolioReadService::goalId, Comparator.nullsLast(Comparator.naturalOrder()));
  }

  /** Liquidity tier T1 → T4; within tier by remaining value descending, then id ascending. */
  private static Comparator<InvestmentPool> poolPriorityComparator() {
    return Comparator.comparingInt((InvestmentPool p) -> p.tier)
        .thenComparing(Comparator.comparingDouble((InvestmentPool p) -> p.remaining).reversed())
        .thenComparing(p -> p.id, Comparator.nullsLast(Comparator.naturalOrder()));
  }

  /**
   * T1 liquid/cash/FDs; T2 debt/bonds; T3 funds/equity/metals/crypto/other; T4 retirals.
   */
  private static int tierOf(Document inv) {
    String type = inv.getString("investmentType");
    if (hasLiquidCategory(inv)
        || "CASH_EQUIVALENT".equals(type)
        || "FIXED_DEPOSITS".equals(type)) {
      return 1;
    }
    if ("DEBT".equals(type) || "BONDS".equals(type)) {
      return 2;
    }
    if ("RETIRALS".equals(type)) {
      return 4;
    }
    return 3;
  }

  @SuppressWarnings("unchecked")
  private static boolean hasLiquidCategory(Document inv) {
    Object raw = inv.get("categories");
    if (!(raw instanceof List<?> categories)) {
      return false;
    }
    for (Object category : categories) {
      if ("LIQUID".equals(String.valueOf(category))) {
        return true;
      }
    }
    return false;
  }

  private static double investmentInr(Document inv) {
    return storedInr(inv, "currentValueINR", "currentValue");
  }

  private static double assetInr(Document asset) {
    return storedInr(asset, "currentValueINR", "currentValue");
  }

  private static double storedInr(Document document, String inrField, String rawField) {
    Double inr = amount(document, inrField);
    if (inr != null) {
      return inr;
    }
    Double raw = amount(document, rawField);
    return raw != null ? raw : 0.0;
  }

  private static double clampedInr(double value) {
    return Math.max(0.0, value);
  }

  private static double targetInr(Document goal) {
    return storedInr(goal, "targetAmountInr", "targetAmount");
  }

  private static String name(Document document) {
    Object raw = document.get("name");
    return raw != null ? raw.toString() : "";
  }

  /** The entry id whether stored as {@code id} (raw/test docs) or BSON {@code _id}. */
  private static String entryId(Document document) {
    Object raw = document.get("id") != null ? document.get("id") : document.get("_id");
    return raw != null ? raw.toString() : null;
  }

  /**
   * Reads createdAt as an {@code Instant} for goal tie-breaking. Spring Data stores {@code Instant}
   * as BSON ISODate (java.util.Date); some writes surface {@code Instant} or {@code LocalDate}, and
   * raw/test documents may carry an ISO {@code String} (parsed like {@link #date}'s fallback).
   */
  private static Instant createdAtInstant(Document document) {
    Object value = document.get("createdAt");
    if (value instanceof java.util.Date dateValue) {
      return dateValue.toInstant();
    }
    if (value instanceof Instant instant) {
      return instant;
    }
    if (value instanceof LocalDate localDate) {
      return localDate.atStartOfDay(ZoneId.systemDefault()).toInstant();
    }
    if (value instanceof String text && !text.isBlank()) {
      try {
        return Instant.parse(text);
      } catch (java.time.format.DateTimeParseException ex) {
        return null;
      }
    }
    return null;
  }

  private static double roundPct(double pct) {
    return Math.round(pct * 10.0) / 10.0;
  }

  private static Map<String, Object> allocationItem(
      String assetType,
      String assetId,
      String name,
      String mode,
      double pct,
      double allocatedInr,
      double assetValueInr) {
    Map<String, Object> item = new LinkedHashMap<>();
    item.put("assetType", assetType);
    item.put("assetId", assetId);
    item.put("name", name);
    item.put("allocationMode", mode);
    item.put("allocationPct", pct);
    item.put("allocatedAmountInr", allocatedInr);
    item.put("assetCurrentValueInr", assetValueInr);
    return item;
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
