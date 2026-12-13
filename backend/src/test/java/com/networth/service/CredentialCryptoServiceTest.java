package com.networth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Base64;
import org.junit.jupiter.api.Test;

class CredentialCryptoServiceTest {
  private final CredentialCryptoService service =
      new CredentialCryptoService("test-encryption-secret");

  @Test
  void roundTripsPlaintext() {
    String plaintext = "kite-api-key-123";

    String ciphertext = service.encrypt(plaintext);

    assertTrue(ciphertext.startsWith("v1:"));
    assertFalse(ciphertext.contains(plaintext));
    assertEquals(plaintext, service.decrypt(ciphertext));
  }

  @Test
  void usesUniqueIvForEveryCall() {
    String plaintext = "same-secret";

    String first = service.encrypt(plaintext);
    String second = service.encrypt(plaintext);

    assertNotEquals(first, second);
    assertEquals(plaintext, service.decrypt(first));
    assertEquals(plaintext, service.decrypt(second));
  }

  @Test
  void rejectsUnsupportedPrefix() {
    assertThrows(
        CredentialCryptoService.CredentialCryptoException.class,
        () -> service.decrypt("v2:abcd"));
    assertThrows(
        CredentialCryptoService.CredentialCryptoException.class,
        () -> service.decrypt("not-a-ciphertext"));
    assertThrows(
        CredentialCryptoService.CredentialCryptoException.class,
        () -> service.decrypt(null));
  }

  @Test
  void rejectsTamperedCiphertext() {
    String ciphertext = service.encrypt("tamper-me");
    byte[] raw = Base64.getDecoder().decode(ciphertext.substring("v1:".length()));
    raw[raw.length - 1] ^= 0x01;
    String tampered = "v1:" + Base64.getEncoder().encodeToString(raw);

    assertThrows(
        CredentialCryptoService.CredentialCryptoException.class,
        () -> service.decrypt(tampered));
  }

  @Test
  void rejectsWrongKey() {
    CredentialCryptoService other = new CredentialCryptoService("a-different-secret");
    String ciphertext = service.encrypt("secret-value");

    assertThrows(
        CredentialCryptoService.CredentialCryptoException.class,
        () -> other.decrypt(ciphertext));
  }
}
