package com.networth.controller;

import com.networth.calculator.CalculatorCatalogueResponse;
import com.networth.calculator.CalculatorExecuteRequest;
import com.networth.calculator.CalculatorExecution;
import com.networth.calculator.CalculatorInfo;
import com.networth.service.PublicApiRateLimiter;
import com.networth.service.PublicCalculatorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * Unauthenticated public calculator surface (Issue #35, PUB-3/4/5). Served at the versioned
 * {@code /api/v1/calculators[...]} paths and the maintained aliases under {@code /api/calculators}
 * (PUB-7). All endpoints are rate limited per client IP (PUB-6); the aliases simply re-route to the
 * same handlers so only the v1 shape is ever returned.
 */
@RestController
@RequiredArgsConstructor
@Tag(name = "Public Calculators")
public class PublicCalculatorController {

  private final PublicCalculatorService calculatorService;
  private final PublicApiRateLimiter rateLimiter;

  private void checkRateLimit(HttpServletRequest request) {
    rateLimiter.check(clientIp(request));
  }

  /** Lists every registered calculator, sorted by category (PUB-3). */
  @GetMapping({"/api/v1/calculators", "/api/calculators"})
  @Operation(
      operationId = "listCalculators",
      summary = "List all public calculators",
      description = "Unauthenticated catalogue of every registered calculator, sorted by category.")
  public CalculatorCatalogueResponse list(HttpServletRequest request) {
    checkRateLimit(request);
    return new CalculatorCatalogueResponse(calculatorService.list());
  }

  /** Returns a single calculator definition with its input schema (PUB-4). */
  @GetMapping({"/api/v1/calculators/{id}", "/api/calculators/{id}"})
  @Operation(
      operationId = "getCalculator",
      summary = "Get one calculator's definition",
      description = "Returns the calculator's metadata, input schema, defaults and assumptions.")
  public CalculatorInfo get(@PathVariable String id, HttpServletRequest request) {
    checkRateLimit(request);
    return calculatorService.get(id);
  }

  /** Executes a calculator against validated inputs and returns the result (PUB-5). */
  @PostMapping({"/api/v1/calculators/{id}", "/api/calculators/{id}"})
  @Operation(
      operationId = "executeCalculator",
      summary = "Execute a calculator",
      description =
          "Validates the inputs against the calculator's schema, computes and returns the result.")
  public CalculatorExecution execute(
      @PathVariable String id,
      @Valid @RequestBody CalculatorExecuteRequest body,
      HttpServletRequest request) {
    checkRateLimit(request);
    return calculatorService.execute(id, body.inputs());
  }

  /**
   * Effective client IP: the last {@code X-Forwarded-For} entry when present, otherwise the remote
   * address. The reverse proxy (nginx) appends the actual client address to the right of any
   * client-supplied header values via {@code $proxy_add_x_forwarded_for}, so the last entry — not
   * the left-most, which a caller can fabricate — is the trusted address for the rate limit.
   */
  private String clientIp(HttpServletRequest request) {
    String forwarded = request.getHeader("X-Forwarded-For");
    if (forwarded != null && !forwarded.isBlank()) {
      String[] entries = forwarded.split(",");
      for (int i = entries.length - 1; i >= 0; i--) {
        String entry = entries[i].trim();
        if (!entry.isBlank()) {
          return entry;
        }
      }
    }
    return request.getRemoteAddr();
  }
}