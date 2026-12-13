package com.networth.exception;

import java.time.Instant;

/**
 * Signals that a CAS import attempt was rejected by the per-user rate limiter (either a cooldown
 * after a successful import or the burst lockout after too many consecutive failed parse attempts).
 */
public class CasRateLimitException extends RuntimeException {

  /** Seconds until the user may attempt another import (always at least 1). */
  private final long retryAfterSeconds;

  /** Moment when the next import attempt is allowed. */
  private final Instant nextAllowedAt;

  /**
   * Creates the exception with a client-facing message and the computed wait window.
   *
   * @param message the client-facing error message
   * @param retryAfterSeconds seconds until the next attempt is allowed
   * @param nextAllowedAt moment when the next attempt is allowed
   */
  public CasRateLimitException(String message, long retryAfterSeconds, Instant nextAllowedAt) {
    super(message);
    this.retryAfterSeconds = Math.max(1, retryAfterSeconds);
    this.nextAllowedAt = nextAllowedAt;
  }

  /** Seconds until the user may attempt another import (always at least 1). */
  public long getRetryAfterSeconds() {
    return retryAfterSeconds;
  }

  /** Moment when the next import attempt is allowed. */
  public Instant getNextAllowedAt() {
    return nextAllowedAt;
  }
}