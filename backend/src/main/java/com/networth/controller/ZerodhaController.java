package com.networth.controller;

import com.networth.security.AuthConstants;
import com.networth.security.DemoActionGuard;
import com.networth.service.ZerodhaService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.net.URI;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

/** Exposes Zerodha login, OAuth callback relay, and portfolio synchronization endpoints. */
@RestController
@RequestMapping("/api/zerodha")
public class ZerodhaController {
  private final ZerodhaService service;
  private final String defaultFrontendOrigin;
  private final Set<String> allowedFrontendOrigins;

  /** Creates the controller with its service and allowed frontend redirect origins. */
  public ZerodhaController(
      ZerodhaService service,
      @Value("${app.auth.frontend-url:http://localhost:5050}") String frontendUrl,
      @Value("${CORS_ALLOWED_ORIGINS:http://localhost:5050}") String allowedOrigins) {
    this.service = service;
    String normalizedDefault = normalizeOrigin(frontendUrl);
    this.defaultFrontendOrigin =
        normalizedDefault != null ? normalizedDefault : stripTrailingSlash(frontendUrl);
    Set<String> origins = new LinkedHashSet<>();
    if (!this.defaultFrontendOrigin.isBlank()) {
      origins.add(this.defaultFrontendOrigin);
    }
    if (allowedOrigins != null && !allowedOrigins.isBlank()) {
      Arrays.stream(allowedOrigins.split(","))
          .map(ZerodhaController::normalizeOrigin)
          .filter(origin -> origin != null)
          .forEach(origins::add);
    }
    this.allowedFrontendOrigins = Set.copyOf(origins);
  }

  /** Request body carrying a Zerodha request token. */
  public record SyncRequest(@NotBlank(message = "requestToken is required") String requestToken) {}

  /** Request body carrying the user's Zerodha Kite Connect credentials. */
  public record UpsertCredentialsRequest(
      @NotBlank(message = "apiKey is required") String apiKey,
      @NotBlank(message = "apiSecret is required") String apiSecret) {}

  /** Returns the Zerodha login URL for the user's stored API key. */
  @GetMapping("/login-url")
  public Map<String, Object> loginUrl(HttpServletRequest request) {
    DemoActionGuard.rejectIfDemo(request, "Zerodha sync is disabled in demo mode");
    return Map.of("configured", true, "loginUrl", service.getLoginUrl(userId(request)));
  }

  /** Returns whether the current user has stored Zerodha credentials (demo: unconfigured). */
  @GetMapping("/credentials")
  public ZerodhaService.CredentialStatus getCredentials(HttpServletRequest request) {
    if (Boolean.TRUE.equals(request.getAttribute(AuthConstants.IS_DEMO_USER_ATTR))) {
      return new ZerodhaService.CredentialStatus(false, null, null);
    }
    return service.getCredentialStatus(userId(request));
  }

  /** Saves (or replaces) the current user's encrypted Zerodha credentials. */
  @PutMapping("/credentials")
  public ZerodhaService.CredentialStatus saveCredentials(
      HttpServletRequest request, @Valid @RequestBody UpsertCredentialsRequest body) {
    DemoActionGuard.rejectIfDemo(
        request, "Zerodha credential management is disabled in demo mode");
    return service.saveCredentials(userId(request), body.apiKey(), body.apiSecret());
  }

  /** Deletes the current user's stored Zerodha credentials. */
  @DeleteMapping("/credentials")
  public ResponseEntity<Void> deleteCredentials(HttpServletRequest request) {
    DemoActionGuard.rejectIfDemo(
        request, "Zerodha credential management is disabled in demo mode");
    service.deleteCredentials(userId(request));
    return ResponseEntity.noContent().build();
  }

  private static String userId(HttpServletRequest request) {
    return (String) request.getAttribute(AuthConstants.CURRENT_USER_ID_ATTR);
  }

  /** Relays the Kite Connect redirect to an allowlisted frontend /investments route. */
  @GetMapping("/callback")
  public ResponseEntity<Void> callback(
      @RequestParam(name = "request_token", required = false) String requestToken,
      @RequestParam(name = "zerodha_state", required = false) String zerodhaState,
      @RequestParam(name = "zerodha_origin", required = false) String zerodhaOrigin,
      @RequestParam(name = "status", required = false) String status,
      @RequestParam(name = "action", required = false) String action) {
    String targetOrigin = resolveAllowedOrigin(zerodhaOrigin);
    UriComponentsBuilder builder =
        UriComponentsBuilder.fromUriString(targetOrigin).path("/investments");
    Map<String, String> queryVariables = new LinkedHashMap<>();
    addQueryParam(builder, queryVariables, "request_token", requestToken);
    addQueryParam(builder, queryVariables, "zerodha_state", zerodhaState);
    addQueryParam(builder, queryVariables, "status", status);
    addQueryParam(builder, queryVariables, "action", action);
    URI location = builder.encode().buildAndExpand(queryVariables).toUri();
    return ResponseEntity.status(HttpStatus.FOUND).location(location).build();
  }

  /** Synchronizes holdings from Zerodha into the financial profile. */
  @PostMapping("/sync")
  public ZerodhaService.SyncResult sync(
      HttpServletRequest request, @Valid @RequestBody SyncRequest body) {
    DemoActionGuard.rejectIfDemo(request, "Zerodha sync is disabled in demo mode");
    return service.syncPortfolio(
        (String) request.getAttribute(AuthConstants.CURRENT_USER_ID_ATTR), body.requestToken());
  }

  /** Maps Zerodha errors to an HTTP error response. */
  @ExceptionHandler(ZerodhaService.ZerodhaException.class)
  public ResponseEntity<Map<String, String>> handleZerodha(ZerodhaService.ZerodhaException e) {
    return ResponseEntity.status(e.getStatus()).body(Map.of("error", e.getMessage()));
  }

  private String resolveAllowedOrigin(String candidateOrigin) {
    String normalized = normalizeOrigin(candidateOrigin);
    if (normalized != null && allowedFrontendOrigins.contains(normalized)) {
      return normalized;
    }
    return defaultFrontendOrigin;
  }

  private static void addQueryParam(
      UriComponentsBuilder builder, Map<String, String> variables, String name, String value) {
    if (value != null && !value.isBlank()) {
      builder.queryParam(name, "{" + name + "}");
      variables.put(name, value);
    }
  }

  private static String normalizeOrigin(String raw) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    try {
      URI uri = URI.create(raw.trim());
      String scheme = uri.getScheme();
      String host = uri.getHost();
      if (scheme == null || host == null || host.isBlank()) {
        return null;
      }
      String lowerScheme = scheme.toLowerCase(Locale.ROOT);
      if (!lowerScheme.equals("http") && !lowerScheme.equals("https")) {
        return null;
      }
      String path = uri.getRawPath();
      if (uri.getRawUserInfo() != null
          || (path != null && !path.isEmpty() && !path.equals("/"))
          || uri.getRawQuery() != null
          || uri.getRawFragment() != null) {
        return null;
      }
      int port = uri.getPort();
      return lowerScheme
          + "://"
          + host.toLowerCase(Locale.ROOT)
          + (port != -1 ? ":" + port : "");
    } catch (IllegalArgumentException e) {
      return null;
    }
  }

  private static String stripTrailingSlash(String url) {
    if (url == null || url.isBlank()) {
      return "";
    }
    return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
  }
}
