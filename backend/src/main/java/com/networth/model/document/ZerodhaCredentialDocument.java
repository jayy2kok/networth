package com.networth.model.document;

import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/**
 * Per-user Zerodha Kite Connect credentials. API key and secret are stored AES-256-GCM
 * encrypted at rest ({@code CredentialCryptoService}); only a masked API key preview is kept
 * in plaintext for display. One document per user.
 */
@Document(collection = "zerodha_credentials")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ZerodhaCredentialDocument {

  @Id private String id;

  @Indexed(unique = true)
  private String userId;

  private String encryptedApiKey;
  private String encryptedApiSecret;
  private String apiKeyMasked;

  @CreatedDate private Instant createdAt;

  @LastModifiedDate private Instant updatedAt;
}
