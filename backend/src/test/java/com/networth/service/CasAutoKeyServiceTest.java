package com.networth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.networth.exception.ResourceNotFoundException;
import com.networth.model.document.CasAutoKeyDocument;
import com.networth.repository.CasAutoKeyRepository;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class CasAutoKeyServiceTest {

  private final CasAutoKeyRepository repository = mock(CasAutoKeyRepository.class);
  private final Map<String, CasAutoKeyDocument> store = new HashMap<>();
  private final CasAutoKeyService service = new CasAutoKeyService(repository);

  @BeforeEach
  void setUp() {
    store.clear();
    when(repository.save(any(CasAutoKeyDocument.class)))
        .thenAnswer(
            invocation -> {
              CasAutoKeyDocument document = invocation.getArgument(0);
              document.setId("cas-key-" + document.getKeyId());
              store.put(document.getKeyId(), document);
              return document;
            });
    when(repository.findByKeyId(anyString()))
        .thenAnswer(
            invocation ->
                Optional.ofNullable(store.get(invocation.getArgument(0))));
  }

  @Test
  void createsScopedTokenAndVerifiesItRecordingLastUsedAt() {
    CasAutoKeyService.CreatedKey created = service.create("user-1", "My GAS pipeline");

    assertTrue(created.plaintextKey().matches("nwc_[0-9a-f]{32}\\.[A-Za-z0-9_-]+"));
    String keyId = created.plaintextKey().split("\\.", 2)[0];
    CasAutoKeyDocument stored = store.get(keyId);
    assertNotNull(stored);
    assertEquals("user-1", stored.getUserId());
    assertEquals("My GAS pipeline", stored.getLabel());
    // Only the SHA-256 hash of the secret is persisted, never the plaintext or keyId+secret.
    assertNotEquals(created.plaintextKey(), stored.getSecretHash());
    assertFalse(stored.getSecretHash().contains(created.plaintextKey().split("\\.", 2)[1]));
    assertNull(stored.getLastUsedAt());

    CasAutoKeyService.VerifiedCasKey verified = service.verify(created.plaintextKey());

    assertEquals("user-1", verified.userId());
    assertEquals(keyId, verified.keyId());
    assertNotNull(store.get(keyId).getLastUsedAt());
  }

  @Test
  void blankLabelIsRejected() {
    assertThrows(IllegalArgumentException.class, () -> service.create("user-1", "  "));
    assertThrows(IllegalArgumentException.class, () -> service.create("user-1", null));
  }

  @Test
  void tamperedTokenIsRejected() {
    CasAutoKeyService.CreatedKey created = service.create("user-1", "label");
    String keyId = created.plaintextKey().split("\\.", 2)[0];

    assertThrows(
        CasAutoKeyService.InvalidCasAutoKeyException.class,
        () -> service.verify(keyId + ".wrongSecretPayload"));
  }

  @Test
  void unknownOrMalformedTokensAreRejected() {
    assertThrows(
        CasAutoKeyService.InvalidCasAutoKeyException.class, () -> service.verify(null));
    assertThrows(
        CasAutoKeyService.InvalidCasAutoKeyException.class, () -> service.verify("no-dot-here"));
    assertThrows(
        CasAutoKeyService.InvalidCasAutoKeyException.class, () -> service.verify("nwc_000000"));
    assertThrows(
        CasAutoKeyService.InvalidCasAutoKeyException.class,
        () -> service.verify("nwc_" + "0".repeat(32) + ".unknown"));
  }

  @Test
  void revokedTokenIsRejectedAndCannotBeVerified() {
    CasAutoKeyService.CreatedKey created = service.create("user-1", "label");
    when(repository.findByIdAndUserId(created.key().getId(), "user-1"))
        .thenReturn(Optional.of(created.key()));

    service.revoke("user-1", created.key().getId());
    assertNotNull(store.get(created.key().getKeyId()).getRevokedAt());

    assertThrows(
        CasAutoKeyService.InvalidCasAutoKeyException.class,
        () -> service.verify(created.plaintextKey()));
  }

  @Test
  void revokeIsIdempotentAndMissingKeyThrows() {
    CasAutoKeyService.CreatedKey created = service.create("user-1", "label");
    when(repository.findByIdAndUserId(created.key().getId(), "user-1"))
        .thenReturn(Optional.of(created.key()));

    service.revoke("user-1", created.key().getId());
    service.revoke("user-1", created.key().getId());
    // create (1) + first revoke (1); the second revoke must not persist again.
    verify(repository, times(2)).save(any(CasAutoKeyDocument.class));

    when(repository.findByIdAndUserId("missing-id", "user-1")).thenReturn(Optional.empty());
    assertThrows(
        ResourceNotFoundException.class, () -> service.revoke("user-1", "missing-id"));
    assertThrows(
        ResourceNotFoundException.class, () -> service.deleteRevoked("user-1", "missing-id"));
  }

  @Test
  void deleteRevokedOnlyRemovesRevokedTokens() {
    CasAutoKeyService.CreatedKey revoked = service.create("user-1", "label");
    when(repository.findByIdAndUserId(revoked.key().getId(), "user-1"))
        .thenReturn(Optional.of(revoked.key()));
    service.revoke("user-1", revoked.key().getId());

    service.deleteRevoked("user-1", revoked.key().getId());
    verify(repository).delete(revoked.key());

    CasAutoKeyService.CreatedKey active = service.create("user-1", "active");
    when(repository.findByIdAndUserId(active.key().getId(), "user-1"))
        .thenReturn(Optional.of(active.key()));

    assertThrows(
        IllegalArgumentException.class,
        () -> service.deleteRevoked("user-1", active.key().getId()));
    verify(repository, never()).delete(active.key());
  }
}