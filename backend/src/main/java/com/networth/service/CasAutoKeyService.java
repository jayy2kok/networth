package com.networth.service;

import com.networth.exception.ResourceNotFoundException;
import com.networth.model.document.CasAutoKeyDocument;
import com.networth.repository.CasAutoKeyRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Creates, lists, revokes, deletes, and verifies scoped CAS auto-import tokens. A token is {@code
 * nwc_<keyId>.<secret>}; only the SHA-256 hash of the secret is stored and the plaintext is
 * returned exactly once at creation. Keys have no expiry and remain valid until revoked.
 */
@Service
@RequiredArgsConstructor
public class CasAutoKeyService {

  private static final String TOKEN_PREFIX = "nwc_";
  private static final SecureRandom RANDOM = new SecureRandom();

  private final CasAutoKeyRepository repository;

  /** Creates a CAS auto-import token and returns it with its one-time plaintext value. */
  public CreatedKey create(String userId, String label) {
    if (label == null || label.isBlank()) {
      throw new IllegalArgumentException("label is required");
    }
    String keyId = TOKEN_PREFIX + randomHex(16);
    byte[] secretBytes = new byte[32];
    RANDOM.nextBytes(secretBytes);
    String secret = Base64.getUrlEncoder().withoutPadding().encodeToString(secretBytes);
    String plaintextKey = keyId + "." + secret;

    CasAutoKeyDocument document =
        repository.save(
            CasAutoKeyDocument.builder()
                .keyId(keyId)
                .secretHash(sha256(secret))
                .userId(userId)
                .label(label.trim())
                .build());
    return new CreatedKey(document, plaintextKey);
  }

  /** Lists a user's CAS auto-import tokens (metadata only, never the secret). */
  public List<CasAutoKeyDocument> list(String userId) {
    return repository.findByUserIdOrderByCreatedAtDesc(userId);
  }

  /** Revokes a user's CAS auto-import token. */
  public void revoke(String userId, String id) {
    CasAutoKeyDocument key =
        repository
            .findByIdAndUserId(id, userId)
            .orElseThrow(() -> new ResourceNotFoundException("CAS auto-import token not found"));
    if (key.getRevokedAt() == null) {
      key.setRevokedAt(Instant.now());
      repository.save(key);
    }
  }

  /** Permanently removes a revoked token so stale entries do not accumulate in the list. */
  public void deleteRevoked(String userId, String id) {
    CasAutoKeyDocument key =
        repository
            .findByIdAndUserId(id, userId)
            .orElseThrow(() -> new ResourceNotFoundException("CAS auto-import token not found"));
    if (key.getRevokedAt() == null) {
      throw new IllegalArgumentException("Revoke the token before deleting it.");
    }
    repository.delete(key);
  }

  /** Verifies a plaintext token and records its latest use, returning the owner identity. */
  public VerifiedCasKey verify(String plaintextKey) {
    String[] parts = plaintextKey == null ? new String[0] : plaintextKey.split("\\.", 2);
    if (parts.length != 2) {
      throw new InvalidCasAutoKeyException();
    }
    CasAutoKeyDocument key =
        repository.findByKeyId(parts[0]).orElseThrow(InvalidCasAutoKeyException::new);
    if (key.getRevokedAt() != null
        || !MessageDigest.isEqual(
            key.getSecretHash().getBytes(StandardCharsets.US_ASCII),
            sha256(parts[1]).getBytes(StandardCharsets.US_ASCII))) {
      throw new InvalidCasAutoKeyException();
    }
    key.setLastUsedAt(Instant.now());
    repository.save(key);
    return new VerifiedCasKey(key.getUserId(), key.getKeyId());
  }

  private static String randomHex(int byteCount) {
    byte[] bytes = new byte[byteCount];
    RANDOM.nextBytes(bytes);
    return HexFormat.of().formatHex(bytes);
  }

  private static String sha256(String value) {
    try {
      return Base64.getUrlEncoder()
          .withoutPadding()
          .encodeToString(
              MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException exception) {
      throw new IllegalStateException("SHA-256 is unavailable", exception);
    }
  }

  /** A newly created token and its one-time plaintext value. */
  public record CreatedKey(CasAutoKeyDocument key, String plaintextKey) {}

  /** Claimed identity of a verified CAS auto-import token. */
  public record VerifiedCasKey(String userId, String keyId) {}

  /** Signals that a CAS auto-import token is missing, invalid, or revoked. */
  public static class InvalidCasAutoKeyException extends RuntimeException {}
}