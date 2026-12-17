package com.networth.exception;

import java.time.Instant;

/**
 * Signals that a public-calculators request was rejected by the per-IP rate limiter (HTTP 429,
 * RATE_LIMITED). Mirrors {@link CasRateLimitException} but scopes the budget per client IP.
 */
public class PublicRateLimitException extends RuntimeException {

  /** Milliseconds until the client may retry (matches the {@code Retry-After} header). */
  private final long retryAfterMillis;

  /** Moment when the next request is allowed. */
  private final Instant nextAllowedAt;

  /**
   * Creates the exception with the computed wait window.
   *
   * @param retryAfterMillis milliseconds until the next request is allowed
   * @param nextAllowedAt moment when the next request is allowed
   */
  public PublicRateLimitException(long retryAfterMillis, Instant nextAllowedAt) {
    super("Too many requests. Please try again shortly.");
    this.retryAfterMillis = retryAfterMillis;
    this.nextAllowedAt = nextAllowedAt;
  }

  /** Milliseconds until the client may retry (matches the {@code Retry-After} header). */
  public long getRetryAfterMillis() {
    return retryAfterMillis;
  }

  /** Retry-after rounded up to whole seconds, minimally 1. */
  public long getRetryAfterSeconds() {
    return Math.max(1, (retryAfterMillis + 999) / 1000);
  }

  /** Moment when the next request is allowed. */
  public Instant getNextAllowedAt() {
    return nextAllowedAt;
  }
}