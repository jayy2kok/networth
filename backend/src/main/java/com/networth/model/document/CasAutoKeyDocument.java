package com.networth.model.document;

import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Scoped token used by the optional hands-free CAS auto-import flow (e.g. a Google Apps Script).
 * The token is {@code nwc_<keyId>.<secret>}; only the SHA-256 hash of the secret is stored, the
 * token is deliberately never persisted in plaintext. Tokens stay active until revoked.
 */
@Document(collection = "cas_auto_keys")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CasAutoKeyDocument {

  @Id private String id;

  @Indexed(unique = true)
  private String keyId;

  private String secretHash;
  private String userId;
  private String label;

  @CreatedDate private Instant createdAt;

  private Instant lastUsedAt;
  private Instant revokedAt;
}