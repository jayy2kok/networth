package com.networth.service;

import static org.hamcrest.Matchers.matchesRegex;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Per-IP rate limiting for the public calculators API (PUB-6): with a budget of 2 requests per
 * minute the third request from the same IP returns HTTP 429 {@code application/problem+json} with
 * a {@code Retry-After} header. A separate Spring context carries the small budget so the wider
 * controller tests are unaffected.
 */
@SpringBootTest(
    properties = {
      "de.flapdoodle.mongodb.embedded.version=7.0.16",
      "public-api.rate-limit.max-requests-per-minute=2"
    })
@AutoConfigureMockMvc
class PublicCalculatorRateLimitTest {

  @Autowired private MockMvc mockMvc;

  @Autowired private PublicApiRateLimiter rateLimiter;

  @BeforeEach
  void resetLimiter() {
    rateLimiter.reset();
  }

  @Test
  void thirdRequestFromSameIpReturns429WithRetryAfter() throws Exception {
    mockMvc.perform(get("/api/v1/calculators")).andExpect(status().isOk());
    mockMvc.perform(get("/api/v1/calculators")).andExpect(status().isOk());

    mockMvc
        .perform(get("/api/v1/calculators"))
        .andExpect(status().isTooManyRequests())
        .andExpect(
            content()
                .contentTypeCompatibleWith(MediaType.parseMediaType("application/problem+json")))
        .andExpect(header().string("Retry-After", matchesRegex("[1-9][0-9]*")))
        .andExpect(jsonPath("$.code").value("RATE_LIMITED"))
        .andExpect(jsonPath("$.status").value(429));
  }
}