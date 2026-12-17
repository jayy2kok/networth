package com.networth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.networth.exception.PublicRateLimitException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Unit tests for the per-IP fixed-window limiter: budget, disable, and window rollover. */
class PublicApiRateLimiterTest {

  private PublicApiRateLimiter limiter;

  @BeforeEach
  void setUp() {
    limiter = new PublicApiRateLimiter(true, 2, 10_000);
    limiter.reset();
    limiter.setClock(Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC));
  }

  @Test
  void allowsRequestsUpToBudget() {
    limiter.check("1.2.3.4");
    limiter.check("1.2.3.4");
  }

  @Test
  void thirdRequestFromSameIpThrowsRateLimit() {
    limiter.check("1.2.3.4");
    limiter.check("1.2.3.4");
    PublicRateLimitException ex =
        assertThrows(PublicRateLimitException.class, () -> limiter.check("1.2.3.4"));
    assertTrue(ex.getRetryAfterSeconds() >= 1);
    assertTrue(ex.getRetryAfterSeconds() <= 60);
  }

  @Test
  void differentIpsHaveIndependentBudgets() {
    limiter.check("1.2.3.4");
    limiter.check("1.2.3.4");
    // A second IP is unaffected by the first one's exhaustion.
    limiter.check("5.6.7.8");
    limiter.check("5.6.7.8");
  }

  @Test
  void windowRolloverResetsTheBudget() {
    limiter.check("1.2.3.4");
    limiter.check("1.2.3.4");
    assertThrows(PublicRateLimitException.class, () -> limiter.check("1.2.3.4"));

    // Exactly one minute later the window resets and the budget is fresh again.
    limiter.setClock(Clock.fixed(Instant.parse("2026-01-01T00:01:00Z"), ZoneOffset.UTC));
    limiter.check("1.2.3.4");
    limiter.check("1.2.3.4");
  }

  @Test
  void disabledLimiterNeverRejects() {
    PublicApiRateLimiter disabled = new PublicApiRateLimiter(false, 1, 10_000);
    for (int i = 0; i < 10; i++) {
      disabled.check("9.9.9.9");
    }
  }

  /** Over-cap maps evict expired windows so a spoofed-IP spray stays memory-bounded. */
  @Test
  void evictsElapsedWindowsBeyondTrackedIpsCap() {
    PublicApiRateLimiter bounded = new PublicApiRateLimiter(true, 30, 2);
    bounded.reset();
    bounded.setClock(Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC));

    bounded.check("ip-1");
    bounded.check("ip-2");
    bounded.check("ip-3"); // fresh windows all count, map now exceeds the cap of 2
    assertEquals(3, bounded.trackedWindowCount());

    // One minute later every tracked window has elapsed; the next check evicts them.
    bounded.setClock(Clock.fixed(Instant.parse("2026-01-01T00:01:01Z"), ZoneOffset.UTC));
    bounded.check("ip-4");
    assertTrue(bounded.trackedWindowCount() <= 2);
  }
}