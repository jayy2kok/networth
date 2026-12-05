package com.networth.controller;

import com.networth.model.DashboardSummary;
import com.networth.security.AuthConstants;
import com.networth.service.CalculationService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Serves the computed dashboard summary. GET /api/dashboard/summary — returns all calculated KPIs.
 */
@RestController
@RequestMapping("/api/dashboard")
@RequiredArgsConstructor
public class DashboardController {

  private final CalculationService calculationService;

  /** Returns the computed dashboard summary for the authenticated user. */
  @GetMapping("/summary")
  public ResponseEntity<DashboardSummary> getSummary(HttpServletRequest req) {
    String userId = (String) req.getAttribute(AuthConstants.CURRENT_USER_ID_ATTR);
    return ResponseEntity.ok(calculationService.calculate(userId));
  }
}
