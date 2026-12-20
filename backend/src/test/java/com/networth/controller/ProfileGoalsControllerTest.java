package com.networth.controller;

import static org.hamcrest.Matchers.matchesRegex;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.networth.model.document.FinancialProfileDocument;
import com.networth.model.document.UserDocument;
import com.networth.model.document.UserSettingsDocument;
import com.networth.repository.FinancialProfileRepository;
import com.networth.repository.UserRepository;
import com.networth.security.JwtService;
import com.networth.service.CasImportService;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * End-to-end tests for the goals CRUD endpoints (Issue #34) against the full application context
 * with embedded MongoDB: auth (401), validation (400), owner scoping (404), and the full
 * lifecycle round-trip reflected in the profile and dashboard summary.
 */
@SpringBootTest(properties = "de.flapdoodle.mongodb.embedded.version=7.0.16")
@AutoConfigureMockMvc
class ProfileGoalsControllerTest {

  @Autowired private MockMvc mockMvc;

  @Autowired private UserRepository userRepository;

  @Autowired private FinancialProfileRepository profileRepository;

  @Autowired private JwtService jwtService;

  /** Replace the real CAS importer (which would call the casparser sidecar) with a mock. */
  @MockitoBean private CasImportService casImportService;

  @BeforeEach
  void clearUsers() {
    userRepository.deleteAll();
    profileRepository.deleteAll();
  }

  @Test
  void goalsEndpointsRequireAuthentication() throws Exception {
    mockMvc.perform(post("/api/profile/goals")).andExpect(status().isUnauthorized());
    mockMvc.perform(put("/api/profile/goals/any-id")).andExpect(status().isUnauthorized());
    mockMvc.perform(delete("/api/profile/goals/any-id")).andExpect(status().isUnauthorized());
    mockMvc
        .perform(put("/api/profile/goals/settings"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void createGoalReturnsCreatedWithServerGeneratedDefaults() throws Exception {
    String authorization = authorization(saveUser("google-goals-create", "create@example.com"));

    mockMvc
        .perform(
            post("/api/profile/goals")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content(validGoalJson(1000000, 250000, 24)))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.goals.length()").value(1))
        .andExpect(jsonPath("$.goals[0].id", matchesRegex("^[0-9a-f-]{36}$")))
        .andExpect(jsonPath("$.goals[0].name").value("New Car Downpayment"))
        .andExpect(jsonPath("$.goals[0].category").value("CAR"))
        .andExpect(jsonPath("$.goals[0].currency").value("INR"))
        .andExpect(jsonPath("$.goals[0].currentValue").value(250000.0))
        .andExpect(jsonPath("$.goals[0].targetAmountInr").value(1000000.0))
        .andExpect(jsonPath("$.goals[0].currentValueInr").value(250000.0))
        .andExpect(jsonPath("$.goals[0].createdAt").isNotEmpty());
  }

  @Test
  void createGoalDefaultsCurrencyToUserSettingsAndTrimmedNames() throws Exception {
    UserDocument user =
        saveUser("google-goals-currency", "currency@example.com");
    user.setSettings(
        UserSettingsDocument.builder().currencyCode("USD").expectedReturnRate(12.0).build());
    userRepository.save(user);
    String authorization = authorization(user);

    mockMvc
        .perform(
            post("/api/profile/goals")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"name\":\"  House Renovation  \",\"targetAmount\":50000,"
                        + "\"targetDate\":\"" + futureDate(36) + "\"}"))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.goals[0].name").value("House Renovation"))
        .andExpect(jsonPath("$.goals[0].category").value("CUSTOM"))
        .andExpect(jsonPath("$.goals[0].currency").value("USD"))
        .andExpect(jsonPath("$.goals[0].currentValue").value(0.0));
  }

  @Test
  void createGoalRejectsInvalidPayloadsWith400() throws Exception {
    String authorization = authorization(saveUser("google-goals-invalid", "invalid@example.com"));

    // Blank name.
    mockMvc
        .perform(
            post("/api/profile/goals")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"\",\"targetAmount\":1000,\"targetDate\":\""
                    + futureDate(12) + "\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("Goal name is required"));

    // Non-positive target.
    mockMvc
        .perform(
            post("/api/profile/goals")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"G\",\"targetAmount\":0,\"targetDate\":\""
                    + futureDate(12) + "\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("targetAmount must be a positive finite number"));

    // Missing target date.
    mockMvc
        .perform(
            post("/api/profile/goals")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"G\",\"targetAmount\":1000}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("targetDate is required"));

    // Past target date.
    mockMvc
        .perform(
            post("/api/profile/goals")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"G\",\"targetAmount\":1000,\"targetDate\":\""
                    + LocalDate.now().minusDays(1) + "\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("targetDate must be in the future"));

    // Unknown category.
    mockMvc
        .perform(
            post("/api/profile/goals")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"G\",\"category\":\"CRYPTO\",\"targetAmount\":1000,"
                    + "\"targetDate\":\"" + futureDate(12) + "\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("Invalid goal category: CRYPTO"));

    // Malformed JSON (unparseable date) falls through to the global handler, still 400 — the
    // response never leaks the Jackson/Java class names from the message.
    mockMvc
        .perform(
            post("/api/profile/goals")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"G\",\"targetAmount\":1000,\"targetDate\":\"not-a-date\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("Malformed request body"));

    // Name over 80 characters.
    mockMvc
        .perform(
            post("/api/profile/goals")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"name\":\""
                        + "x".repeat(81)
                        + "\",\"targetAmount\":1000,\"targetDate\":\""
                        + futureDate(12)
                        + "\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("Goal name must be at most 80 characters"));

    // Whitespace-only name.
    mockMvc
        .perform(
            post("/api/profile/goals")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"   \",\"targetAmount\":1000,\"targetDate\":\""
                    + futureDate(12) + "\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("Goal name is required"));

    // Notes over 500 characters.
    mockMvc
        .perform(
            post("/api/profile/goals")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"G\",\"targetAmount\":1000,\"notes\":\""
                    + "n".repeat(501)
                    + "\",\"targetDate\":\""
                    + futureDate(12) + "\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("Notes must be at most 500 characters"));

    // Target date equal to today is not in the future.
    mockMvc
        .perform(
            post("/api/profile/goals")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"G\",\"targetAmount\":1000,\"targetDate\":\""
                    + LocalDate.now() + "\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("targetDate must be in the future"));

    // Negative current value.
    mockMvc
        .perform(
            post("/api/profile/goals")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"name\":\"G\",\"targetAmount\":1000,\"currentValue\":-1,\"targetDate\":\""
                        + futureDate(12)
                        + "\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("currentValue must be a non-negative finite number"));

    // Infinity (1e999 overflows double) is rejected by the finite-number guard.
    mockMvc
        .perform(
            post("/api/profile/goals")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"G\",\"targetAmount\":1000,\"currentValue\":1e999,"
                    + "\"targetDate\":\"" + futureDate(12) + "\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("currentValue must be a non-negative finite number"));

    // Non-ISO currency codes.
    mockMvc
        .perform(
            post("/api/profile/goals")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"G\",\"targetAmount\":1000,\"currency\":\"INVALID\","
                    + "\"targetDate\":\"" + futureDate(12) + "\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("Currency must be a 3-letter ISO code"));
    mockMvc
        .perform(
            post("/api/profile/goals")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"G\",\"targetAmount\":1000,\"currency\":\"12\","
                    + "\"targetDate\":\"" + futureDate(12) + "\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("Currency must be a 3-letter ISO code"));
  }

  @Test
  void fullGoalLifecycleRoundTripReflectedInProfileAndDashboard() throws Exception {
    String authorization = authorization(saveUser("google-goals-roundtrip", "round@example.com"));

    // Create → 201 with generated id.
    String created =
        mockMvc
            .perform(
                post("/api/profile/goals")
                    .header(HttpHeaders.AUTHORIZATION, authorization)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(validGoalJson(800000, 352000, 24)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String goalId = JsonPath.read(created, "$.goals[0].id");

    // With no investments and auto-assign on, effective corpus is 0. Turn the toggle off so the
    // summary reads the goal's tracked current value (scenario: goal-only tracking).
    mockMvc
        .perform(
            put("/api/profile/goals/settings")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"autoAssignGoals\":false}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.autoAssignGoals").value(false));

    // GET /api/profile includes the goal.
    mockMvc
        .perform(get("/api/profile").header(HttpHeaders.AUTHORIZATION, authorization))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.goals.length()").value(1))
        .andExpect(jsonPath("$.goals[0].id").value(goalId))
        .andExpect(jsonPath("$.autoAssignGoals").value(false));

    // GET /api/dashboard/summary aggregates the goal.
    mockMvc
        .perform(get("/api/dashboard/summary").header(HttpHeaders.AUTHORIZATION, authorization))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.goalsSummary.total").value(1))
        .andExpect(jsonPath("$.goalsSummary.items[0].id").value(goalId))
        .andExpect(jsonPath("$.goalsSummary.items[0].fundedPct").value(44.0))
        .andExpect(jsonPath("$.goalsSummary.items[0].status").value("BEHIND"));

    // UPDATE → 200 with new values; server keeps the id.
    mockMvc
        .perform(
            put("/api/profile/goals/" + goalId)
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"name\":\"New Car Downpayment (Bigger)\",\"category\":\"CAR\","
                        + "\"targetAmount\":900000,\"currentValue\":500000,\"targetDate\":\""
                        + futureDate(36)
                        + "\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.goals[0].id").value(goalId))
        .andExpect(jsonPath("$.goals[0].name").value("New Car Downpayment (Bigger)"))
        .andExpect(jsonPath("$.goals[0].targetAmount").value(900000.0));

    // DELETE → 204, then the goal is gone from the profile.
    mockMvc
        .perform(
            delete("/api/profile/goals/" + goalId).header(HttpHeaders.AUTHORIZATION, authorization))
        .andExpect(status().isNoContent());
    mockMvc
        .perform(get("/api/profile").header(HttpHeaders.AUTHORIZATION, authorization))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.goals.length()").value(0));
  }

  @Test
  void putAndDeleteReturn404ForUnknownOrOwnedElsewhereIds() throws Exception {
    String authorization = authorization(saveUser("google-goals-404", "four@example.com"));
    String otherAuthorization =
        authorization(saveUser("google-goals-owner", "owner@example.com"));

    // Create a goal owned by the second user.
    String created =
        mockMvc
            .perform(
                post("/api/profile/goals")
                    .header(HttpHeaders.AUTHORIZATION, otherAuthorization)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(validGoalJson(100000, 0, 24)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String otherGoalId = JsonPath.read(created, "$.goals[0].id");

    // Unknown id.
    mockMvc
        .perform(
            put("/api/profile/goals/does-not-exist")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content(validGoalJson(100000, 0, 24)))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error").value("Goal not found: does-not-exist"));
    mockMvc
        .perform(
            delete("/api/profile/goals/does-not-exist")
                .header(HttpHeaders.AUTHORIZATION, authorization))
        .andExpect(status().isNotFound());

    // Another user's goal is invisible to this caller → 404.
    mockMvc
        .perform(
            put("/api/profile/goals/" + otherGoalId)
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content(validGoalJson(100000, 0, 24)))
        .andExpect(status().isNotFound());
    mockMvc
        .perform(
            delete("/api/profile/goals/" + otherGoalId)
                .header(HttpHeaders.AUTHORIZATION, authorization))
        .andExpect(status().isNotFound());
  }

  /** A legacy document with a null goals array must not crash on any goal mutation. */
  @Test
  void nullGoalsDocumentRemainsWritableAndMissingGoalsReturn404() throws Exception {
    UserDocument creator = saveUser("google-goals-null", "null@example.com");
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder().userId(creator.getId()).build();
    profile.setGoals(null);
    profileRepository.save(profile);
    String authorization = authorization(creator);

    // addGoal initializes the previously-null list.
    mockMvc
        .perform(
            post("/api/profile/goals")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content(validGoalJson(100000, 0, 24)))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.goals.length()").value(1));

    // updateGoal/deleteGoal on a still-null list resolve to 404, never a 500.
    UserDocument other = saveUser("google-goals-null2", "null2@example.com");
    FinancialProfileDocument nullProfile =
        FinancialProfileDocument.builder().userId(other.getId()).build();
    nullProfile.setGoals(null);
    profileRepository.save(nullProfile);
    String otherAuthorization = authorization(other);
    mockMvc
        .perform(
            put("/api/profile/goals/any-id")
                .header(HttpHeaders.AUTHORIZATION, otherAuthorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content(validGoalJson(100000, 0, 24)))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.error").value("Goal not found: any-id"));
    mockMvc
        .perform(
            delete("/api/profile/goals/any-id")
                .header(HttpHeaders.AUTHORIZATION, otherAuthorization))
        .andExpect(status().isNotFound());
  }

  /** The goal-settings toggle persists across the profile and a null value is rejected. */
  @Test
  void goalSettingsTogglePersistsAndNullIsRejected() throws Exception {
    String authorization = authorization(saveUser("google-goals-settings", "settings@example.com"));

    // Default is on (legacy behavior); toggle off persists.
    mockMvc
        .perform(
            put("/api/profile/goals/settings")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"autoAssignGoals\":false}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.autoAssignGoals").value(false));
    mockMvc
        .perform(get("/api/profile").header(HttpHeaders.AUTHORIZATION, authorization))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.autoAssignGoals").value(false));

    // Toggle back on.
    mockMvc
        .perform(
            put("/api/profile/goals/settings")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"autoAssignGoals\":true}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.autoAssignGoals").value(true));

    // A null value is rejected so the endpoint can never silently reset the flag.
    mockMvc
        .perform(
            put("/api/profile/goals/settings")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"autoAssignGoals\":null}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("autoAssignGoals must not be null"));
  }

  /**
   * A literal JSON {@code null} request body maps to a 400 (Malformed request body), never an
   * NPE → 500.
   */
  @Test
  void goalSettingsRejectsLiteralNullBodyWith400() throws Exception {
    String authorization =
        authorization(saveUser("google-goals-nullbody", "nullbody@example.com"));

    mockMvc
        .perform(
            put("/api/profile/goals/settings")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("null"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("Malformed request body"));
  }

  /** Goal allocations are validated on create: unknown asset, bad pct, duplicate, and cap. */
  @Test
  void goalAllocationsRejectUnknownAssetBadPctDuplicatesAndOverCap() throws Exception {
    String authorization = authorization(saveUser("google-goals-alloc", "alloc@example.com"));
    String investmentId = createInvestment(authorization);

    // Unknown asset id.
    mockMvc
        .perform(
            post("/api/profile/goals")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    goalWithAllocation(
                        100000, 24, "INVESTMENT", "no-such-id", 50.0)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("Unknown INVESTMENT: no-such-id"));

    // Invalid assetType.
    mockMvc
        .perform(
            post("/api/profile/goals")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    goalWithAllocation(
                        100000, 24, "BROKERAGE", investmentId, 50.0)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("assetType must be INVESTMENT or ASSET"));

    // Out-of-range allocationPct (0 and 101).
    mockMvc
        .perform(
            post("/api/profile/goals")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content(goalWithAllocation(100000, 24, "INVESTMENT", investmentId, 0.0)))
        .andExpect(status().isBadRequest())
        .andExpect(
            jsonPath("$.error")
                .value("allocationPct must be a finite number greater than 0 and at most 100"));
    mockMvc
        .perform(
            post("/api/profile/goals")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content(goalWithAllocation(100000, 24, "INVESTMENT", investmentId, 101.0)))
        .andExpect(status().isBadRequest())
        .andExpect(
            jsonPath("$.error")
                .value("allocationPct must be a finite number greater than 0 and at most 100"));

    // Duplicate (assetType, assetId) within one goal.
    mockMvc
        .perform(
            post("/api/profile/goals")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"name\":\"G\",\"category\":\"CUSTOM\",\"targetAmount\":100000,"
                        + "\"targetDate\":\""
                        + futureDate(24)
                        + "\",\"allocations\":[{\"assetType\":\"INVESTMENT\",\"assetId\":\""
                        + investmentId
                        + "\",\"allocationPct\":30},{\"assetType\":\"INVESTMENT\",\"assetId\":\""
                        + investmentId
                        + "\",\"allocationPct\":40}]}"))
        .andExpect(status().isBadRequest())
        .andExpect(
            jsonPath("$.error")
                .value("Duplicate allocation for INVESTMENT '" + investmentId + "'"));

    // Cross-goal cap: 60% on one goal leaves only 40%; a second goal asking 50% is rejected.
    mockMvc
        .perform(
            post("/api/profile/goals")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content(goalWithAllocation(100000, 24, "INVESTMENT", investmentId, 60.0)))
        .andExpect(status().isCreated());
    mockMvc
        .perform(
            post("/api/profile/goals")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content(goalWithAllocation(100000, 36, "INVESTMENT", investmentId, 50.0)))
        .andExpect(status().isBadRequest())
        .andExpect(
            jsonPath("$.error")
                .value(
                    "Allocation for INVESTMENT 'Liquid Fund' exceeds the 100% cap; "
                        + "only 40.0% remains"));

    // A valid allocation on an existing investment is accepted and reflected on the profile.
    mockMvc
        .perform(
            post("/api/profile/goals")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content(goalWithAllocation(100000, 48, "INVESTMENT", investmentId, 40.0)))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.goals[1].allocations[0].assetId").value(investmentId))
        .andExpect(jsonPath("$.goals[1].allocations[0].allocationPct").value(40.0));
  }

  /** A null element inside {@code allocations[]} resolves to a 400, never a server-side NPE. */
  @Test
  void goalRejectsNullAllocationEntryWith400() throws Exception {
    String authorization =
        authorization(saveUser("google-goals-nullalloc", "nullalloc@example.com"));

    mockMvc
        .perform(
            post("/api/profile/goals")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"name\":\"G\",\"targetAmount\":100000,\"targetDate\":\""
                        + futureDate(24)
                        + "\",\"allocations\":[null]}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("allocation entry must not be null"));
  }

  /** Deleting a linked investment prunes the goal allocation that pinned it. */
  @Test
  void deletingLinkedInvestmentPrunesGoalAllocation() throws Exception {
    String authorization =
        authorization(saveUser("google-goals-prune", "prune@example.com"));
    String investmentId = createInvestment(authorization);
    mockMvc
        .perform(
            post("/api/profile/goals")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content(goalWithAllocation(100000, 24, "INVESTMENT", investmentId, 50.0)))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.goals[0].allocations.length()").value(1));

    mockMvc
        .perform(
            delete("/api/profile/investments/" + investmentId)
                .header(HttpHeaders.AUTHORIZATION, authorization))
        .andExpect(status().isOk());
    mockMvc
        .perform(get("/api/profile").header(HttpHeaders.AUTHORIZATION, authorization))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.goals[0].allocations.length()").value(0));
  }

  /** Creates a liquid investment and returns its server-generated id. */
  private String createInvestment(String authorization) throws Exception {
    String created =
        mockMvc
            .perform(
                post("/api/profile/investments")
                    .header(HttpHeaders.AUTHORIZATION, authorization)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"name\":\"Liquid Fund\",\"investmentType\":\"CASH_EQUIVALENT\","
                            + "\"currentValue\":200000,\"currency\":\"INR\"}"))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return JsonPath.read(created, "$.investments[0].id");
  }

  private String goalWithAllocation(
      double target, int monthsAhead, String assetType, String assetId, double pct) {
    return "{\"name\":\"G\",\"category\":\"CUSTOM\",\"targetAmount\":"
        + target
        + ",\"targetDate\":\""
        + futureDate(monthsAhead)
        + "\",\"allocations\":[{\"assetType\":\""
        + assetType
        + "\",\"assetId\":\""
        + assetId
        + "\",\"allocationPct\":"
        + pct
        + "}]}";
  }

  private String validGoalJson(double target, double current, int monthsAhead) {
    return "{\"name\":\"New Car Downpayment\",\"category\":\"CAR\","
        + "\"targetAmount\":"
        + target
        + ",\"currentValue\":"
        + current
        + ",\"targetDate\":\""
        + futureDate(monthsAhead)
        + "\"}";
  }

  private static String futureDate(int monthsAhead) {
    return LocalDate.now().plusMonths(monthsAhead).toString();
  }

  private UserDocument saveUser(String googleId, String email) {
    return userRepository.save(UserDocument.builder().googleId(googleId).email(email).build());
  }

  private String authorization(UserDocument user) {
    return "Bearer " + jwtService.generateToken(user.getId(), user.getEmail());
  }
}