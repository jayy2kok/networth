package com.networth.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.networth.model.document.UserDocument;
import com.networth.model.document.UserSettingsDocument;
import com.networth.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * End-to-end security flow against the full application context with embedded MongoDB: public
 * endpoints stay public, protected endpoints require a valid JWT, and the one-time code exchange
 * works exactly once. No "dev" profile is active, so the DummyUserFilter does not mask real
 * authentication.
 */
@SpringBootTest(properties = "de.flapdoodle.mongodb.embedded.version=7.0.16")
@AutoConfigureMockMvc
class SecurityIntegrationTest {

  @Autowired private MockMvc mockMvc;

  @Autowired private UserRepository userRepository;

  @Autowired private OneTimeCodeService codeService;

  @Autowired private JwtService jwtService;

  @BeforeEach
  void clearUsers() {
    userRepository.deleteAll();
  }

  @Test
  void healthCheckIsPublic() throws Exception {
    mockMvc
        .perform(get("/api/health"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("ok"));
  }

  @Test
  void zerodhaCallbackIsPublicAndRedirectsToConfiguredFrontend() throws Exception {
    mockMvc
        .perform(
            get("/api/zerodha/callback")
                .param("request_token", "tok-1")
                .param("zerodha_state", "st-1")
                .param("zerodha_origin", "https://evil.example.com")
                .param("status", "success")
                .param("action", "login"))
        .andExpect(status().isFound())
        .andExpect(
            header()
                .string(
                    "Location",
                    "http://localhost:5050/investments"
                        + "?request_token=tok-1&zerodha_state=st-1&status=success&action=login"));
  }

  @Test
  void protectedEndpointRejectsMissingToken() throws Exception {
    mockMvc
        .perform(get("/api/auth/me"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error").value("Unauthorized"));
  }

  @Test
  void protectedEndpointAcceptsValidJwt() throws Exception {
    UserDocument user =
        userRepository.save(
            UserDocument.builder()
                .googleId("google-1")
                .email("me@example.com")
                .settings(UserSettingsDocument.builder().currencyCode("INR").build())
                .build());
    String token = jwtService.generateToken(user.getId(), user.getEmail());

    mockMvc
        .perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(user.getId()))
        .andExpect(jsonPath("$.email").value("me@example.com"));
  }

  @Test
  void oneTimeCodeExchangesExactlyOnce() throws Exception {
    UserDocument user =
        userRepository.save(
            UserDocument.builder()
                .googleId("google-2")
                .email("me2@example.com")
                .settings(UserSettingsDocument.builder().currencyCode("INR").build())
                .build());
    String code = codeService.issue(user.getId());

    mockMvc
        .perform(
            post("/api/auth/exchange")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + code + "\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.token").isNotEmpty())
        .andExpect(jsonPath("$.user.id").value(user.getId()));

    mockMvc
        .perform(
            post("/api/auth/exchange")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"" + code + "\"}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error").value("Invalid or expired code"));
  }

  @Test
  void invalidCodeIsRejected() throws Exception {
    mockMvc
        .perform(
            post("/api/auth/exchange")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\":\"not-a-real-code\"}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error").value("Invalid or expired code"));
  }

  @Test
  void blankExchangeBodyIsRejected() throws Exception {
    mockMvc
        .perform(post("/api/auth/exchange").contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error").value("Invalid or expired code"));
  }
}
