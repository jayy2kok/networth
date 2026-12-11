package com.networth.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Verifies that {@code app.auth.demo-enabled=false} hides the demo login from clients and rejects
 * direct demo authentication attempts with HTTP 403.
 */
@SpringBootTest(
    properties = {
      "de.flapdoodle.mongodb.embedded.version=7.0.16",
      "app.auth.demo-enabled=false"
    })
@AutoConfigureMockMvc
class DemoDisabledIntegrationTest {

  @Autowired private MockMvc mockMvc;

  @Test
  void authConfigReportsDemoDisabled() throws Exception {
    mockMvc
        .perform(get("/api/auth/config"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.demoEnabled").value(false));
  }

  @Test
  void demoLoginIsForbiddenWhenDisabled() throws Exception {
    mockMvc
        .perform(post("/api/auth/demo"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error").value("Demo account is disabled"));
  }
}
