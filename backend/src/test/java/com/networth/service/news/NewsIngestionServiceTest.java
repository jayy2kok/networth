package com.networth.service.news;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.networth.config.NewsProperties;
import com.networth.model.document.FinancialProfileDocument;
import com.networth.model.document.InvestmentEntry;
import com.networth.model.document.NewsArticleDocument;
import com.networth.repository.FinancialProfileRepository;
import com.networth.repository.NewsArticleRepository;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class NewsIngestionServiceTest {

  private NewsProperties properties;
  private FeedClient feedClient;
  private ArticleReader articleReader;
  private NewsRelevanceMatcher relevanceMatcher;
  private NewsAiAnalyzer aiAnalyzer;
  private NewsArticleRepository newsRepository;
  private FinancialProfileRepository profileRepository;
  private NewsIngestionService service;

  @BeforeEach
  void setUp() {
    properties = new NewsProperties();
    properties.setMaxArticlesPerRun(1);
    properties.setMinArticleCharacters(20);
    properties.setRetentionDays(7);

    NewsProperties.Feed feed = new NewsProperties.Feed();
    feed.setName("Zerodha Pulse");
    feed.setType("HTML");
    feed.setUrl("https://pulse.zerodha.com/");
    feed.setEnabled(true);
    properties.setFeeds(List.of(feed));

    feedClient = mock(FeedClient.class);
    articleReader = mock(ArticleReader.class);
    relevanceMatcher = new NewsRelevanceMatcher();
    aiAnalyzer = mock(NewsAiAnalyzer.class);
    newsRepository = mock(NewsArticleRepository.class);
    profileRepository = mock(FinancialProfileRepository.class);

    when(aiAnalyzer.isConfigured()).thenReturn(true);
    when(newsRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

    service =
        new NewsIngestionService(
            properties,
            feedClient,
            articleReader,
            relevanceMatcher,
            aiAnalyzer,
            newsRepository,
            profileRepository);
  }

  private static FinancialProfileDocument profileWithInfosys() {
    return FinancialProfileDocument.builder()
        .userId("user-1")
        .investments(
            List.of(
                InvestmentEntry.builder().name("Infosys Ltd").investmentType("EQUITY").build()))
        .build();
  }

  @Test
  void picksHighestRelevanceArticleFirstForAiAnalysis() throws Exception {
    Instant now = Instant.now();
    FeedItem macroItem =
        new FeedItem(
            "Zerodha Pulse",
            "Nifty opens flat on muted global cues",
            "https://example.com/macro",
            "Stock market benchmark Nifty traded steady.",
            now);
    FeedItem directItem =
        new FeedItem(
            "Zerodha Pulse",
            "Infosys announces major AI partnership",
            "https://example.com/infosys",
            "Infosys expects multi-year deal momentum.",
            now.minus(1, ChronoUnit.HOURS));

    when(profileRepository.findByUserId("user-1")).thenReturn(Optional.of(profileWithInfosys()));
    when(newsRepository.findByUserId("user-1")).thenReturn(List.of());
    when(feedClient.fetch(any())).thenReturn(List.of(macroItem, directItem));
    when(articleReader.read("https://example.com/infosys"))
        .thenReturn(
            new ArticleReader.ArticleContent(
                "Infosys announced a multi-year cloud and AI partnership today.", false));
    when(aiAnalyzer.analyze(any(), anyString(), anyList()))
        .thenReturn(new NewsAiAnalyzer.Analysis("Summary", "BULLISH", List.of(), List.of(), ""));

    int stored = service.ingestForUser("user-1");

    assertEquals(2, stored);
    ArgumentCaptor<NewsArticleDocument> savedCaptor =
        ArgumentCaptor.forClass(NewsArticleDocument.class);
    verify(newsRepository, times(2)).save(savedCaptor.capture());

    List<NewsArticleDocument> saved = savedCaptor.getAllValues();
    NewsArticleDocument analyzed =
        saved.stream()
            .filter(d -> "https://example.com/infosys".equals(d.getLink()))
            .findFirst()
            .orElseThrow();
    NewsArticleDocument queued =
        saved.stream()
            .filter(d -> "https://example.com/macro".equals(d.getLink()))
            .findFirst()
            .orElseThrow();

    assertEquals("COMPLETED", analyzed.getAnalysisStatus());
    assertEquals("PENDING", queued.getAnalysisStatus());
    verify(articleReader, never()).read("https://example.com/macro");
  }

  @Test
  void drainsExistingPendingArticlesOnSubsequentRefresh() throws Exception {
    Instant now = Instant.now();
    NewsArticleDocument existingPending =
        NewsArticleDocument.builder()
            .id("doc-1")
            .userId("user-1")
            .source("Zerodha Pulse")
            .title("Infosys quarterly update")
            .link("https://example.com/queued-infosys")
            .summary("Queued earlier")
            .publishedAt(now.minus(2, ChronoUnit.HOURS))
            .expiresAt(now.plus(5, ChronoUnit.DAYS))
            .pinned(false)
            .relevanceScore(10)
            .matchedHoldings(List.of("Infosys Ltd"))
            .analysisStatus("PENDING")
            .build();

    when(profileRepository.findByUserId("user-1")).thenReturn(Optional.of(profileWithInfosys()));
    when(newsRepository.findByUserId("user-1")).thenReturn(List.of(existingPending));
    when(feedClient.fetch(any())).thenReturn(List.of());
    when(articleReader.read("https://example.com/queued-infosys"))
        .thenReturn(
            new ArticleReader.ArticleContent(
                "Full article text describing Infosys quarterly performance.", false));
    when(aiAnalyzer.analyze(any(), anyString(), anyList()))
        .thenReturn(
            new NewsAiAnalyzer.Analysis(
                "Completed summary", "NEUTRAL", List.of(), List.of(), ""));

    int created = service.ingestForUser("user-1");

    assertEquals(0, created);
    verify(newsRepository)
        .save(
            argThat(
                doc ->
                    "doc-1".equals(doc.getId())
                        && "COMPLETED".equals(doc.getAnalysisStatus())
                        && "Completed summary".equals(doc.getAnalysisSummary())));
  }

  @Test
  void unreadableArticlesDoNotConsumeAiBudgetAndPendingQueueIsCapped() throws Exception {
    Instant now = Instant.now();
    FeedItem blockedItem =
        new FeedItem(
            "Zerodha Pulse",
            "Infosys expansion update",
            "https://example.com/blocked",
            "Infosys plans expansion.",
            now);
    FeedItem readableItem =
        new FeedItem(
            "Zerodha Pulse",
            "Infosys deal win",
            "https://example.com/readable",
            "Infosys won a large contract.",
            now.minus(1, ChronoUnit.HOURS));
    FeedItem thirdItem =
        new FeedItem(
            "Zerodha Pulse",
            "Nifty market wrap",
            "https://example.com/macro-1",
            "Nifty ended higher.",
            now.minus(2, ChronoUnit.HOURS));
    FeedItem fourthItem =
        new FeedItem(
            "Zerodha Pulse",
            "Sensex market wrap",
            "https://example.com/macro-2",
            "Sensex ended higher.",
            now.minus(3, ChronoUnit.HOURS));

    when(profileRepository.findByUserId("user-1")).thenReturn(Optional.of(profileWithInfosys()));
    when(newsRepository.findByUserId("user-1")).thenReturn(List.of());
    when(feedClient.fetch(any()))
        .thenReturn(List.of(blockedItem, readableItem, thirdItem, fourthItem));
    when(articleReader.read("https://example.com/blocked"))
        .thenReturn(ArticleReader.ArticleContent.unreadable());
    when(articleReader.read("https://example.com/readable"))
        .thenReturn(
            new ArticleReader.ArticleContent(
                "Infosys signed a multi-year deal with a European client.", false));
    when(aiAnalyzer.analyze(any(), anyString(), anyList()))
        .thenReturn(
            new NewsAiAnalyzer.Analysis("Deal summary", "BULLISH", List.of(), List.of(), ""));

    int stored = service.ingestForUser("user-1");

    // 1 FAILED (blocked, no AI call) + 1 COMPLETED (1 AI call) + 1 PENDING (capped at 1)
    assertEquals(3, stored);
    ArgumentCaptor<NewsArticleDocument> savedCaptor =
        ArgumentCaptor.forClass(NewsArticleDocument.class);
    verify(newsRepository, times(3)).save(savedCaptor.capture());

    List<NewsArticleDocument> saved = new ArrayList<>(savedCaptor.getAllValues());
    assertTrue(
        saved.stream()
            .anyMatch(
                d ->
                    "https://example.com/blocked".equals(d.getLink())
                        && "FAILED".equals(d.getAnalysisStatus())));
    assertTrue(
        saved.stream()
            .anyMatch(
                d ->
                    "https://example.com/readable".equals(d.getLink())
                        && "COMPLETED".equals(d.getAnalysisStatus())));
    assertEquals(
        1, saved.stream().filter(d -> "PENDING".equals(d.getAnalysisStatus())).count());
  }
}
