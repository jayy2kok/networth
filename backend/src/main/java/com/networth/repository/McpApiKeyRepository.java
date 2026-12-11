package com.networth.repository;

import com.networth.model.document.McpApiKeyDocument;
import java.util.List;
import java.util.Optional;
import org.springframework.data.mongodb.repository.MongoRepository;

/** Persistence for MCP API keys. */
public interface McpApiKeyRepository extends MongoRepository<McpApiKeyDocument, String> {
  /** Lists a user's keys newest first. */
  List<McpApiKeyDocument> findByUserIdOrderByCreatedAtDesc(String userId);

  /** Finds a key by document id and owner. */
  Optional<McpApiKeyDocument> findByIdAndUserId(String id, String userId);

  /** Finds a key by its public key id. */
  Optional<McpApiKeyDocument> findByKeyId(String keyId);

  /** Deletes all MCP API keys for a user. */
  void deleteByUserId(String userId);
}
