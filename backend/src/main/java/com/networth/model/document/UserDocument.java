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
}
