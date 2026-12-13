package com.networth.security;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.matchesRegex;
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
import com.networth.model.document.CasAutoKeyDocument;
import com.networth.model.document.CasImportRateLimitDocument;
import com.networth.model.document.FinancialProfileDocument;
import com.networth.model.document.InvestmentEntry;
import com.networth.model.document.McpApiKeyDocument;
import com.networth.model.document.NewsArticleDocument;
import com.networth.model.document.SnapshotDocument;
import com.networth.model.document.UserDocument;
import com.networth.model.document.UserSettingsDocument;
import com.networth.model.document.ZerodhaCredentialDocument;
import com.networth.repository.CasAutoKeyRepository;
import com.networth.repository.CasImportRateLimitRepository;
import com.networth.repository.FinancialProfileRepository;
import com.networth.repository.McpApiKeyRepository;
import com.networth.repository.NewsArticleRepository;
import com.networth.repository.SnapshotRepository;
import com.networth.repository.UserRepository;
import com.networth.repository.ZerodhaCredentialRepository;
import com.networth.service.CasAutoKeyService;
import com.networth.service.CasImportService;
import com.networth.service.CasRateLimitService;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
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

  @Autowired private CasImportRateLimitRepository casImportRateLimitRepository;

  @Autowired private CasAutoKeyRepository casAutoKeyRepository;

  @Autowired private CasAutoKeyService casAutoKeyService;

  /** Replace the real CAS importer (which would call the casparser sidecar) with a mock. */
  @MockitoBean private CasImportService casImportService;

  @BeforeEach
  void clearUsers() {
    userRepository.deleteAll();
    casImportRateLimitRepository.deleteAll();
    casAutoKeyRepository.deleteAll();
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
    casAutoKeyRepository.save(
        CasAutoKeyDocument.builder()
            .userId(demoUserId)
            .keyId("nwc_demokey")
            .secretHash("demo-hash")
            .label("demo")
            .build());
    casImportRateLimitRepository.save(
        CasImportRateLimitDocument.builder()
            .userId(demoUserId)
            .lastAttemptStatus(CasRateLimitService.STATUS_FAILED)
            .windowAttemptCount(2)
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
    assertTrue(casAutoKeyRepository.findByUserIdOrderByCreatedAtDesc(demoUserId).isEmpty());
    assertTrue(casImportRateLimitRepository.findByUserId(demoUserId).isEmpty());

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

  private UserDocument saveUser(String googleId, String email) {
    return userRepository.save(
        UserDocument.builder().googleId(googleId).email(email).build());
  }

  private static MockMultipartFile casPdfFile() {
    return new MockMultipartFile("file", "cas.pdf", "application/pdf", "pdf".getBytes());
  }

  private static MockMultipartFile casPasswordFile() {
    return new MockMultipartFile("password", "", "text/plain", "secret".getBytes());
  }

  @Test
  void casImportSharesCooldownAndSecondAttemptReturns429WithRetryAfter() throws Exception {
    UserDocument user = saveUser("google-cas-user", "cas@example.com");
    String authorization = "Bearer " + jwtService.generateToken(user.getId(), user.getEmail());

    mockMvc
        .perform(
            multipart("/api/cas/import")
                .file(casPdfFile())
                .file(casPasswordFile())
                .header(HttpHeaders.AUTHORIZATION, authorization))
        .andExpect(status().isOk());

    mockMvc
        .perform(
            multipart("/api/cas/import")
                .file(casPdfFile())
                .file(casPasswordFile())
                .header(HttpHeaders.AUTHORIZATION, authorization))
        .andExpect(status().isTooManyRequests())
        .andExpect(header().exists("Retry-After"))
        .andExpect(header().string("Retry-After", matchesRegex("[1-9][0-9]*")))
        .andExpect(
            jsonPath("$.error", containsString("CAS import is limited to once every 10 minutes")))
        .andExpect(jsonPath("$.retryAfterSeconds", greaterThan(0)))
        .andExpect(jsonPath("$.nextAllowedAt").isNotEmpty());
  }

  @Test
  void nwcTokenAuthenticatesAutoImportButIsLeastPrivilegeElsewhere() throws Exception {
    UserDocument user = saveUser("google-cas-auto", "auto@example.com");
    String nwc = casAutoKeyService.create(user.getId(), "GAS automation").plaintextKey();
    String authorization = "Bearer " + nwc;

    mockMvc
        .perform(
            multipart("/api/cas/import/auto")
                .file(casPdfFile())
                .file(casPasswordFile())
                .header(HttpHeaders.AUTHORIZATION, authorization))
        .andExpect(status().isOk());

    mockMvc
        .perform(get("/api/profile").header(HttpHeaders.AUTHORIZATION, authorization))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(get("/api/dashboard/summary").header(HttpHeaders.AUTHORIZATION, authorization))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(get("/api/cas/auto-keys").header(HttpHeaders.AUTHORIZATION, authorization))
        .andExpect(status().isForbidden());
    mockMvc
        .perform(get("/api/mcp-keys").header(HttpHeaders.AUTHORIZATION, authorization))
        .andExpect(status().isForbidden());
  }

  @Test
  void invalidOrRevokedNwcTokensAreRejectedWith401() throws Exception {
    UserDocument user = saveUser("google-cas-revoked", "revoked@example.com");
    CasAutoKeyService.CreatedKey created = casAutoKeyService.create(user.getId(), "GAS");
    casAutoKeyService.revoke(user.getId(), created.key().getId());

    mockMvc
        .perform(
            multipart("/api/cas/import/auto")
                .file(casPdfFile())
                .file(casPasswordFile())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + created.plaintextKey()))
        .andExpect(status().isUnauthorized())
        .andExpect(
            jsonPath("$.error").value("Invalid or revoked CAS auto-import token"));

    mockMvc
        .perform(
            multipart("/api/cas/import/auto")
                .file(casPdfFile())
                .file(casPasswordFile())
                .header(
                    HttpHeaders.AUTHORIZATION,
                    "Bearer nwc_" + "0".repeat(32) + ".tamperedSecret"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.error").value("Invalid or revoked CAS auto-import token"));
  }

  @Test
  void casAutoKeysRequireJwtAndAreOwnerScoped() throws Exception {
    mockMvc.perform(get("/api/cas/auto-keys")).andExpect(status().isUnauthorized());

    UserDocument user = saveUser("google-cas-keys", "keys@example.com");
    String authorization = "Bearer " + jwtService.generateToken(user.getId(), user.getEmail());

    mockMvc
        .perform(get("/api/cas/auto-keys").header(HttpHeaders.AUTHORIZATION, authorization))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$").isArray())
        .andExpect(jsonPath("$.length()").value(0));

    // Tokens created for one user are invisible to another user's listing.
    casAutoKeyService.create(user.getId(), "my-token");
    UserDocument other = saveUser("google-cas-keys-2", "keys2@example.com");
    String otherAuthorization =
        "Bearer " + jwtService.generateToken(other.getId(), other.getEmail());
    mockMvc
        .perform(
            get("/api/cas/auto-keys").header(HttpHeaders.AUTHORIZATION, otherAuthorization))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(0));
  }

  @Test
  void demoAccountCannotManageOrUseCasAutomation() throws Exception {
    String authorization = "Bearer " + loginDemoToken();

    mockMvc
        .perform(
            multipart("/api/cas/import/auto")
                .file(casPdfFile())
                .file(casPasswordFile())
                .header(HttpHeaders.AUTHORIZATION, authorization))
        .andExpect(status().isForbidden())
        .andExpect(
            jsonPath("$.error")
                .value("CAS import and NAV refresh are disabled in demo mode"));

    mockMvc
        .perform(
            post("/api/cas/auto-keys")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"label\":\"demo-1\"}"))
        .andExpect(status().isForbidden())
        .andExpect(
            jsonPath("$.error")
                .value("CAS auto-import token management is disabled in demo mode"));

    mockMvc
        .perform(
            delete("/api/cas/auto-keys/any-id")
                .header(HttpHeaders.AUTHORIZATION, authorization))
        .andExpect(status().isForbidden())
        .andExpect(
            jsonPath("$.error")
                .value("CAS auto-import token management is disabled in demo mode"));
  }

  @Test
  void casImportStatusReportsCooldownForAuthenticatedUser() throws Exception {
    UserDocument user = saveUser("google-cas-status", "status@example.com");
    String authorization = "Bearer " + jwtService.generateToken(user.getId(), user.getEmail());

    mockMvc
        .perform(get("/api/cas/import/status").header(HttpHeaders.AUTHORIZATION, authorization))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.cooldownMinutes").value(10))
        .andExpect(jsonPath("$.cooldownRemainingSeconds").value(0));
  }

  @Test
  void casAutoKeyCreateAndDeleteLifecycle() throws Exception {
    UserDocument user = saveUser("google-cas-key-lifecycle", "lifecycle@example.com");
    String authorization = "Bearer " + jwtService.generateToken(user.getId(), user.getEmail());

    // 201 valid create, show-once plaintext returned.
    String created =
        mockMvc
            .perform(
                post("/api/cas/auto-keys")
                    .header(HttpHeaders.AUTHORIZATION, authorization)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"label\":\"GAS monthly\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.plaintextKey", matchesRegex("nwc_.*\\..*")))
            .andExpect(jsonPath("$.key.label").value("GAS monthly"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    String keyId = JsonPath.read(created, "$.key.id");

    // 400 blank label is rejected.
    mockMvc
        .perform(
            post("/api/cas/auto-keys")
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"label\":\"\"}"))
        .andExpect(status().isBadRequest());

    // 400 permanent=true on a non-revoked token.
    mockMvc
        .perform(
            delete("/api/cas/auto-keys/" + keyId)
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .param("permanent", "true"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("Revoke the token before deleting it."));

    // 204 revoke.
    mockMvc
        .perform(
            delete("/api/cas/auto-keys/" + keyId)
                .header(HttpHeaders.AUTHORIZATION, authorization))
        .andExpect(status().isNoContent());

    // 204 permanent delete after revoke.
    mockMvc
        .perform(
            delete("/api/cas/auto-keys/" + keyId)
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .param("permanent", "true"))
        .andExpect(status().isNoContent());

    // 404 cross-owner delete: another user's token is invisible to this caller.
    UserDocument other = saveUser("google-cas-key-owner-2", "owner2@example.com");
    CasAutoKeyService.CreatedKey owned = casAutoKeyService.create(other.getId(), "theirs");
    mockMvc
        .perform(
            delete("/api/cas/auto-keys/" + owned.key().getId())
                .header(HttpHeaders.AUTHORIZATION, authorization)
                .param("permanent", "true"))
        .andExpect(status().isNotFound());
  }

  @Test
  void casImportMissingMultipartPartReturns400() throws Exception {
    UserDocument user = saveUser("google-cas-missing-part", "missing@example.com");
    String authorization = "Bearer " + jwtService.generateToken(user.getId(), user.getEmail());

    // Missing password part -> 400 (not 500).
    mockMvc
        .perform(
            multipart("/api/cas/import")
                .file(casPdfFile())
                .header(HttpHeaders.AUTHORIZATION, authorization))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error", containsString("password")));

    // Missing file part -> 400 (not 500).
    MockMultipartFile onlyPassword =
        new MockMultipartFile("password", "", "text/plain", "secret".getBytes());
    mockMvc
        .perform(
            multipart("/api/cas/import")
                .file(onlyPassword)
                .header(HttpHeaders.AUTHORIZATION, authorization))
        .andExpect(status().isBadRequest());
  }

  @Test
  void nwcTokenIsRejectedOnZerodhaCredentials() throws Exception {
    UserDocument user = saveUser("google-cas-zerodha-403", "cas403@example.com");
    String nwc = casAutoKeyService.create(user.getId(), "GAS automation").plaintextKey();

    // A scoped nwc_ token only holds ROLE_CAS_IMPORT, so a ROLE_USER-only route is a 403.
    mockMvc
        .perform(
            get("/api/zerodha/credentials")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + nwc))
        .andExpect(status().isForbidden());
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
