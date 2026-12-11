package com.networth.controller;

import com.networth.exception.ResourceNotFoundException;
import com.networth.model.document.CasImportResult;
import com.networth.model.document.FinancialProfileDocument;
import com.networth.model.document.MutualFundTransactionDocument;
import com.networth.repository.FinancialProfileRepository;
import com.networth.repository.MutualFundTransactionRepository;
import com.networth.security.AuthConstants;
import com.networth.security.DemoActionGuard;
import com.networth.service.CasImportService;
import com.networth.service.NavRefreshScheduler;
import com.networth.service.NavRefreshScheduler.NavRefreshResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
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

  private final CasImportService casImportService;
  private final MutualFundTransactionRepository transactionRepository;
  private final NavRefreshScheduler navRefreshScheduler;
  private final FinancialProfileRepository financialProfileRepository;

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
    DemoActionGuard.rejectIfDemo(req, "CAS import and NAV refresh are disabled in demo mode");
    if (file.isEmpty()) {
      return ResponseEntity.badRequest().body(Map.of("message", "File is empty"));
    }

    try {
      CasImportResult result = casImportService.importCas(uid(req), file, password);
      return ResponseEntity.ok(result);
    } catch (CasImportService.CasParseException e) {
      return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
    } catch (IOException e) {
      return ResponseEntity.internalServerError()
          .body(Map.of("message", "Failed to read uploaded file: " + e.getMessage()));
    }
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
    DemoActionGuard.rejectIfDemo(req, "CAS import and NAV refresh are disabled in demo mode");
    NavRefreshResult result = navRefreshScheduler.refreshForUser(uid(req));
    return ResponseEntity.ok(result);
  }
}
