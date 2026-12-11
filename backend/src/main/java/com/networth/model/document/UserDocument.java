package com.networth.model.document;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.networth.security.AuthConstants;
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
 * MongoDB document for the 'users' collection. Phase 5 will add googleId/email populated by OAuth.
 * Phase 1: seeded with a single dummy user.
 */
@Document(collection = "users")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserDocument {

  @Id private String id;

  @Indexed(unique = true)
  private String googleId;

  @Indexed(unique = true)
  private String email;

  private String firstName;
  private String lastName;
  private String avatarUrl;

  private UserSettingsDocument settings;

  @CreatedDate private Instant createdAt;

  @LastModifiedDate private Instant updatedAt;

  /** Returns true when this document represents the public demo account. */
  @JsonProperty("demo")
  public boolean isDemo() {
    return AuthConstants.DEMO_GOOGLE_ID.equals(googleId);
  }
}
