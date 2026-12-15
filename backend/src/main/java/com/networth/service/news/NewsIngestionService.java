package com.networth.service.news;

import com.networth.config.NewsProperties;
import com.networth.model.document.FinancialProfileDocument;
import com.networth.model.document.InvestmentEntry;
import com.networth.model.document.NewsArticleDocument;
import com.networth.repository.FinancialProfileRepository;
import com.networth.repository.NewsArticleRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

/**
 * Fetches all configured feeds, keeps only portfolio-relevant items ordered by relevance, drains
 * any previously queued {@code PENDING} articles, extracts article text, and runs the bounded AI
 * analysis.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class NewsIngestionService {

  private final NewsProperties properties;
  private final FeedClient feedClient;
  private final ArticleReader articleReader;
  private final NewsRelevanceMatcher relevanceMatcher;
  private final NewsAiAnalyzer aiAnalyzer;
  private final NewsArticleRepository newsRepository;
  private final FinancialProfileRepository profileRepository;
  private final Set<String> inFlightUsers = ConcurrentHashMap.newKeySet();

  /** Fetches, matches, and stores news for a user. */
  public int ingestForUser(String userId) {
    if (userId == null || !inFlightUsers.add(userId)) {
      log.info("News ingestion already in progress for user {}", userId);
      return 0;
    }
    try {
      return doIngestForUser(userId);
    } finally {
      inFlightUsers.remove(userId);
    }
  }

  private int doIngestForUser(String userId) {
    FinancialProfileDocument profile = profileRepository.findByUserId(userId).orElse(null);
    if (profile == null) {
      return 0;
    }

    List<InvestmentEntry> investments = profile.getInvestments();
    if (investments == null || investments.isEmpty()) {
      log.info("News ingestion skipped for user {} — no investments", userId);
      return 0;
    }

    Map<String, FeedItem> candidates = new LinkedHashMap<>();
    for (NewsProperties.Feed feed : properties.getFeeds()) {
      if (!feed.isEnabled()) {
        continue;
      }
      for (FeedItem item : feedClient.fetch(feed)) {
        if (item.title().isBlank() || item.link().isBlank()) {
          continue;
        }
        candidates.putIfAbsent(item.link(), item);
      }
    }

    Instant now = Instant.now();
    Instant oldestAllowed = now.minus(properties.getRetentionDays(), ChronoUnit.DAYS);
    List<NewsArticleDocument> existingArticles = newsRepository.findByUserId(userId);
    Set<String> existingLinks =
        existingArticles.stream()
            .map(NewsArticleDocument::getLink)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());

    List<WorkItem> workItems = new ArrayList<>();
    for (NewsArticleDocument existing : existingArticles) {
      if ("PENDING".equals(existing.getAnalysisStatus()) && !isExpired(existing, now)) {
        workItems.add(WorkItem.forExisting(existing));
      }
    }

    for (FeedItem item : candidates.values()) {
      if (existingLinks.contains(item.link())) {
        continue;
      }

      Instant publishedAt = item.publishedAt() != null ? item.publishedAt() : now;
      if (publishedAt.isBefore(oldestAllowed)) {
        continue;
      }

      NewsRelevanceMatcher.Relevance relevance =
          relevanceMatcher.match(item.title(), item.summary(), investments);
      if (!relevance.relevant()) {
        continue;
      }

      workItems.add(WorkItem.forCandidate(item, publishedAt, relevance));
    }

    // Prioritize highest-relevance items first, breaking ties by newest publication time.
    workItems.sort(
        Comparator.comparingInt(WorkItem::relevanceScore)
            .reversed()
            .thenComparing(WorkItem::publishedAt, Comparator.nullsLast(Comparator.reverseOrder())));

    if (!aiAnalyzer.isConfigured()) {
      int created = storeWithoutAi(userId, workItems, now);
      log.info("News ingestion for user {}: {} stored (AI not configured)", userId, created);
      return created;
    }

    int maxAiCalls = Math.max(0, properties.getMaxArticlesPerRun());
    int maxExtractAttempts = maxAiCalls * 3;
    int created = 0;
    int analyzedPending = 0;
    int aiCalls = 0;
    int extractAttempts = 0;
    int index = 0;

    while (index < workItems.size()
        && aiCalls < maxAiCalls
        && extractAttempts < maxExtractAttempts) {
      WorkItem workItem = workItems.get(index);
      index++;

      boolean isExisting = workItem.existing() != null;
      NewsArticleDocument document =
          isExisting ? workItem.existing() : buildDocument(userId, workItem, now);
      FeedItem item = isExisting ? toFeedItem(document) : workItem.item();
      List<String> holdings =
          isExisting
              ? safeList(document.getMatchedHoldings())
              : workItem.relevance().holdings();

      extractAttempts++;
      document.setFetchedAt(now);
      if (analyse(document, item, holdings)) {
        aiCalls++;
      }

      if (isExisting) {
        newsRepository.save(document);
        analyzedPending++;
      } else if (saveNew(userId, document)) {
        created++;
      }
    }

    // Queue overflow beyond maxArticlesPerRun for the next refresh, capping total pending items.
    long queuedCount =
        workItems.subList(index, workItems.size()).stream()
            .filter(item -> item.existing() != null)
            .count();
    for (int i = index; i < workItems.size() && queuedCount < maxAiCalls; i++) {
      WorkItem workItem = workItems.get(i);
      if (workItem.existing() != null) {
        continue;
      }
      NewsArticleDocument document = buildDocument(userId, workItem, now);
      document.setAnalysisStatus("PENDING");
      document.setAnalysisSummary(workItem.item().summary());
      if (saveNew(userId, document)) {
        created++;
        queuedCount++;
      }
    }

    log.info(
        "News ingestion for user {}: {} stored, {} queued analyzed, {} AI calls",
        userId,
        created,
        analyzedPending,
        aiCalls);
    return created;
  }

  private int storeWithoutAi(String userId, List<WorkItem> workItems, Instant now) {
    int limit = Math.max(0, properties.getMaxArticlesPerRun()) * 3;
    int created = 0;
    for (WorkItem workItem : workItems) {
      if (created >= limit) {
        break;
      }
      if (workItem.existing() != null) {
        continue;
      }
      NewsArticleDocument document = buildDocument(userId, workItem, now);
      document.setAnalysisStatus("NOT_CONFIGURED");
      document.setAnalysisSummary(workItem.item().summary());
      document.setCaveats("AI analysis is not configured. Showing the feed summary only.");
      if (saveNew(userId, document)) {
        created++;
      }
    }
    return created;
  }

  private boolean saveNew(String userId, NewsArticleDocument document) {
    try {
      newsRepository.save(document);
      return true;
    } catch (DuplicateKeyException e) {
      log.debug("News item already stored for user {}: {}", userId, document.getLink());
      return false;
    }
  }

  private NewsArticleDocument buildDocument(String userId, WorkItem workItem, Instant now) {
    FeedItem item = workItem.item();
    NewsRelevanceMatcher.Relevance relevance = workItem.relevance();
    Instant publishedAt = workItem.publishedAt();
    return NewsArticleDocument.builder()
        .userId(userId)
        .source(item.source())
        .title(item.title())
        .link(item.link())
        .summary(item.summary())
        .publishedAt(publishedAt)
        .fetchedAt(now)
        .expiresAt(publishedAt.plus(properties.getRetentionDays(), ChronoUnit.DAYS))
        .pinned(false)
        .relevanceScore(relevance.score())
        .matchedHoldings(relevance.holdings())
        .matchedTopics(relevance.topics())
        .analysisStatus("PENDING")
        .build();
  }

  private boolean analyse(NewsArticleDocument document, FeedItem item, List<String> holdings) {
    ArticleReader.ArticleContent content = articleReader.read(item.link());

    if (content.paywalled()) {
      document.setAnalysisStatus("PAYWALLED");
      document.setAnalysisSummary(item.summary());
      document.setErrorMessage("Article is paywalled; analysis unavailable.");
      return false;
    }
    if (content.text().length() < properties.getMinArticleCharacters()) {
      document.setAnalysisStatus("FAILED");
      document.setAnalysisSummary(item.summary());
      document.setErrorMessage("Article content could not be extracted.");
      return false;
    }

    try {
      NewsAiAnalyzer.Analysis analysis = aiAnalyzer.analyze(item, content.text(), holdings);
      document.setAnalysisStatus("COMPLETED");
      document.setAnalysisSummary(analysis.summary());
      document.setSentiment(analysis.sentiment());
      document.setEvidence(analysis.evidence());
      document.setCaveats(analysis.caveats());
      document.setErrorMessage(null);
      document.setAffectedHoldings(
          analysis.holdings().stream()
              .map(
                  holding ->
                      NewsArticleDocument.AffectedHolding.builder()
                          .holding(holding.holding())
                          .stance(holding.stance())
                          .hypothesis(holding.hypothesis())
                          .horizon(holding.horizon())
                          .build())
              .toList());
    } catch (Exception e) {
      log.warn("News analysis failed for {}: {}", item.link(), e.getMessage());
      document.setAnalysisStatus("FAILED");
      document.setAnalysisSummary(item.summary());
      document.setErrorMessage("AI analysis failed: " + e.getMessage());
    }
    return true;
  }

  private static boolean isExpired(NewsArticleDocument document, Instant now) {
    if (Boolean.TRUE.equals(document.getPinned())) {
      return false;
    }
    return document.getExpiresAt() != null && !document.getExpiresAt().isAfter(now);
  }

  private static FeedItem toFeedItem(NewsArticleDocument document) {
    return new FeedItem(
        safeString(document.getSource()),
        safeString(document.getTitle()),
        safeString(document.getLink()),
        safeString(document.getSummary()),
        document.getPublishedAt());
  }

  private static String safeString(String value) {
    return value == null ? "" : value;
  }

  private static List<String> safeList(List<String> values) {
    return values == null ? List.of() : values;
  }

  /** Deletes news articles whose retention period has elapsed. */
  public void cleanupExpired() {
    long deleted = newsRepository.deleteByPinnedFalseAndExpiresAtBefore(Instant.now());
    if (deleted > 0) {
      log.info("Deleted {} expired news articles", deleted);
    }
  }

  private record WorkItem(
      NewsArticleDocument existing,
      FeedItem item,
      Instant publishedAt,
      NewsRelevanceMatcher.Relevance relevance) {

    static WorkItem forExisting(NewsArticleDocument existing) {
      return new WorkItem(existing, null, existing.getPublishedAt(), null);
    }

    static WorkItem forCandidate(
        FeedItem item, Instant publishedAt, NewsRelevanceMatcher.Relevance relevance) {
      return new WorkItem(null, item, publishedAt, relevance);
    }

    int relevanceScore() {
      if (existing != null) {
        return existing.getRelevanceScore() == null ? 0 : existing.getRelevanceScore();
      }
      return relevance.score();
    }
  }
}
