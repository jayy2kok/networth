package com.networth.repository;

import com.networth.model.document.UserDocument;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

/** Persistence for application users. */
public interface UserRepository extends MongoRepository<UserDocument, String> {
  /** Finds a user by Google account id. */
  Optional<UserDocument> findByGoogleId(String googleId);

  /** Finds a user by email address. */
  Optional<UserDocument> findByEmail(String email);
}
