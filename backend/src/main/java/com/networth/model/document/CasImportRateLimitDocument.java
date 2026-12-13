package com.networth.model.document;

import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Per-user CAS import rate-limit state. One document per user: when an import succeeds, {@code
 * blockedUntil} is set to {@code now + cooldown}; a window of failed parse attempts (burst guard)
 * can also lock the user out. Shared by the manual and automated import endpoints.
 */
@Document(collection = "cas_import_rate_limits")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CasImportRateLimitDocument {

  @Id private String id;

  @Indexed(unique = true)
  private String userId;

  /** When the user's last successful CAS import was recorded. */
  private Instant lastSuccessAt;

  /** Start of the current rolling failed-attempt window ({@code null} when no failures yet). */
  private Instant windowStartedAt;

  /** Number of failed parse attempts recorded inside the current window. */
  private int windowAttemptCount;

  /** Moment after which a new import is allowed ({@code null} when the user is not blocked). */
  private Instant blockedUntil;

  /** Outcome of the most recent attempt: SUCCESS, FAILED, or RATE_LIMITED. */
  private String lastAttemptStatus;

  @LastModifiedDate private Instant updatedAt;
}