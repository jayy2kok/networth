package com.networth.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class JwtServiceTest {

  private static final String SECRET = "test-secret-key-that-is-at-least-32-bytes-long!!";
  private static final String OTHER_SECRET = "a-completely-different-32-byte-secret-key!!!";

  private static JwtService service(long expirationMillis) {
    return new JwtService(SECRET, expirationMillis);
  }

  @Test
  void validTokenCarriesUserIdAndEmail() {
    String token = service(86_400_000).generateToken("user-1", "dev@networth.local");

    assertEquals(
        new JwtService.JwtPrincipal("user-1", "dev@networth.local"),
        service(86_400_000).validate(token).orElseThrow());
  }

  @Test
  void standardTokenIsNotMarkedAsDemo() {
    String token = service(86_400_000).generateToken("user-1", "dev@networth.local");

    assertFalse(service(86_400_000).validate(token).orElseThrow().demo());
  }

  @Test
  void demoTokenCarriesDemoFlag() {
    String token = service(86_400_000).generateToken("demo-id", "demo@networth.local", true);

    assertEquals(
        new JwtService.JwtPrincipal("demo-id", "demo@networth.local", true),
        service(86_400_000).validate(token).orElseThrow());
  }

  @Test
  void tamperedTokenIsRejected() {
    String token = service(86_400_000).generateToken("user-1", "dev@networth.local");

    assertTrue(service(86_400_000).validate(token + "tampered").isEmpty());
  }

  @Test
  void tokenSignedWithDifferentSecretIsRejected() {
    String token = service(86_400_000).generateToken("user-1", "dev@networth.local");

    assertTrue(new JwtService(OTHER_SECRET, 86_400_000).validate(token).isEmpty());
  }

  @Test
  void expiredTokenIsRejected() {
    String token = service(-1_000).generateToken("user-1", "dev@networth.local");

    assertTrue(service(86_400_000).validate(token).isEmpty());
  }

  @Test
  void nullOrBlankTokenIsRejected() {
    JwtService service = service(86_400_000);

    assertTrue(service.validate(null).isEmpty());
    assertTrue(service.validate("").isEmpty());
    assertTrue(service.validate("   ").isEmpty());
  }
}
