package com.networth.controller;

import com.networth.model.GoalSettingsRequest;
import com.networth.model.document.AssetEntry;
import com.networth.model.document.ExpenseEntry;
import com.networth.model.document.FinancialProfileDocument;
import com.networth.model.document.GoalEntry;
import com.networth.model.document.IncomeEntry;
import com.networth.model.document.InvestmentEntry;
import com.networth.model.document.LiabilityEntry;
import com.networth.security.AuthConstants;
import com.networth.service.ProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Exposes CRUD endpoints for the financial profile and its entries. */
@RestController
@RequestMapping("/api/profile")
@RequiredArgsConstructor
@Tag(name = "Financial Profile")
public class ProfileController {

  private final ProfileService profileService;

  private String uid(HttpServletRequest req) {
    return (String) req.getAttribute(AuthConstants.CURRENT_USER_ID_ATTR);
  }

  // ─── Profile ─────────────────────────────────────────────────────────────

  /** Returns the full financial profile for the authenticated user. */
  @GetMapping
  @Operation(operationId = "getFinancialProfile", summary = "Get full financial profile")
  public ResponseEntity<FinancialProfileDocument> getProfile(HttpServletRequest req) {
    return ResponseEntity.ok(profileService.getOrCreate(uid(req)));
  }

  // ─── Investments ─────────────────────────────────────────────────────────

  /** Adds an investment to the authenticated user's profile. */
  @PostMapping("/investments")
  @Operation(operationId = "createInvestment", summary = "Add an investment")
  public ResponseEntity<FinancialProfileDocument> addInvestment(
      HttpServletRequest req, @RequestBody InvestmentEntry body) {
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(profileService.addInvestment(uid(req), body));
  }

  /** Updates an investment in the authenticated user's profile. */
  @PutMapping("/investments/{id}")
  @Operation(operationId = "updateInvestment", summary = "Update an investment")
  public ResponseEntity<FinancialProfileDocument> updateInvestment(
      HttpServletRequest req, @PathVariable String id, @RequestBody InvestmentEntry body) {
    return ResponseEntity.ok(profileService.updateInvestment(uid(req), id, body));
  }

  /** Deletes an investment from the authenticated user's profile. */
  @DeleteMapping("/investments/{id}")
  @Operation(operationId = "deleteInvestment", summary = "Delete an investment")
  public ResponseEntity<FinancialProfileDocument> deleteInvestment(
      HttpServletRequest req, @PathVariable String id) {
    return ResponseEntity.ok(profileService.deleteInvestment(uid(req), id));
  }

  // ─── Assets ──────────────────────────────────────────────────────────────

  /** Adds an asset to the authenticated user's profile. */
  @PostMapping("/assets")
  @Operation(operationId = "createAsset", summary = "Add an asset")
  public ResponseEntity<FinancialProfileDocument> addAsset(
      HttpServletRequest req, @RequestBody AssetEntry body) {
    return ResponseEntity.status(HttpStatus.CREATED).body(profileService.addAsset(uid(req), body));
  }

  /** Updates an asset in the authenticated user's profile. */
  @PutMapping("/assets/{id}")
  @Operation(operationId = "updateAsset", summary = "Update an asset")
  public ResponseEntity<FinancialProfileDocument> updateAsset(
      HttpServletRequest req, @PathVariable String id, @RequestBody AssetEntry body) {
    return ResponseEntity.ok(profileService.updateAsset(uid(req), id, body));
  }

  /** Deletes an asset from the authenticated user's profile. */
  @DeleteMapping("/assets/{id}")
  @Operation(operationId = "deleteAsset", summary = "Delete an asset")
  public ResponseEntity<FinancialProfileDocument> deleteAsset(
      HttpServletRequest req, @PathVariable String id) {
    return ResponseEntity.ok(profileService.deleteAsset(uid(req), id));
  }

  // ─── Liabilities ─────────────────────────────────────────────────────────

  /** Adds a liability to the authenticated user's profile. */
  @PostMapping("/liabilities")
  @Operation(operationId = "createLiability", summary = "Add a liability")
  public ResponseEntity<FinancialProfileDocument> addLiability(
      HttpServletRequest req, @RequestBody LiabilityEntry body) {
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(profileService.addLiability(uid(req), body));
  }

  /** Updates a liability in the authenticated user's profile. */
  @PutMapping("/liabilities/{id}")
  @Operation(operationId = "updateLiability", summary = "Update a liability")
  public ResponseEntity<FinancialProfileDocument> updateLiability(
      HttpServletRequest req, @PathVariable String id, @RequestBody LiabilityEntry body) {
    return ResponseEntity.ok(profileService.updateLiability(uid(req), id, body));
  }

  /** Deletes a liability from the authenticated user's profile. */
  @DeleteMapping("/liabilities/{id}")
  @Operation(operationId = "deleteLiability", summary = "Delete a liability")
  public ResponseEntity<FinancialProfileDocument> deleteLiability(
      HttpServletRequest req, @PathVariable String id) {
    return ResponseEntity.ok(profileService.deleteLiability(uid(req), id));
  }

  // ─── Incomes ─────────────────────────────────────────────────────────────

  /** Adds an income source to the authenticated user's profile. */
  @PostMapping("/incomes")
  @Operation(operationId = "createIncome", summary = "Add an income source")
  public ResponseEntity<FinancialProfileDocument> addIncome(
      HttpServletRequest req, @RequestBody IncomeEntry body) {
    return ResponseEntity.status(HttpStatus.CREATED).body(profileService.addIncome(uid(req), body));
  }

  /** Updates an income source in the authenticated user's profile. */
  @PutMapping("/incomes/{id}")
  @Operation(operationId = "updateIncome", summary = "Update an income source")
  public ResponseEntity<FinancialProfileDocument> updateIncome(
      HttpServletRequest req, @PathVariable String id, @RequestBody IncomeEntry body) {
    return ResponseEntity.ok(profileService.updateIncome(uid(req), id, body));
  }

  /** Deletes an income source from the authenticated user's profile. */
  @DeleteMapping("/incomes/{id}")
  @Operation(operationId = "deleteIncome", summary = "Delete an income source")
  public ResponseEntity<FinancialProfileDocument> deleteIncome(
      HttpServletRequest req, @PathVariable String id) {
    return ResponseEntity.ok(profileService.deleteIncome(uid(req), id));
  }

  // ─── Expenses ────────────────────────────────────────────────────────────

  /** Adds an expense to the authenticated user's profile. */
  @PostMapping("/expenses")
  @Operation(operationId = "createExpense", summary = "Add an expense")
  public ResponseEntity<FinancialProfileDocument> addExpense(
      HttpServletRequest req, @RequestBody ExpenseEntry body) {
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(profileService.addExpense(uid(req), body));
  }

  /** Updates an expense in the authenticated user's profile. */
  @PutMapping("/expenses/{id}")
  @Operation(operationId = "updateExpense", summary = "Update an expense")
  public ResponseEntity<FinancialProfileDocument> updateExpense(
      HttpServletRequest req, @PathVariable String id, @RequestBody ExpenseEntry body) {
    return ResponseEntity.ok(profileService.updateExpense(uid(req), id, body));
  }

  /** Deletes an expense from the authenticated user's profile. */
  @DeleteMapping("/expenses/{id}")
  @Operation(operationId = "deleteExpense", summary = "Delete an expense")
  public ResponseEntity<FinancialProfileDocument> deleteExpense(
      HttpServletRequest req, @PathVariable String id) {
    return ResponseEntity.ok(profileService.deleteExpense(uid(req), id));
  }

  // ─── Goals ─────────────────────────────────────────────────────────────

  /** Adds a goal to the authenticated user's profile. */
  @PostMapping("/goals")
  @Operation(operationId = "createGoal", summary = "Add a goal")
  public ResponseEntity<FinancialProfileDocument> addGoal(
      HttpServletRequest req, @RequestBody GoalEntry body) {
    return ResponseEntity.status(HttpStatus.CREATED).body(profileService.addGoal(uid(req), body));
  }

  /** Updates a goal in the authenticated user's profile. */
  @PutMapping("/goals/{id}")
  @Operation(operationId = "updateGoal", summary = "Update a goal")
  public ResponseEntity<FinancialProfileDocument> updateGoal(
      HttpServletRequest req, @PathVariable String id, @RequestBody GoalEntry body) {
    return ResponseEntity.ok(profileService.updateGoal(uid(req), id, body));
  }

  /** Deletes a goal from the authenticated user's profile. */
  @DeleteMapping("/goals/{id}")
  @Operation(operationId = "deleteGoal", summary = "Delete a goal")
  public ResponseEntity<Void> deleteGoal(HttpServletRequest req, @PathVariable String id) {
    profileService.deleteGoal(uid(req), id);
    return ResponseEntity.noContent().build();
  }

  /** Updates the profile-level goal auto-assign toggle (Issue #37). */
  @PutMapping("/goals/settings")
  @Operation(operationId = "updateGoalSettings", summary = "Update goal settings")
  public ResponseEntity<FinancialProfileDocument> updateGoalSettings(
      HttpServletRequest req, @RequestBody GoalSettingsRequest body) {
    // A literal JSON `null` body deserializes to `body == null`; funnel it to
    // updateGoalSettings' IllegalArgumentException → HTTP 400 instead of NPE → 500.
    return ResponseEntity.ok(
        profileService.updateGoalSettings(
            uid(req), body != null ? body.getAutoAssignGoals() : null));
  }

  /** Maps goal validation failures to HTTP 400 {@code {"error": "..."}}. */
  @ExceptionHandler(IllegalArgumentException.class)
  public ResponseEntity<Map<String, String>> invalidGoal(IllegalArgumentException ex) {
    return ResponseEntity.badRequest()
        .body(Map.of("error", ex.getMessage() != null ? ex.getMessage() : "Invalid request"));
  }
}
