package com.networth.service;

import com.networth.exception.PublicRateLimitException;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * In-memory fixed-window rate limiter for the public calculators API (PUB-6). Each client IP gets a
 * fresh one-minute window; once {@code maxRequestsPerMinute} requests are counted in that window,
 * further requests from the same IP throw {@link PublicRateLimitException} until the window rolls.
 *
 * <p>State is intentionally in-process per instance: the public calculators are stateless (PUB-9)
 * and this is a rough abuse guard, not a cross-instance quota. No database collection is used so
 * the registry stays free of Mongo schema changes. Counting is serialized per IP with an in-process
 * monitor so concurrent requests for one IP cannot slip past the limit.
 */
@Service
public class PublicApiRateLimiter {

  private static final long WINDOW_MILLIS = 60_000L;

  private final boolean enabled;
  private final int maxRequestsPerMinute;
  private final Map<String, Window> windows = new ConcurrentHashMap<>();
  private Clock clock = Clock.systemUTC();

  /** Holds the count for one IP inside a single one-minute window. */
  private static final class Window {
    long windowStartMillis;
    int count;
  }

  /**
   * Creates the limiter with feature flag and budget from configuration.
   *
   * @param enabled whether the limiter rejects over-budget requests at all
   * @param maxRequestsPerMinute per-IP budget inside a one-minute window (always at least 1)
   */
  public PublicApiRateLimiter(
      @Value("${public-api.rate-limit.enabled:true}") boolean enabled,
      @Value("${public-api.rate-limit.max-requests-per-minute:30}") int maxRequestsPerMinute) {
    this.enabled = enabled;
    this.maxRequestsPerMinute = Math.max(1, maxRequestsPerMinute);
  }

  /**
   * Records one request from a client IP, throwing {@link PublicRateLimitException} when the IP has
   * exhausted its current window. No-op when the limiter is disabled.
   *
   * @param clientIp the effective client IP (first {@code X-Forwarded-For} entry or remote address)
   */
  public void check(String clientIp) {
    if (!enabled) {
      return;
    }
    synchronized (lockFor(clientIp)) {
      long now = clock.millis();
      Window window = windows.computeIfAbsent(clientIp, ignored -> new Window());
      if (now - window.windowStartMillis >= WINDOW_MILLIS) {
        window.windowStartMillis = now;
        window.count = 0;
      }
      if (window.count >= maxRequestsPerMinute) {
        long retryAfterMillis = window.windowStartMillis + WINDOW_MILLIS - now;
        throw new PublicRateLimitException(
            retryAfterMillis, Instant.ofEpochMilli(window.windowStartMillis + WINDOW_MILLIS));
      }
      window.count++;
    }
  }

  /** Test seam: replaces the system clock so window rollover can be simulated. */
  void setClock(Clock clock) {
    this.clock = clock;
  }

  /** Test seam: forgets every IP's window so a fresh test starts from a clean limiter. */
  void reset() {
    windows.clear();
  }

  private Object lockFor(String clientIp) {
    return windows.computeIfAbsent(clientIp, ignored -> new Window());
  }
}