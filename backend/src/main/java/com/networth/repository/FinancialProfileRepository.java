package com.networth.repository;

import com.networth.model.document.FinancialProfileDocument;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

/** Persistence for financial profiles keyed by user id. */
public interface FinancialProfileRepository
    extends MongoRepository<FinancialProfileDocument, String> {
  /** Finds the profile belonging to a user. */
  Optional<FinancialProfileDocument> findByUserId(String userId);

  /** Deletes the profile belonging to a user. */
  void deleteByUserId(String userId);
}
