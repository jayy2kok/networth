package com.networth.controller;

import com.networth.exception.CasRateLimitException;
import com.networth.exception.CasSidecarUnavailableException;
import com.networth.exception.ResourceNotFoundException;
import com.networth.model.document.CasImportResult;
import com.networth.model.document.FinancialProfileDocument;
import com.networth.model.document.MutualFundTransactionDocument;
import com.networth.repository.FinancialProfileRepository;
import com.networth.repository.MutualFundTransactionRepository;
import com.networth.security.AuthConstants;
import com.networth.security.DemoActionGuard;
import com.networth.service.AnalyticsEventService;
import com.networth.service.CasImportService;
import com.networth.service.CasRateLimitService;
import com.networth.service.NavRefreshScheduler;
import com.networth.service.NavRefreshScheduler.NavRefreshResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Exposes mutual fund CAS import, transaction lookup, and NAV refresh endpoints. */
@RestController
@RequiredArgsConstructor
@Tag(name = "Mutual Funds")
public class CasImportController {

  private static final String DEMO_MESSAGE = "CAS import and NAV refresh are disabled in demo mode";

  private final CasImportService casImportService;
  private final MutualFundTransactionRepository transactionRepository;
  private final NavRefreshScheduler navRefreshScheduler;
  private final FinancialProfileRepository financialProfileRepository;
  private final CasRateLimitService casRateLimitService;
  private final AnalyticsEventService analyticsEventService;

  private String uid(HttpServletRequest req) {
    return (String) req.getAttribute(AuthConstants.CURRENT_USER_ID_ATTR);
  }

  // ─── POST /api/cas/import ────────────────────────────────────────────────

  /** Imports mutual fund holdings from an uploaded CAS PDF. */
  @PostMapping(value = "/api/cas/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @Operation(operationId = "importCAS", summary = "Import mutual fund holdings from CAS PDF")
  public ResponseEntity<?> importCas(
      HttpServletRequest req,
      @RequestPart("file") MultipartFile file,
      @RequestPart("password") String password) {
    return importCasInternal(req, file, password);
  }

  // ─── POST /api/cas/import/auto ───────────────────────────────────────────

  /**
   * Imports a CAS PDF with the same logic as the manual endpoint but accepts a scoped {@code
   * nwc_...} token (authenticated by {@link com.networth.security.CasImportTokenFilter} with
   * {@code ROLE_CAS_IMPORT}). Shares the per-user rate limit with the manual endpoint.
   */
  @PostMapping(value = "/api/cas/import/auto", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
  @Operation(
      operationId = "importCasAuto",
      summary = "Automated CAS PDF import via scoped token (e.g. Google Apps Script)")
  public ResponseEntity<?> importCasAuto(
      HttpServletRequest req,
      @RequestPart("file") MultipartFile file,
      @RequestPart("password") String password) {
    return importCasInternal(req, file, password);
  }

  // ─── GET /api/cas/import/status ──────────────────────────────────────────

  /** Returns the current user's CAS import cooldown and last-import status. */
  @GetMapping("/api/cas/import/status")
  @Operation(
      operationId = "getCasImportStatus",
      summary = "Get the current user's CAS import cooldown status")
  public CasRateLimitService.CasImportStatus getImportStatus(HttpServletRequest req) {
    return casRateLimitService.getStatus(uid(req));
  }

  private ResponseEntity<?> importCasInternal(
      HttpServletRequest req, MultipartFile file, String password) {
    DemoActionGuard.rejectIfDemo(req, DEMO_MESSAGE);
    if (file.isEmpty()) {
      return ResponseEntity.badRequest().body(Map.of("error", "File is empty"));
    }

    String userId = uid(req);
    // Serialize the whole acquire → parse → record flow per user so concurrent manual and
    // automated requests cannot bypass the shared rate limit.
    synchronized (casRateLimitService.lockFor(userId)) {
      try {
        casRateLimitService.checkOrAcquire(userId);
      } catch (CasRateLimitException e) {
        return tooManyRequests(e);
      }

      try {
        CasImportResult result = casImportService.importCas(userId, file, password);
        casRateLimitService.recordSuccess(userId);
        analyticsEventService.trackCasImport(userId, true);
        return ResponseEntity.ok(result);
      } catch (CasImportService.CasParseException e) {
        analyticsEventService.trackCasImport(userId, false);
        try {
          casRateLimitService.recordFailure(userId);
        } catch (CasRateLimitException rateLimit) {
          return tooManyRequests(rateLimit);
        }
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
      } catch (CasSidecarUnavailableException e) {
        // Sidecar outage (connectivity or 5xx): do not record a failure (keep the burst budget)
        // and do not consume the success cooldown. The caller may simply retry shortly.
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
            .body(Map.of("error", e.getMessage()));
      } catch (IOException e) {
        analyticsEventService.trackCasImport(userId, false);
        return ResponseEntity.internalServerError()
            .body(Map.of("error", "Failed to read uploaded file: " + e.getMessage()));
      }
    }
  }

  private ResponseEntity<Map<String, Object>> tooManyRequests(CasRateLimitException e) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("error", e.getMessage());
    body.put("retryAfterSeconds", e.getRetryAfterSeconds());
    body.put("nextAllowedAt", e.getNextAllowedAt());
    return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
        .header("Retry-After", String.valueOf(e.getRetryAfterSeconds()))
        .body(body);
  }

  // ─── GET /api/investments/{id}/transactions ──────────────────────────────

  /** Returns the transaction history for a mutual fund investment. */
  @GetMapping("/api/investments/{id}/transactions")
  @Operation(
      operationId = "getInvestmentTransactions",
      summary = "Get transaction history for a mutual fund investment")
  public ResponseEntity<List<MutualFundTransactionDocument>> getTransactions(
      HttpServletRequest req,
      @PathVariable String id,
      @RequestParam(required = false, defaultValue = "ALL") String type) {

    requireOwnedInvestment(uid(req), id);

    List<MutualFundTransactionDocument> txns;
    if ("ALL".equalsIgnoreCase(type)) {
      txns = transactionRepository.findByInvestmentIdOrderByDateDesc(id);
    } else {
      txns = transactionRepository.findByInvestmentIdAndTypeOrderByDateDesc(id, type.toUpperCase());
    }
    return ResponseEntity.ok(txns);
  }

  /** Rejects requests for investments that are not in the caller's profile. */
  private void requireOwnedInvestment(String userId, String investmentId) {
    FinancialProfileDocument profile =
        financialProfileRepository
            .findByUserId(userId)
            .orElseThrow(
                () ->
                    new ResourceNotFoundException(
                        "Financial profile not found for user: " + userId));
    boolean owned =
        profile.getInvestments().stream()
            .anyMatch(investment -> investmentId.equals(investment.getId()));
    if (!owned) {
      throw new ResourceNotFoundException("Investment not found: " + investmentId);
    }
  }

  // ─── POST /api/investments/refresh-nav ──────────────────────────────────

  /** Manually refreshes NAV data for all CAS-imported investments. */
  @PostMapping("/api/investments/refresh-nav")
  @Operation(
      operationId = "refreshNav",
      summary = "Manually trigger NAV refresh for all CAS-imported investments")
  public ResponseEntity<NavRefreshResult> refreshNav(HttpServletRequest req) {
    DemoActionGuard.rejectIfDemo(req, DEMO_MESSAGE);
    NavRefreshResult result = navRefreshScheduler.refreshForUser(uid(req));
    return ResponseEntity.ok(result);
  }
}