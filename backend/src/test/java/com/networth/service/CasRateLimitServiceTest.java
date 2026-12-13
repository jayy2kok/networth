package com.networth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.networth.exception.CasRateLimitException;
import com.networth.model.document.CasImportRateLimitDocument;
import com.networth.repository.CasImportRateLimitRepository;
import com.networth.service.CasRateLimitService.CasImportStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class CasRateLimitServiceTest {

  private static final Instant START = Instant.parse("2026-06-01T10:00:00Z");

  private final CasImportRateLimitRepository repository =
      mock(CasImportRateLimitRepository.class);
  private final Map<String, CasImportRateLimitDocument> store = new HashMap<>();
  private final MutableClock clock = new MutableClock(START);

  private CasRateLimitService service;

  @BeforeEach
  void setUp() {
    store.clear();
    when(repository.findByUserId(anyString()))
        .thenAnswer(invocation -> Optional.ofNullable(store.get(invocation.getArgument(0))));
    doAnswer(
            invocation -> {
              CasImportRateLimitDocument document = invocation.getArgument(0);
              store.put(document.getUserId(), document);
              return document;
            })
        .when(repository)
        .save(any(CasImportRateLimitDocument.class));

    service = new CasRateLimitService(repository);
    service.setClock(clock);
    // @Value defaults do not apply outside the Spring container; pin the policy for the test.
    ReflectionTestUtils.setField(service, "cooldownMinutes", 10L);
    ReflectionTestUtils.setField(service, "maxFailedAttempts", 3);
  }

  @Test
  void oneSuccessBlocksForFullCooldown() {
    service.recordSuccess("user-1");

    CasRateLimitException exception =
        assertThrows(
            CasRateLimitException.class, () -> service.checkOrAcquire("user-1"));

    assertEquals(600, exception.getRetryAfterSeconds());
    assertEquals(START.plus(Duration.ofMinutes(10)), exception.getNextAllowedAt());
  }

  @Test
  void getStatusBeforeAnyAttemptIsIdle() {
    CasImportStatus status = service.getStatus("user-1");

    assertEquals(10, status.cooldownMinutes());
    assertEquals(0, status.cooldownRemainingSeconds());
    assertNull(status.nextAllowedAt());
    assertNull(status.lastImportAt());
    assertNull(status.lastImportStatus());
  }

  @Test
  void getStatusClampsCooldownMinutesToAtLeastOne() {
    ReflectionTestUtils.setField(service, "cooldownMinutes", 0L);

    CasImportStatus status = service.getStatus("user-1");

    assertEquals(1, status.cooldownMinutes());
  }

  @Test
  void getStatusReportsActiveCooldownAfterSuccess() {
    service.recordSuccess("user-1");

    CasImportStatus status = service.getStatus("user-1");

    assertEquals(600, status.cooldownRemainingSeconds());
    assertEquals(START.plus(Duration.ofMinutes(10)), status.nextAllowedAt());
    assertEquals(START, status.lastImportAt());
    assertEquals(CasRateLimitService.STATUS_SUCCESS, status.lastImportStatus());
  }

  @Test
  void getStatusClearsWhenCooldownExpires() {
    service.recordSuccess("user-1");
    clock.advance(Duration.ofMinutes(11));

    CasImportStatus status = service.getStatus("user-1");

    assertEquals(0, status.cooldownRemainingSeconds());
    assertNull(status.nextAllowedAt());
  }

  @Test
  void threeFailuresAllowedButFourthLocksOutForCooldown() {
    service.recordFailure("user-1");
    service.recordFailure("user-1");
    service.recordFailure("user-1");

    CasRateLimitException exception =
        assertThrows(CasRateLimitException.class, () -> service.recordFailure("user-1"));

    assertEquals(600, exception.getRetryAfterSeconds());
    assertEquals(START.plus(Duration.ofMinutes(10)), exception.getNextAllowedAt());
    // Once locked out, even checkOrAcquire rejects the user.
    assertThrows(CasRateLimitException.class, () -> service.checkOrAcquire("user-1"));
  }

  @Test
  void checkOrAcquireRecordsRateLimitedStatusWithoutExtendingTheBlock() {
    service.recordSuccess("user-1");

    assertThrows(CasRateLimitException.class, () -> service.checkOrAcquire("user-1"));
    clock.advance(Duration.ofSeconds(100));

    CasImportStatus status = service.getStatus("user-1");
    assertEquals(CasRateLimitService.STATUS_RATE_LIMITED, status.lastImportStatus());
    assertEquals(500, status.cooldownRemainingSeconds());
  }

  @Test
  void lockoutExpiresAfterCooldownAndWindowRestarts() {
    service.recordFailure("user-1");
    service.recordFailure("user-1");
    service.recordFailure("user-1");
    assertThrows(CasRateLimitException.class, () -> service.recordFailure("user-1"));

    clock.advance(Duration.ofMinutes(11));

    service.checkOrAcquire("user-1");
    // The lockout expired and the failure window rolled over: tolerance is back to three
    // fresh failures before the burst guard trips again.
    service.recordFailure("user-1");
    service.recordFailure("user-1");
    service.recordFailure("user-1");
    assertThrows(CasRateLimitException.class, () -> service.recordFailure("user-1"));
  }

  @Test
  void failuresInsideWindowAreCountedButRolledOverWindowRestarts() {
    service.recordFailure("user-1");
    service.recordFailure("user-1");
    clock.advance(Duration.ofMinutes(11));

    // The old window rolled over, so the two earlier failures are forgotten: three fresh
    // failures are still tolerated inside the new window.
    service.recordFailure("user-1");
    service.recordFailure("user-1");
    service.recordFailure("user-1");
    assertEquals(
        CasRateLimitService.STATUS_FAILED, service.getStatus("user-1").lastImportStatus());
  }

  @Test
  void manualAndAutoImportShareTheSamePerUserLimit() {
    // The first endpoint to import (manual or auto) starts the cooldown...
    service.recordSuccess("user-1");
    // ...so the other endpoint is blocked too — the two endpoints share one per-user state.
    assertThrows(CasRateLimitException.class, () -> service.checkOrAcquire("user-1"));
    assertTrue(service.lockFor("user-1") == service.lockFor("user-1"));

    clock.advance(Duration.ofMinutes(11));
    service.recordSuccess("user-1");
    assertThrows(CasRateLimitException.class, () -> service.checkOrAcquire("user-1"));
    assertNotNull(service.getStatus("user-1").nextAllowedAt());
  }

  @Test
  void usersHaveIndependentLimits() {
    service.recordSuccess("user-1");
    clock.advance(Duration.ofSeconds(10));

    assertThrows(CasRateLimitException.class, () -> service.checkOrAcquire("user-1"));
    // A different user is not affected by user-1's cooldown.
    assertEquals(0, service.getStatus("user-2").cooldownRemainingSeconds());
  }

  private static final class MutableClock extends Clock {
    private Instant instant;

    private MutableClock(Instant initial) {
      this.instant = initial;
    }

    void advance(Duration duration) {
      this.instant = instant.plus(duration);
    }

    @Override
    public Instant instant() {
      return instant;
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }
  }
}