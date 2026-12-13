package com.networth.repository;

import com.networth.model.document.ZerodhaCredentialDocument;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

/** Persistence for per-user Zerodha credentials. */
public interface ZerodhaCredentialRepository
    extends MongoRepository<ZerodhaCredentialDocument, String> {
  /** Finds the credentials stored for a user. */
  Optional<ZerodhaCredentialDocument> findByUserId(String userId);

  /** Deletes the credentials stored for a user. */
  void deleteByUserId(String userId);
}
