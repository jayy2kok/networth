package com.networth.controller;

import static org.hamcrest.Matchers.closeTo;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * End-to-end public calculators API against the full application context with embedded MongoDB
 * (Issue #35): unauthenticated catalogue/definition/execution, RFC 9457 problem+json errors, both
 * the versioned and the unversioned alias paths. The endpoints touch no database.
 */
@SpringBootTest(properties = "de.flapdoodle.mongodb.embedded.version=7.0.16")
@AutoConfigureMockMvc
class PublicCalculatorControllerTest {

  @Autowired private MockMvc mockMvc;

  private static final String PROBLEM_JSON = "application/problem+json";

  // ── Catalogue (PUB-3) ─────────────────────────────────────────────────

  @Test
  void versionedCatalogueIsPublicAndSorted() throws Exception {
    mockMvc
        .perform(get("/api/v1/calculators"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.calculators", hasSize(3)))
        .andExpect(jsonPath("$.calculators[0].id").value("sip-growth"))
        .andExpect(jsonPath("$.calculators[0].category").value("INVESTMENTS"))
        .andExpect(jsonPath("$.calculators[0].url").value("http://localhost:5050/calculators/sip-growth"))
        .andExpect(jsonPath("$.calculators[1].id").value("emi"))
        .andExpect(jsonPath("$.calculators[2].id").value("fire"));
  }

  @Test
  void unversionedCatalogueAliasReturnsTheSameShape() throws Exception {
    mockMvc
        .perform(get("/api/calculators"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.calculators", hasSize(3)));
  }

  /** Authentication is still enforced elsewhere — the calculator surface is explicitly public. */
  @Test
  void protectedEndpointStillRequiresAuth() throws Exception {
    mockMvc.perform(get("/api/profile")).andExpect(status().isUnauthorized());
  }

  // ── Definition (PUB-4) ────────────────────────────────────────────────

  @Test
  void getFireReturnsFullSchemaAndDefaults() throws Exception {
    mockMvc
        .perform(get("/api/v1/calculators/fire"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value("fire"))
        .andExpect(jsonPath("$.name").value("FIRE Corpus"))
        .andExpect(jsonPath("$.category").value("RETIREMENT_SAVINGS"))
        .andExpect(jsonPath("$.url").value("http://localhost:5050/calculators/fire"))
        .andExpect(jsonPath("$.input_schema", hasSize(5)))
        .andExpect(jsonPath("$.input_schema[0].name").value("monthlyExpenses"))
        .andExpect(jsonPath("$.input_schema[0].type").value("currency"))
        .andExpect(jsonPath("$.input_schema[0].required").value(true))
        .andExpect(jsonPath("$.defaults.expectedReturn").value("12.0"))
        .andExpect(jsonPath("$.defaults.inflation").value("6.0"))
        .andExpect(jsonPath("$.assumptions", hasSize(3)));
  }

  @Test
  void getUnknownCalculatorReturnsProblem404() throws Exception {
    mockMvc
        .perform(get("/api/v1/calculators/nope"))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(MediaType.parseMediaType(PROBLEM_JSON)))
        .andExpect(jsonPath("$.status").value(404))
        .andExpect(jsonPath("$.code").value("UNKNOWN_CALCULATOR"))
        .andExpect(jsonPath("$.title").value("Calculator not found"));
  }

  // ── Execution (PUB-5) ─────────────────────────────────────────────────

  @Test
  void executeFireReturnsResultAssumptionsAndInputsEcho() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/calculators/fire")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"inputs\":{\"monthlyExpenses\":100000,\"currentCorpus\":1000000,"
                        + "\"monthlySavings\":50000}}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.calculator_id").value("fire"))
        .andExpect(jsonPath("$.name").value("FIRE Corpus"))
        .andExpect(jsonPath("$.inputs.expectedReturn").value(12.0))
        .andExpect(jsonPath("$.inputs.inflation").value(6.0))
        .andExpect(jsonPath("$.result.fireTarget").value(30000000.0))
        .andExpect(jsonPath("$.result.yearsToFire").isNotEmpty())
        .andExpect(jsonPath("$.assumptions", hasSize(3)))
        .andExpect(jsonPath("$.calculator_url").value("http://localhost:5050/calculators/fire"));
  }

  @Test
  void unversionedExecuteAliasProducesId() throws Exception {
    mockMvc
        .perform(
            post("/api/calculators/emi")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"inputs\":{\"principal\":1000000,\"annualRate\":8.5,\"tenureYears\":20}}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.calculator_id").value("emi"))
        .andExpect(jsonPath("$.result.monthlyEmi", closeTo(8678.0, 2.0)));
  }

  @Test
  void executeWithInvalidArgumentsReturns422WithFieldErrors() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/calculators/fire")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"inputs\":{\"expectedReturn\":45}}"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(content().contentTypeCompatibleWith(MediaType.parseMediaType(PROBLEM_JSON)))
        .andExpect(jsonPath("$.code").value("INVALID_ARGUMENTS"))
        .andExpect(jsonPath("$.errors", hasSize(2)))
        .andExpect(jsonPath("$.errors[0].field").value("monthlyExpenses"))
        .andExpect(jsonPath("$.errors[1].field").value("expectedReturn"));
  }

  @Test
  void executeWithMalformedJsonReturns400BadRequest() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/calculators/fire")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{not-json}"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(MediaType.parseMediaType(PROBLEM_JSON)))
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
  }

  @Test
  void executeUnknownCalculatorReturnsProblem404() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/calculators/nope")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"inputs\":{}}"))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(MediaType.parseMediaType(PROBLEM_JSON)))
        .andExpect(jsonPath("$.code").value("UNKNOWN_CALCULATOR"));
  }

  /** The contract requires an {@code inputs} field; a missing one is a 400, not field errors. */
  @Test
  void executeWithoutInputsFieldReturns400BadRequest() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/calculators/fire")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(MediaType.parseMediaType(PROBLEM_JSON)))
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
  }

  @Test
  void executeWithEmptyBodyReturns400BadRequest() throws Exception {
    mockMvc
        .perform(post("/api/v1/calculators/fire").contentType(MediaType.APPLICATION_JSON))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(MediaType.parseMediaType(PROBLEM_JSON)))
        .andExpect(jsonPath("$.code").value("BAD_REQUEST"));
  }

  /** Unsupported methods surface as 405 problem+json instead of a generic 500. */
  @Test
  void unsupportedMethodReturns405ProblemJson() throws Exception {
    mockMvc
        .perform(delete("/api/v1/calculators/fire"))
        .andExpect(status().isMethodNotAllowed())
        .andExpect(content().contentTypeCompatibleWith(MediaType.parseMediaType(PROBLEM_JSON)))
        .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
  }

  @Test
  void unsupportedMediaTypeReturns415ProblemJson() throws Exception {
    mockMvc
        .perform(post("/api/calculators/fire").contentType(MediaType.TEXT_PLAIN).content("x=1"))
        .andExpect(status().isUnsupportedMediaType())
        .andExpect(content().contentTypeCompatibleWith(MediaType.parseMediaType(PROBLEM_JSON)))
        .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
  }

  /** IEEE 754 NaN must be rejected by validation, never reach the compute function. */
  @Test
  void executeRejectsNanInputs() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/calculators/emi")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"inputs\":{\"principal\":\"NaN\",\"annualRate\":8.5,\"tenureYears\":20}}"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("INVALID_ARGUMENTS"))
        .andExpect(jsonPath("$.errors[0].field").value("principal"));
  }

  /** A value that overflows to infinity is out of range for every numeric field. */
  @Test
  void executeRejectsInfinityInputs() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/calculators/emi")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"inputs\":{\"principal\":\"Infinity\",\"annualRate\":8.5,"
                        + "\"tenureYears\":20}}"))
        .andExpect(status().isUnprocessableEntity())
        .andExpect(jsonPath("$.code").value("INVALID_ARGUMENTS"))
        .andExpect(jsonPath("$.errors[0].field").value("principal"));
  }

  /** Fractional tenure is treated as months: 1.5 years → 18 instalments, not 12. */
  @Test
  void executeEmiWithFractionalTenureComputesWholeMonths() throws Exception {
    mockMvc
        .perform(
            post("/api/v1/calculators/emi")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"inputs\":{\"principal\":1000000,\"annualRate\":8.5,\"tenureYears\":1.5}}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.result.tenureMonths").value(18));
  }
}