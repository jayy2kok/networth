package com.networth.repository;

import com.networth.model.document.CasAutoKeyDocument;
import java.util.List;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

/** Persistence for scoped CAS auto-import tokens. */
public interface CasAutoKeyRepository extends MongoRepository<CasAutoKeyDocument, String> {

  /** Lists a user's tokens newest first. */
  List<CasAutoKeyDocument> findByUserIdOrderByCreatedAtDesc(String userId);

  /** Finds a token by document id and owner. */
  Optional<CasAutoKeyDocument> findByIdAndUserId(String id, String userId);

  /** Finds a token by its public key id. */
  Optional<CasAutoKeyDocument> findByKeyId(String keyId);

  /** Deletes all CAS auto-import tokens for a user. */
  void deleteByUserId(String userId);
}