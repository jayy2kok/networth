package com.networth.service;

import com.networth.exception.CasRateLimitException;
import com.networth.model.document.CasImportRateLimitDocument;
import com.networth.repository.CasImportRateLimitRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Enforces the shared per-user CAS import limit for {@code POST /api/cas/import} and {@code POST
 * /api/cas/import/auto}.
 *
 * <ul>
 *   <li><b>Success cooldown:</b> one successful import per {@code cas.import.cooldown-minutes}
 *       (10) minutes — a success sets {@code blockedUntil = now + cooldown}.
 *   <li><b>Failed-attempt burst guard:</b> up to {@code cas.import.max-failed-attempts} (3) failed
 *       parse attempts inside a rolling cooldown window; the next failure within the same window
 *       locks the user out with the same cooldown.
 * </ul>
 *
 * <p>Read-modify-write operations are serialized per user with an in-process monitor so concurrent
 * manual and automated requests for the same user cannot bypass the limit. The monitor is also
 * exposed so controllers can hold it across the whole acquire → parse → record flow.
 */
@Service
@RequiredArgsConstructor
public class CasRateLimitService {

  public static final String STATUS_SUCCESS = "SUCCESS";
  public static final String STATUS_FAILED = "FAILED";
  public static final String STATUS_RATE_LIMITED = "RATE_LIMITED";

  private final CasImportRateLimitRepository repository;
  private final Map<String, Object> perUserLocks = new ConcurrentHashMap<>();

  @Value("${cas.import.cooldown-minutes:10}")
  private long cooldownMinutes;

  @Value("${cas.import.max-failed-attempts:3}")
  private int maxFailedAttempts;

  private Clock clock = Clock.systemUTC();

  /**
   * Returns the per-user synchronization monitor. Controllers hold it across an entire acquire →
   * parse → record flow so two concurrent attempts for the same user are fully serialized.
   */
  public Object lockFor(String userId) {
    return perUserLocks.computeIfAbsent(userId, ignored -> new Object());
  }

  /**
   * Allows the attempt when the user is not currently blocked, otherwise throws {@link
   * CasRateLimitException}.
   */
  public void checkOrAcquire(String userId) {
    synchronized (lockFor(userId)) {
      Instant now = clock.instant();
      CasImportRateLimitDocument state = repository.findByUserId(userId).orElse(null);
      if (state != null && isBlocked(state.getBlockedUntil(), now)) {
        state.setLastAttemptStatus(STATUS_RATE_LIMITED);
        repository.save(state);
        throw new CasRateLimitException(
            blockedMessage(now, state.getBlockedUntil()),
            secondsUntil(now, state.getBlockedUntil()),
            state.getBlockedUntil());
      }
    }
  }

  /** Records a successful import: starts the success cooldown and resets the failure window. */
  public void recordSuccess(String userId) {
    synchronized (lockFor(userId)) {
      Instant now = clock.instant();
      CasImportRateLimitDocument state = loadOrCreate(userId);
      state.setLastSuccessAt(now);
      state.setLastAttemptStatus(STATUS_SUCCESS);
      state.setWindowStartedAt(null);
      state.setWindowAttemptCount(0);
      state.setBlockedUntil(now.plus(cooldownDuration()));
      repository.save(state);
    }
  }

  /**
   * Records a failed parse attempt. When this is the {@code maxFailedAttempts + 1}-th failure
   * inside the rolling window, the user is locked out and {@link CasRateLimitException} is thrown;
   * earlier failures simply return so the caller can respond with the underlying parse error.
   */
  public void recordFailure(String userId) {
    synchronized (lockFor(userId)) {
      Instant now = clock.instant();
      CasImportRateLimitDocument state = loadOrCreate(userId);
      Duration window = cooldownDuration();
      if (state.getWindowStartedAt() == null
          || !state.getWindowStartedAt().plus(window).isAfter(now)) {
        state.setWindowStartedAt(now);
        state.setWindowAttemptCount(1);
      } else {
        state.setWindowAttemptCount(state.getWindowAttemptCount() + 1);
      }
      state.setLastAttemptStatus(STATUS_FAILED);

      if (state.getWindowAttemptCount() > maxFailedAttempts) {
        state.setBlockedUntil(now.plus(window));
        repository.save(state);
        throw new CasRateLimitException(
            "Too many failed CAS import attempts. Please wait "
                + window.toSeconds()
                + "s before trying again.",
            window.toSeconds(),
            state.getBlockedUntil());
      }
      repository.save(state);
    }
  }

  /** Returns the user's current cooldown and last-import status. */
  public CasImportStatus getStatus(String userId) {
    synchronized (lockFor(userId)) {
      Instant now = clock.instant();
      CasImportRateLimitDocument state = repository.findByUserId(userId).orElse(null);
      if (state == null) {
        return new CasImportStatus((int) Math.max(1, cooldownMinutes), 0, null, null, null);
      }
      long remaining =
          isBlocked(state.getBlockedUntil(), now)
              ? secondsUntil(now, state.getBlockedUntil())
              : 0;
      Instant nextAllowedAt = remaining > 0 ? state.getBlockedUntil() : null;
      return new CasImportStatus(
          (int) Math.max(1, cooldownMinutes),
          remaining,
          nextAllowedAt,
          state.getLastSuccessAt(),
          state.getLastAttemptStatus());
    }
  }

  /** Test seam: replaces the system clock so cooldown and window expiry can be simulated. */
  void setClock(Clock clock) {
    this.clock = clock;
  }

  private CasImportRateLimitDocument loadOrCreate(String userId) {
    return repository
        .findByUserId(userId)
        .orElseGet(() -> CasImportRateLimitDocument.builder().userId(userId).build());
  }

  private Duration cooldownDuration() {
    return Duration.ofMinutes(Math.max(1, cooldownMinutes));
  }

  private boolean isBlocked(Instant blockedUntil, Instant now) {
    return blockedUntil != null && blockedUntil.isAfter(now);
  }

  private String blockedMessage(Instant now, Instant blockedUntil) {
    long minutes = Duration.between(now, blockedUntil).toMinutes();
    return "CAS import is limited to once every "
        + cooldownMinutes
        + " minutes. Please wait "
        + Math.max(1, minutes)
        + "m before importing again.";
  }

  private long secondsUntil(Instant now, Instant blockedUntil) {
    return Math.max(1, Duration.between(now, blockedUntil).toSeconds());
  }

  /** Current cooldown and last-import status for a user (JSON body of {@code GET /status}). */
  public record CasImportStatus(
      int cooldownMinutes,
      long cooldownRemainingSeconds,
      Instant nextAllowedAt,
      Instant lastImportAt,
      String lastImportStatus) {}
}