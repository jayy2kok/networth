package com.networth.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * AES-256-GCM encryption at rest for per-user Zerodha credentials. Ciphertext format is
 * {@code v1:<base64(iv || ciphertext)>} with a fresh 12-byte SecureRandom IV per call and a
 * 128-bit authentication tag. The 256-bit key is SHA-256 of
 * {@code "zerodha-credentials-v1:" + app.crypto.secret}.
 */
@Service
public class CredentialCryptoService {

  private static final String VERSION_PREFIX = "v1:";
  private static final String KEY_DERIVATION_PREFIX = "zerodha-credentials-v1:";
  private static final String TRANSFORMATION = "AES/GCM/NoPadding";
  private static final int IV_LENGTH_BYTES = 12;
  private static final int AUTH_TAG_LENGTH_BITS = 128;

  private final byte[] key;
  private final SecureRandom secureRandom = new SecureRandom();

  /** Creates the service with the AES-256 key derived from {@code app.crypto.secret}. */
  public CredentialCryptoService(@Value("${app.crypto.secret}") String secret) {
    this.key = deriveKey(secret);
  }

  /** Signals an encryption/decryption or ciphertext-format failure. */
  public static class CredentialCryptoException extends RuntimeException {
    /** Creates the exception with a message and cause. */
    public CredentialCryptoException(String message, Throwable cause) {
      super(message, cause);
    }

    /** Creates the exception with a message. */
    public CredentialCryptoException(String message) {
      super(message);
    }
  }

  /** Encrypts {@code plaintext} to {@code v1:<base64(iv || ciphertext)>}. */
  public String encrypt(String plaintext) {
    byte[] iv = new byte[IV_LENGTH_BYTES];
    secureRandom.nextBytes(iv);
    try {
      Cipher cipher = Cipher.getInstance(TRANSFORMATION);
      cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(
          AUTH_TAG_LENGTH_BITS, iv));
      byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
      byte[] ivAndCiphertext = new byte[iv.length + ciphertext.length];
      System.arraycopy(iv, 0, ivAndCiphertext, 0, iv.length);
      System.arraycopy(ciphertext, 0, ivAndCiphertext, iv.length, ciphertext.length);
      return VERSION_PREFIX + Base64.getEncoder().encodeToString(ivAndCiphertext);
    } catch (GeneralSecurityException e) {
      throw new CredentialCryptoException("Zerodha credential encryption failed", e);
    }
  }

  /** Decrypts a {@code v1:...} ciphertext produced by {@link #encrypt}. */
  public String decrypt(String ciphertext) {
    if (ciphertext == null || !ciphertext.startsWith(VERSION_PREFIX)) {
      throw new CredentialCryptoException("Unsupported credential ciphertext format");
    }
    byte[] ivAndCiphertext;
    try {
      ivAndCiphertext = Base64.getDecoder().decode(ciphertext.substring(VERSION_PREFIX.length()));
    } catch (IllegalArgumentException e) {
      throw new CredentialCryptoException("Credential ciphertext is not valid Base64", e);
    }
    if (ivAndCiphertext.length <= IV_LENGTH_BYTES) {
      throw new CredentialCryptoException("Credential ciphertext is truncated");
    }
    byte[] iv = Arrays.copyOfRange(ivAndCiphertext, 0, IV_LENGTH_BYTES);
    byte[] encrypted = Arrays.copyOfRange(ivAndCiphertext, IV_LENGTH_BYTES,
        ivAndCiphertext.length);
    try {
      Cipher cipher = Cipher.getInstance(TRANSFORMATION);
      cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(
          AUTH_TAG_LENGTH_BITS, iv));
      return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
    } catch (GeneralSecurityException e) {
      throw new CredentialCryptoException("Zerodha credential decryption failed", e);
    }
  }

  private static byte[] deriveKey(String secret) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      return digest.digest((KEY_DERIVATION_PREFIX + secret).getBytes(StandardCharsets.UTF_8));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is unavailable in this JVM", e);
    }
  }
}
