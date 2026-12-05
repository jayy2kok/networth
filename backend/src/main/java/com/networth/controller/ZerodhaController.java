package com.networth.controller;

import com.networth.security.AuthConstants;
import com.networth.service.ZerodhaService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Exposes Zerodha login and portfolio synchronization endpoints. */
@RestController
@RequestMapping("/api/zerodha")
@RequiredArgsConstructor
public class ZerodhaController {
  private final ZerodhaService service;

  /** Request body carrying a Zerodha request token. */
  public record SyncRequest(@NotBlank(message = "requestToken is required") String requestToken) {}

  /** Returns the Zerodha login URL for the configured API key. */
  @GetMapping("/login-url")
  public Map<String, Object> loginUrl() {
    return Map.of("configured", true, "loginUrl", service.getLoginUrl());
  }

  /** Synchronizes holdings from Zerodha into the financial profile. */
  @PostMapping("/sync")
  public ZerodhaService.SyncResult sync(
      HttpServletRequest request, @Valid @RequestBody SyncRequest body) {
    return service.syncPortfolio(
        (String) request.getAttribute(AuthConstants.CURRENT_USER_ID_ATTR), body.requestToken());
  }

  /** Maps Zerodha errors to an HTTP error response. */
  @ExceptionHandler(ZerodhaService.ZerodhaException.class)
  public ResponseEntity<Map<String, String>> handleZerodha(ZerodhaService.ZerodhaException e) {
    return ResponseEntity.status(e.getStatus()).body(Map.of("error", e.getMessage()));
  }
}
