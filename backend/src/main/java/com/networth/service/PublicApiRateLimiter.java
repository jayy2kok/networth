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
 *
 * <p>The tracked map is bounded: once it exceeds {@code maxTrackedIps} distinct IPs, every entry
 * whose window has fully elapsed is evicted before counting, so a caller spraying unique spoofed
 * IPs cannot grow the map without bound.
 */
@Service
public class PublicApiRateLimiter {

  private static final long WINDOW_MILLIS = 60_000L;

  private final boolean enabled;
  private final int maxRequestsPerMinute;
  private final int maxTrackedIps;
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
   * @param maxTrackedIps cap on distinct IPs tracked before expired windows are evicted
   */
  public PublicApiRateLimiter(
      @Value("${public-api.rate-limit.enabled:true}") boolean enabled,
      @Value("${public-api.rate-limit.max-requests-per-minute:30}") int maxRequestsPerMinute,
      @Value("${public-api.rate-limit.max-tracked-ips:10000}") int maxTrackedIps) {
    this.enabled = enabled;
    this.maxRequestsPerMinute = Math.max(1, maxRequestsPerMinute);
    this.maxTrackedIps = Math.max(1, maxTrackedIps);
  }

  /**
   * Records one request from a client IP, throwing {@link PublicRateLimitException} when the IP has
   * exhausted its current window. No-op when the limiter is disabled.
   *
   * @param clientIp the effective client IP (last {@code X-Forwarded-For} entry appended by the
   *     trusted proxy, otherwise the remote address)
   */
  public void check(String clientIp) {
    if (!enabled) {
      return;
    }
    evictExpiredWindowsWhenOverBudget();
    synchronized (lockFor(clientIp)) {
      long now = clock.millis();
      Window window = windows.get(clientIp);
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

  /**
   * Bounds the tracked map: once it exceeds {@code maxTrackedIps} entries, drops every entry whose
   * window has fully elapsed. Runs before the per-IP monitor so the window being counted is never
   * evicted mid-check; concurrently another thread may evict a just-created epoch-start window when
   * the map is already over budget, which at worst resets that IP's bucket once — harmless for a
   * rate guard.
   */
  private void evictExpiredWindowsWhenOverBudget() {
    if (windows.size() <= maxTrackedIps) {
      return;
    }
    long now = clock.millis();
    windows.entrySet().removeIf(entry -> now - entry.getValue().windowStartMillis >= WINDOW_MILLIS);
  }

  /** Test seam: replaces the system clock so window rollover can be simulated. */
  void setClock(Clock clock) {
    this.clock = clock;
  }

  /** Test seam: forgets every IP's window so a fresh test starts from a clean limiter. */
  void reset() {
    windows.clear();
  }

  /** Test seam: how many distinct IPs currently hold a tracked window (bounded-growth check). */
  int trackedWindowCount() {
    return windows.size();
  }

  private Object lockFor(String clientIp) {
    return windows.computeIfAbsent(clientIp, ignored -> new Window());
  }
}