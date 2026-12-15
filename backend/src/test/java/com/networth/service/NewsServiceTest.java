package com.networth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.networth.model.document.FinancialProfileDocument;
import com.networth.model.document.InvestmentEntry;
import com.networth.model.document.NewsArticleDocument;
import com.networth.repository.FinancialProfileRepository;
import com.networth.repository.NewsArticleRepository;
import com.networth.service.news.NewsIngestionService;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class NewsServiceTest {

  private final NewsArticleRepository newsRepository = mock(NewsArticleRepository.class);
  private final NewsIngestionService ingestionService = mock(NewsIngestionService.class);
  private final FinancialProfileRepository profileRepository =
      mock(FinancialProfileRepository.class);
  private final NewsService service =
      new NewsService(newsRepository, ingestionService, profileRepository);

  @Test
  void enrichesCompletedArticleWeightsAndLeavesUnmatchedNull() {
    NewsArticleDocument article =
        NewsArticleDocument.builder()
            .id("news-1")
            .userId("user-1")
            .analysisStatus("COMPLETED")
            .publishedAt(Instant.parse("2026-12-01T00:00:00Z"))
            .affectedHoldings(
                List.of(
                    NewsArticleDocument.AffectedHolding.builder()
                        .holding("Reliance Industries")
                        .stance("BUY")
                        .build(),
                    NewsArticleDocument.AffectedHolding.builder()
                        .holding("Unlisted Startup")
                        .stance("HOLD")
                        .build()))
            .build();
    when(newsRepository.findByUserIdAndPinnedTrueOrderByPublishedAtDesc("user-1"))
        .thenReturn(List.of());
    when(newsRepository.findByUserIdAndPinnedFalseAndExpiresAtAfterOrderByPublishedAtDesc(
            eq("user-1"), any()))
        .thenReturn(List.of(article));
    when(profileRepository.findByUserId("user-1"))
        .thenReturn(
            Optional.of(
                FinancialProfileDocument.builder()
                    .investments(
                        List.of(
                            InvestmentEntry.builder()
                                .name("Reliance Industries Ltd")
                                .investmentType("EQUITY")
                                .currentValueINR(60_000.0)
                                .build(),
                            InvestmentEntry.builder()
                                .name("HDFC Bank")
                                .investmentType("CASH_EQUIVALENT")
                                .currentValueINR(40_000.0)
                                .build()))
                    .build()));

    List<NewsArticleDocument> result = service.list("user-1");

    assertEquals(60.0, result.get(0).getAffectedHoldings().get(0).getWeight(), 0.001);
    assertNull(result.get(0).getAffectedHoldings().get(1).getWeight());
  }

  @Test
  void doesNotAttributeStockNewsToCashOrDepositHoldings() {
    NewsArticleDocument article =
        NewsArticleDocument.builder()
            .id("news-3")
            .userId("user-1")
            .analysisStatus("COMPLETED")
            .publishedAt(Instant.parse("2026-12-01T00:00:00Z"))
            .affectedHoldings(
                List.of(
                    NewsArticleDocument.AffectedHolding.builder()
                        .holding("HDFC Bank")
                        .stance("HOLD")
                        .build()))
            .build();
    when(newsRepository.findByUserIdAndPinnedTrueOrderByPublishedAtDesc("user-1"))
        .thenReturn(List.of());
    when(newsRepository.findByUserIdAndPinnedFalseAndExpiresAtAfterOrderByPublishedAtDesc(
            eq("user-1"), any()))
        .thenReturn(List.of(article));
    when(profileRepository.findByUserId("user-1"))
        .thenReturn(
            Optional.of(
                FinancialProfileDocument.builder()
                    .investments(
                        List.of(
                            InvestmentEntry.builder()
                                .name("HDFC Bank Savings Account")
                                .investmentType("CASH_EQUIVALENT")
                                .currentValueINR(100_000.0)
                                .build(),
                            InvestmentEntry.builder()
                                .name("HDFC Bank Fixed Deposit")
                                .investmentType("FIXED_DEPOSITS")
                                .currentValueINR(50_000.0)
                                .build()))
                    .build()));

    List<NewsArticleDocument> result = service.list("user-1");

    assertNull(result.get(0).getAffectedHoldings().get(0).getWeight());
  }

  @Test
  void doesNotEnrichArticlesWithoutCompletedAnalysis() {
    NewsArticleDocument pending =
        NewsArticleDocument.builder()
            .id("news-2")
            .userId("user-1")
            .analysisStatus("PENDING")
            .publishedAt(Instant.parse("2026-12-01T00:00:00Z"))
            .affectedHoldings(
                List.of(
                    NewsArticleDocument.AffectedHolding.builder()
                        .holding("Reliance Industries")
                        .stance("BUY")
                        .build()))
            .build();
    when(newsRepository.findByUserIdAndPinnedTrueOrderByPublishedAtDesc("user-1"))
        .thenReturn(List.of());
    when(newsRepository.findByUserIdAndPinnedFalseAndExpiresAtAfterOrderByPublishedAtDesc(
            eq("user-1"), any()))
        .thenReturn(List.of(pending));
    when(profileRepository.findByUserId("user-1"))
        .thenReturn(
            Optional.of(
                FinancialProfileDocument.builder()
                    .investments(
                        List.of(
                            InvestmentEntry.builder()
                                .name("Reliance Industries Ltd")
                                .investmentType("EQUITY")
                                .currentValueINR(60_000.0)
                                .build()))
                    .build()));

    List<NewsArticleDocument> result = service.list("user-1");

    assertNull(result.get(0).getAffectedHoldings().get(0).getWeight());
  }

  @Test
  void sortsPinnedAndCompletedArticlesAheadOfNewerPendingArticles() {
    NewsArticleDocument newerPending =
        NewsArticleDocument.builder()
            .id("pending-new")
            .userId("user-1")
            .analysisStatus("PENDING")
            .pinned(false)
            .publishedAt(Instant.parse("2026-12-15T10:00:00Z"))
            .build();
    NewsArticleDocument olderCompleted =
        NewsArticleDocument.builder()
            .id("completed-old")
            .userId("user-1")
            .analysisStatus("COMPLETED")
            .pinned(false)
            .publishedAt(Instant.parse("2026-12-14T10:00:00Z"))
            .build();
    NewsArticleDocument pinnedCompleted =
        NewsArticleDocument.builder()
            .id("pinned-oldest")
            .userId("user-1")
            .analysisStatus("COMPLETED")
            .pinned(true)
            .publishedAt(Instant.parse("2026-12-13T10:00:00Z"))
            .build();

    when(newsRepository.findByUserIdAndPinnedTrueOrderByPublishedAtDesc("user-1"))
        .thenReturn(List.of(pinnedCompleted));
    when(newsRepository.findByUserIdAndPinnedFalseAndExpiresAtAfterOrderByPublishedAtDesc(
            eq("user-1"), any()))
        .thenReturn(List.of(newerPending, olderCompleted));

    List<NewsArticleDocument> result = service.list("user-1");

    assertEquals(
        List.of("pinned-oldest", "completed-old", "pending-new"),
        result.stream().map(NewsArticleDocument::getId).toList());
  }
}
