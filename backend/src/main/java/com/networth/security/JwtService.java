package com.networth.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Creates and validates the HMAC-SHA256 JWTs used for API authentication. Tokens carry the MongoDB
 * user id in {@code sub} and the user's email claim.
 */
@Service
public class JwtService {

  private final SecretKey signingKey;
  private final long expirationMillis;

  /** Creates the service with the signing secret and token lifetime. */
  public JwtService(
      @Value("${app.jwt.secret}") String secret,
      @Value("${app.jwt.expiration-ms:86400000}") long expirationMillis) {
    this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    this.expirationMillis = expirationMillis;
  }

  /** Issues a signed token for the given user. */
  public String generateToken(String userId, String email) {
    return generateToken(userId, email, false);
  }

  /** Issues a signed token for the given user, flagging demo sessions with a {@code demo} claim. */
  public String generateToken(String userId, String email, boolean demo) {
    Instant issuedAt = Instant.now();
    return Jwts.builder()
        .subject(userId)
        .claim("email", email)
        .claim("demo", demo)
        .issuedAt(Date.from(issuedAt))
        .expiration(Date.from(issuedAt.plusMillis(expirationMillis)))
        .signWith(signingKey, Jwts.SIG.HS256)
        .compact();
  }

  /** Returns the authenticated identity when the token is valid, otherwise empty. */
  public Optional<JwtPrincipal> validate(String token) {
    try {
      Claims claims =
          Jwts.parser().verifyWith(signingKey).build().parseSignedClaims(token).getPayload();
      String userId = claims.getSubject();
      if (userId == null || userId.isBlank()) {
        return Optional.empty();
      }
      boolean demo = Boolean.TRUE.equals(claims.get("demo", Boolean.class));
      return Optional.of(new JwtPrincipal(userId, claims.get("email", String.class), demo));
    } catch (JwtException | IllegalArgumentException exception) {
      return Optional.empty();
    }
  }

  /** Authenticated identity carried by a validated JWT. */
  public record JwtPrincipal(String userId, String email, boolean demo) {

    /** Creates a non-demo principal for callers that do not track the demo flag. */
    public JwtPrincipal(String userId, String email) {
      this(userId, email, false);
    }
  }
}
