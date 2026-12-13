package com.networth.repository;

import com.networth.model.document.CasImportRateLimitDocument;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

/** Persistence for per-user CAS import rate limits. */
public interface CasImportRateLimitRepository
    extends MongoRepository<CasImportRateLimitDocument, String> {

  /** Returns the rate-limit state for a user, if recorded yet. */
  Optional<CasImportRateLimitDocument> findByUserId(String userId);

  /** Removes all rate-limit state for a user. */
  void deleteByUserId(String userId);
}