package com.networth.service.news;

import static org.assertj.core.api.Assertions.assertThat;

import com.networth.config.NewsProperties;
import java.lang.reflect.Method;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/** Tests the NSE corporate-actions parsing path of {@link FeedClient} with the renamed endpoint. */
class FeedClientNseParsingTest {

  private FeedClient feedClient;

  @BeforeEach
  void setUp() {
    feedClient = new FeedClient(new NewsProperties(), new JsonMapper());
  }

  private NewsProperties.Feed nseFeed() {
    NewsProperties.Feed feed = new NewsProperties.Feed();
    feed.setName("NSE Corporate Actions");
    feed.setType("NSE_CORPORATE_ACTIONS");
    feed.setUrl("https://www.nseindia.com/api/corporates-corporateActions?index=equities");
    feed.setEnabled(true);
    return feed;
  }

  private List<FeedItem> parse(String payload) throws Exception {
    JsonNode rows = new ObjectMapper().readTree(payload);
    Method parseMethod =
        FeedClient.class.getDeclaredMethod(
            "parseNseRows", NewsProperties.Feed.class, JsonNode.class);
    parseMethod.setAccessible(true);
    @SuppressWarnings("unchecked")
    List<FeedItem> items = (List<FeedItem>) parseMethod.invoke(feedClient, nseFeed(), rows);
    return items;
  }

  /**
   * The renamed API carries the company name in {@code comp}; the parser must fall back to it so
   * summaries don't degrade to bare subjects.
   */
  @Test
  void parsesNsePayloadUsingCompFallbackForCompanyName() throws Exception {
    List<FeedItem> items =
        parse(
            """
            [
              {
                "symbol": "SUKHJITS",
                "comp": "Sukhjit Starch & Chemicals Ltd",
                "subject": "Buy Back",
                "exDate": "08-Dec-2026",
                "recDate": "08-Dec-2026"
              }
            ]
            """);

    assertThat(items).hasSize(1);
    FeedItem item = items.get(0);
    assertThat(item.title()).isEqualTo("SUKHJITS — Buy Back");
    assertThat(item.summary()).isEqualTo("Sukhjit Starch & Chemicals Ltd: Buy Back");
    // The exDate is parsed as start-of-day in the exchange's timezone, so the expected
    // instant is deterministic and does not drift with the wall clock.
    assertThat(item.publishedAt())
        .isEqualTo(
            java.time.LocalDate.of(2026, 12, 8)
                .atStartOfDay(ZoneId.of("Asia/Kolkata"))
                .toInstant());
  }

  /** A legacy payload with the old {@code company} field still parses unchanged. */
  @Test
  void parsesLegacyCompanyField() throws Exception {
    List<FeedItem> items =
        parse(
            """
            [
              {"symbol": "TCS", "company": "Tata Consultancy Services", "subject": "Dividend"}
            ]
            """);

    assertThat(items).hasSize(1);
    assertThat(items.get(0).summary()).isEqualTo("Tata Consultancy Services: Dividend");
  }

  /** Empty rows produce no items and no exception. */
  @Test
  void returnsEmptyListForEmptyRows() throws Exception {
    assertThat(parse("[]")).isEmpty();
  }

  /** Rows without a subject are skipped rather than emitted with a blank title. */
  @Test
  void skipsRowsWithoutSubject() throws Exception {
    List<FeedItem> items =
        parse(
            """
            [
              {"symbol": "A", "comp": "Alpha", "subject": "", "exDate": "08-Dec-2026"},
              {"symbol": "B", "comp": "Beta", "subject": "Dividend", "exDate": "09-Dec-2026"}
            ]
            """);

    assertThat(items).hasSize(1);
    assertThat(items.get(0).title()).isEqualTo("B — Dividend");
  }
}
