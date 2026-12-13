package com.networth.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.networth.init.DemoDataSeeder;
import com.networth.model.document.FinancialProfileDocument;
import com.networth.model.document.InvestmentEntry;
import com.networth.model.document.McpApiKeyDocument;
import com.networth.model.document.NewsArticleDocument;
import com.networth.model.document.SnapshotDocument;
import com.networth.model.document.UserDocument;
import com.networth.model.document.UserSettingsDocument;
import com.networth.model.document.ZerodhaCredentialDocument;
import com.networth.repository.FinancialProfileRepository;
import com.networth.repository.McpApiKeyRepository;
import com.networth.repository.NewsArticleRepository;
import com.networth.repository.SnapshotRepository;
import com.networth.repository.UserRepository;
import com.networth.repository.ZerodhaCredentialRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;

/**
 * End-to-end security flow against the full application context with embedded MongoDB: public
 * endpoints stay public, protected endpoints require a valid JWT, and the one-time code exchange
 * works exactly once. No "dev" profile is active, so the DummyUserFilter does not mask real
 * authentication. Demo-mode tests verify the public demo login and its restricted actions.
 */
@SpringBootTest(properties = "de.flapdoodle.mongodb.embedded.version=7.0.16")
@AutoConfigureMockMvc
class SecurityIntegrationTest {

  @Autowired private MockMvc mockMvc;

  @Autowired private UserRepository userRepository;

  @Autowired private OneTimeCodeService codeService;

  @Autowired private JwtService jwtService;

  @Autowired private DemoDataSeeder demoDataSeeder;

  @Autowired private FinancialProfileRepository profileRepository;

  @Autowired private SnapshotRepository snapshotRepository;

  @Autowired private NewsArticleRepository newsArticleRepository;

  @Autowired private McpApiKeyRepository mcpApiKeyRepository;

  @Autowired private ZerodhaCredentialRepository zerodhaCredentialRepository;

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
  void zerodhaCredentialsRequireJwtOutsideDev() throws Exception {
    mockMvc
        .perform(get("/api/zerodha/credentials"))
        .andExpect(status().isUnauthorized());
    mockMvc
        .perform(
            put("/api/zerodha/credentials")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"apiKey\":\"key\",\"apiSecret\":\"secret\"}"))
        .andExpect(status().isUnauthorized());
    mockMvc
        .perform(delete("/api/zerodha/credentials"))
        .andExpect(status().isUnauthorized());
  }

  @Test
  void demoCanReadUnconfiguredZerodhaStatusButCannotModifyCredentials() throws Exception {
    String authorization = "Bearer " + loginDemoToken();

    mockMvc
        .perform(get("/api/zerodha/credentials").header("Authorization", authorization))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.configured").value(false))
        .andExpect(jsonPath("$.apiKeyMasked").doesNotExist());

    mockMvc
        .perform(
            put("/api/zerodha/credentials")
                .header("Authorization", authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"apiKey\":\"key\",\"apiSecret\":\"secret\"}"))
        .andExpect(status().isForbidden())
        .andExpect(
            jsonPath("$.error")
                .value("Zerodha credential management is disabled in demo mode"));

    mockMvc
        .perform(delete("/api/zerodha/credentials").header("Authorization", authorization))
        .andExpect(status().isForbidden())
        .andExpect(
            jsonPath("$.error")
                .value("Zerodha credential management is disabled in demo mode"));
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

  @Test
  void authConfigIsPublicAndEnablesDemo() throws Exception {
    mockMvc
        .perform(get("/api/auth/config"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.demoEnabled").value(true));
  }

  @Test
  void demoLoginReturnsDemoUserAndAuthenticatesReadAndWriteEndpoints() throws Exception {
    String token = loginDemoToken();

    mockMvc
        .perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.demo").value(true))
        .andExpect(jsonPath("$.email").value(AuthConstants.DEMO_USER_EMAIL));

    mockMvc
        .perform(get("/api/dashboard/summary").header("Authorization", "Bearer " + token))
        .andExpect(status().isOk());

    mockMvc
        .perform(post("/api/snapshots").header("Authorization", "Bearer " + token))
        .andExpect(status().isOk());
  }

  @Test
  void demoJwtIsForbiddenFromRestrictedActions() throws Exception {
    String token = loginDemoToken();
    String authorization = "Bearer " + token;

    mockMvc
        .perform(post("/api/news/refresh").header("Authorization", authorization))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error").value("News refresh is disabled in demo mode"));

    mockMvc
        .perform(
            post("/api/mcp-keys")
                .header("Authorization", authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"label\":\"demo\",\"scopes\":[\"financial:summary\"],"
                        + "\"expiresAt\":\"2099-01-01T00:00:00Z\"}"))
        .andExpect(status().isForbidden())
        .andExpect(
            jsonPath("$.error").value("MCP API key management is disabled in demo mode"));

    mockMvc
        .perform(get("/api/zerodha/login-url").header("Authorization", authorization))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error").value("Zerodha sync is disabled in demo mode"));

    mockMvc
        .perform(
            post("/api/zerodha/sync")
                .header("Authorization", authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"requestToken\":\"tok\"}"))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.error").value("Zerodha sync is disabled in demo mode"));

    mockMvc
        .perform(
            multipart("/api/cas/import")
                .file(new MockMultipartFile("file", "cas.pdf", "application/pdf", "pdf".getBytes()))
                .file(new MockMultipartFile("password", "", "text/plain", "secret".getBytes()))
                .header("Authorization", authorization))
        .andExpect(status().isForbidden())
        .andExpect(
            jsonPath("$.error")
                .value("CAS import and NAV refresh are disabled in demo mode"));

    mockMvc
        .perform(post("/api/investments/refresh-nav").header("Authorization", authorization))
        .andExpect(status().isForbidden())
        .andExpect(
            jsonPath("$.error")
                .value("CAS import and NAV refresh are disabled in demo mode"));
  }

  @Test
  void resetDemoDataWipesMutationsAndRestoresCanonicalData() {
    UserDocument demoUser = demoDataSeeder.ensureSeeded();
    String demoUserId = demoUser.getId();

    // Mutate the demo account: empty its profile, drop snapshots, add news and an MCP key.
    FinancialProfileDocument profile =
        profileRepository.findByUserId(demoUserId).orElseThrow();
    profile.setInvestments(new ArrayList<>());
    profileRepository.save(profile);
    snapshotRepository.deleteByUserId(demoUserId);
    newsArticleRepository.save(
        NewsArticleDocument.builder()
            .userId(demoUserId)
            .link("https://example.com/mutated-news")
            .analysisStatus("COMPLETED")
            .build());
    mcpApiKeyRepository.save(
        McpApiKeyDocument.builder()
            .userId(demoUserId)
            .keyId("mutated-key")
            .label("mutated")
            .scopes(List.of("financial:summary"))
            .expiresAt(Instant.now().plusSeconds(3600))
            .build());
    zerodhaCredentialRepository.save(
        ZerodhaCredentialDocument.builder()
            .userId(demoUserId)
            .encryptedApiKey("v1:demo")
            .encryptedApiSecret("v1:demo")
            .apiKeyMasked("••••")
            .build());

    // A separate Google user must survive the demo reset untouched.
    UserDocument otherUser =
        userRepository.save(
            UserDocument.builder().googleId("google-other").email("other@example.com").build());
    profileRepository.save(
        FinancialProfileDocument.builder()
            .userId(otherUser.getId())
            .investments(
                List.of(
                    InvestmentEntry.builder()
                        .id("other-investment")
                        .name("Other Holding")
                        .investmentType("EQUITY")
                        .build()))
            .build());
    final SnapshotDocument otherSnapshot =
        snapshotRepository.save(
            SnapshotDocument.builder()
                .userId(otherUser.getId())
                .snapshotDate(LocalDate.now())
                .netWorth(123.0)
                .build());
    final NewsArticleDocument otherNews =
        newsArticleRepository.save(
            NewsArticleDocument.builder()
                .userId(otherUser.getId())
                .link("https://example.com/other-news")
                .build());

    demoDataSeeder.resetDemoData();

    FinancialProfileDocument restored =
        profileRepository.findByUserId(demoUserId).orElseThrow();
    assertEquals(12, restored.getInvestments().size());
    assertTrue(
        restored.getInvestments().stream()
            .anyMatch(investment -> "Reliance Industries".equals(investment.getName())));
    assertEquals(36, snapshotRepository.findByUserIdOrderBySnapshotDateAsc(demoUserId).size());
    assertEquals(4, newsArticleRepository.findByUserId(demoUserId).size());
    assertTrue(mcpApiKeyRepository.findByUserIdOrderByCreatedAtDesc(demoUserId).isEmpty());
    assertTrue(zerodhaCredentialRepository.findByUserId(demoUserId).isEmpty());

    FinancialProfileDocument otherProfile =
        profileRepository.findByUserId(otherUser.getId()).orElseThrow();
    assertEquals(1, otherProfile.getInvestments().size());
    assertEquals("Other Holding", otherProfile.getInvestments().get(0).getName());
    assertTrue(
        snapshotRepository.findByUserIdOrderBySnapshotDateAsc(otherUser.getId()).stream()
            .anyMatch(snapshot -> otherSnapshot.getId().equals(snapshot.getId())));
    assertTrue(
        newsArticleRepository.findByUserId(otherUser.getId()).stream()
            .anyMatch(article -> otherNews.getId().equals(article.getId())));
  }

  private String loginDemoToken() throws Exception {
    String body =
        mockMvc
            .perform(post("/api/auth/demo"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.token").isNotEmpty())
            .andExpect(jsonPath("$.user.demo").value(true))
            .andReturn()
            .getResponse()
            .getContentAsString();
    return JsonPath.read(body, "$.token");
  }
}
