package com.networth.service;

import com.networth.exception.ResourceNotFoundException;
import com.networth.model.document.FinancialProfileDocument;
import com.networth.model.document.InvestmentEntry;
import com.networth.model.document.NewsArticleDocument;
import com.networth.repository.FinancialProfileRepository;
import com.networth.repository.NewsArticleRepository;
import com.networth.service.news.NewsIngestionService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Lists, pins, and refreshes analyzed news for users. */
@Service
@RequiredArgsConstructor
public class NewsService {

  /** Investment types whose value moves with the securities a news article is about. */
  private static final Set<String> MARKET_LINKED_TYPES =
      Set.of("EQUITY", "MUTUAL_FUND", "ETF", "BONDS");

  private final NewsArticleRepository newsRepository;
  private final NewsIngestionService ingestionService;
  private final FinancialProfileRepository profileRepository;

  /** Lists recent and pinned news for a user, with portfolio weights on affected holdings. */
  public List<NewsArticleDocument> list(String userId) {
    List<NewsArticleDocument> items = new ArrayList<>();
    items.addAll(newsRepository.findByUserIdAndPinnedTrueOrderByPublishedAtDesc(userId));
    items.addAll(
        newsRepository.findByUserIdAndPinnedFalseAndExpiresAtAfterOrderByPublishedAtDesc(
            userId, Instant.now()));
    items.sort(
        Comparator.comparing((NewsArticleDocument a) -> Boolean.TRUE.equals(a.getPinned()))
            .reversed()
            .thenComparingInt(a -> statusRank(a.getAnalysisStatus()))
            .thenComparing(
                NewsArticleDocument::getPublishedAt,
                Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(
                NewsArticleDocument::getRelevanceScore,
                Comparator.nullsLast(Comparator.reverseOrder())));
    enrichAffectedHoldingWeights(userId, items);
    return items;
  }

  private static int statusRank(String status) {
    if ("COMPLETED".equals(status)) {
      return 0;
    }
    if ("NOT_CONFIGURED".equals(status)) {
      return 1;
    }
    if ("PENDING".equals(status)) {
      return 2;
    }
    return 3;
  }

  /** Pins or unpins a news article owned by the user. */
  public NewsArticleDocument setPinned(String userId, String id, boolean pinned) {
    NewsArticleDocument article =
        newsRepository
            .findById(id)
            .filter(item -> userId.equals(item.getUserId()))
            .orElseThrow(() -> new ResourceNotFoundException("News article not found: " + id));
    article.setPinned(pinned);
    NewsArticleDocument saved = newsRepository.save(article);
    enrichAffectedHoldingWeights(userId, List.of(saved));
    return saved;
  }

  /** Fetches and analyzes news for a user, returning the new article count. */
  public int refresh(String userId) {
    ingestionService.cleanupExpired();
    return ingestionService.ingestForUser(userId);
  }

  /**
   * Fills in each completed article's affected-holding portfolio weights by matching the holding
   * name (case-insensitive contains) against the user's market-linked investments (design.md
   * §11.7). Cash, deposits and retirals are skipped: banking news about a bank is not exposure to
   * that bank's savings account. Holdings that match no investment keep a null weight — never
   * fabricated.
   */
  private void enrichAffectedHoldingWeights(String userId, List<NewsArticleDocument> articles) {
    List<NewsArticleDocument> completed =
        articles.stream()
            .filter(article -> "COMPLETED".equals(article.getAnalysisStatus()))
            .filter(article -> article.getAffectedHoldings() != null)
            .filter(article -> !article.getAffectedHoldings().isEmpty())
            .toList();
    if (completed.isEmpty()) {
      return;
    }

    List<InvestmentEntry> investments =
        profileRepository
            .findByUserId(userId)
            .map(FinancialProfileDocument::getInvestments)
            .orElse(null);
    if (investments == null || investments.isEmpty()) {
      return;
    }
    double totalInvestments = investments.stream().mapToDouble(NewsService::currentValueInr).sum();
    if (totalInvestments <= 0) {
      return;
    }

    for (NewsArticleDocument article : completed) {
      for (NewsArticleDocument.AffectedHolding holding : article.getAffectedHoldings()) {
        holding.setWeight(matchWeight(holding.getHolding(), investments, totalInvestments));
      }
    }
  }

  private static Double matchWeight(
      String holding, List<InvestmentEntry> investments, double totalInvestments) {
    if (holding == null || holding.isBlank()) {
      return null;
    }
    String needle = holding.trim().toLowerCase(Locale.ROOT);
    for (InvestmentEntry investment : investments) {
      if (!isMarketLinked(investment.getInvestmentType())) {
        continue;
      }
      if (investment.getName() == null) {
        continue;
      }
      String name = investment.getName().trim().toLowerCase(Locale.ROOT);
      if (name.isEmpty()) {
        continue;
      }
      if (name.contains(needle) || needle.contains(name)) {
        double weight = currentValueInr(investment) / totalInvestments * 100.0;
        return Math.round(weight * 10.0) / 10.0;
      }
    }
    return null;
  }

  private static boolean isMarketLinked(String investmentType) {
    return investmentType != null && MARKET_LINKED_TYPES.contains(investmentType);
  }

  private static double currentValueInr(InvestmentEntry investment) {
    return investment.getCurrentValueINR() != null ? investment.getCurrentValueINR() : 0.0;
  }
}
