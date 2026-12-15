package com.networth.service;

import com.networth.config.AnalyticsProperties;
import jakarta.annotation.PreDestroy;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

/**
 * Forwards opt-in user-activity events (logins, CAS imports, Zerodha syncs) to a self-hosted
 * Umami instance through its {@code /api/send} tracking API.
 *
 * <p>Fire-and-forget: delivery runs on a virtual thread with bounded timeouts and every failure is
 * swallowed, so an analytics outage can never break the triggering request. Nothing is sent when
 * analytics are not configured (the default in dev and local runs).
 *
 * <p>Each user maps to a deterministic, pseudonymous {@code id} (Umami's {@code distinct_id}) UUID
 * derived from their userId, so repeat events from the same user chain across days without
 * revealing any identity. No email or financial data leaves the application.
 */
@Service
@Slf4j
public class AnalyticsEventService {

  private static final byte[] SESSION_NAMESPACE =
      "networth.analytics".getBytes(StandardCharsets.UTF_8);
  private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(5);

  // Umami's /api/send applies an isbot check to User-Agent and silently drops Java's default agent
  // with HTTP 200; send a standard browser User-Agent so server-side events are recorded.
  static final String TRACKER_USER_AGENT =
      "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) "
          + "Chrome/131.0.0.0 Safari/537.36";

  private final RestClient restClient;
  private final AnalyticsProperties properties;
  private final ExecutorService executor;

  /** Creates the service with a virtual-thread executor and bounded HTTP timeouts. */
  @Autowired
  public AnalyticsEventService(
      RestClient.Builder restClientBuilder, AnalyticsProperties properties) {
    this(
        restClientBuilder.clone().requestFactory(timeoutRequestFactory()),
        properties,
        Executors.newVirtualThreadPerTaskExecutor());
  }

  /** Package-private constructor allowing deterministic (synchronous) delivery in tests. */
  AnalyticsEventService(
      RestClient.Builder restClientBuilder,
      AnalyticsProperties properties,
      ExecutorService executor) {
    this.restClient = restClientBuilder.build();
    this.properties = properties;
    this.executor = executor;
  }

  private static SimpleClientHttpRequestFactory timeoutRequestFactory() {
    SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
    factory.setConnectTimeout(REQUEST_TIMEOUT);
    factory.setReadTimeout(REQUEST_TIMEOUT);
    return factory;
  }

  @PreDestroy
  void shutdown() {
    executor.shutdown();
  }

  /** Records a successful Google login. No-op when analytics are disabled. */
  public void trackLogin(String userId) {
    submit("login", userId);
  }

  /** Records a CAS import outcome (covers both the manual and automated import paths). */
  public void trackCasImport(String userId, boolean success) {
    submit(success ? "cas_import_completed" : "cas_import_failed", userId);
  }

  /** Records a Zerodha Kite sync outcome, excluding never-attempted (unconfigured) syncs. */
  public void trackZerodhaSync(String userId, boolean success) {
    submit(success ? "zerodha_sync_completed" : "zerodha_sync_failed", userId);
  }

  private void submit(String name, String userId) {
    if (!properties.isEnabled() || userId == null || userId.isBlank()) {
      return;
    }
    String distinctId = stableSessionUuid(userId).toString();
    executor.execute(() -> send(name, distinctId));
  }

  private void send(String name, String distinctId) {
    try {
      Map<String, Object> eventPayload = new LinkedHashMap<>();
      eventPayload.put("website", properties.getWebsiteId().trim());
      String hostname = normalizeHostname(properties.getHostname());
      if (!hostname.isEmpty()) {
        eventPayload.put("hostname", hostname);
      }
      eventPayload.put("url", "/");
      eventPayload.put("id", distinctId);
      eventPayload.put("name", name);

      Map<String, Object> body = Map.of("type", "event", "payload", eventPayload);
      String baseUrl = properties.getUmamiUrl().trim().replaceAll("/+$", "");
      restClient
          .post()
          .uri(baseUrl + "/api/send")
          .header(HttpHeaders.USER_AGENT, TRACKER_USER_AGENT)
          .contentType(MediaType.APPLICATION_JSON)
          .body(body)
          .retrieve()
          .toBodilessEntity();
      log.debug("umami event '{}' delivered", name);
    } catch (Exception e) {
      log.debug("umami event '{}' not delivered: {}", name, e.getMessage());
    }
  }

  private static String normalizeHostname(String raw) {
    if (raw == null || raw.isBlank()) {
      return "";
    }
    String trimmed = raw.trim();
    try {
      URI uri = URI.create(trimmed.contains("://") ? trimmed : "https://" + trimmed);
      if (uri.getHost() != null && !uri.getHost().isBlank()) {
        return uri.getHost().toLowerCase(Locale.ROOT);
      }
    } catch (IllegalArgumentException ignored) {
      // Fall through to trimmed lowercase input if authority parsing fails.
    }
    return trimmed.toLowerCase(Locale.ROOT);
  }

  /**
   * Deterministic version-5-style UUID derived from a userId, so a user's events share one Umami
   * distinct_id across days without revealing the underlying identity.
   */
  private static UUID stableSessionUuid(String userId) {
    byte[] hash = sha256(SESSION_NAMESPACE, userId.getBytes(StandardCharsets.UTF_8));
    byte[] bytes = Arrays.copyOf(hash, 16);
    bytes[6] = (byte) ((bytes[6] & 0x0f) | 0x50); // version 5
    bytes[8] = (byte) ((bytes[8] & 0x3f) | 0x80); // IETF RFC 4122 variant
    long msb = 0L;
    long lsb = 0L;
    for (int i = 0; i < 8; i++) {
      msb = (msb << 8) | (bytes[i] & 0xffL);
    }
    for (int i = 8; i < 16; i++) {
      lsb = (lsb << 8) | (bytes[i] & 0xffL);
    }
    return new UUID(msb, lsb);
  }

  private static byte[] sha256(byte[] prefix, byte[] suffix) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      digest.update(prefix);
      return digest.digest(suffix);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 unavailable", e);
    }
  }
}