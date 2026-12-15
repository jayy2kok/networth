package com.networth.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.networth.exception.CasRateLimitException;
import com.networth.exception.CasSidecarUnavailableException;
import com.networth.exception.DemoModeException;
import com.networth.model.document.CasImportResult;
import com.networth.repository.FinancialProfileRepository;
import com.networth.repository.MutualFundTransactionRepository;
import com.networth.security.AuthConstants;
import com.networth.service.AnalyticsEventService;
import com.networth.service.CasImportService;
import com.networth.service.CasRateLimitService;
import com.networth.service.NavRefreshScheduler;
import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;

class CasImportControllerTest {

  private CasImportService casImportService;
  private CasRateLimitService casRateLimitService;
  private AnalyticsEventService analyticsEventService;
  private CasImportController controller;

  private MockMultipartFile file;

  @BeforeEach
  void setUp() {
    casImportService = mock(CasImportService.class);
    casRateLimitService = mock(CasRateLimitService.class);
    analyticsEventService = mock(AnalyticsEventService.class);
    controller =
        new CasImportController(
            casImportService,
            mock(MutualFundTransactionRepository.class),
            mock(NavRefreshScheduler.class),
            mock(FinancialProfileRepository.class),
            casRateLimitService,
            analyticsEventService);
    when(casRateLimitService.lockFor(anyString())).thenReturn(new Object());
    file = new MockMultipartFile("file", "cas.pdf", "application/pdf", "pdf".getBytes());
  }

  private static MockHttpServletRequest requestFor(String userId) {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setAttribute(AuthConstants.CURRENT_USER_ID_ATTR, userId);
    return request;
  }

  private static MockHttpServletRequest demoRequest() {
    return demoRequest("demo-user");
  }

  private static MockHttpServletRequest demoRequest(String userId) {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setAttribute(AuthConstants.CURRENT_USER_ID_ATTR, userId);
    request.setAttribute(AuthConstants.IS_DEMO_USER_ATTR, true);
    return request;
  }

  @Test
  void successfulManualImportRecordsSuccessAndReturns200() throws Exception {
    when(casImportService.importCas("user-1", file, "secret"))
        .thenReturn(CasImportResult.builder().schemesImported(2).build());

    ResponseEntity<?> response = controller.importCas(requestFor("user-1"), file, "secret");

    assertEquals(200, response.getStatusCode().value());
    verify(casRateLimitService).checkOrAcquire("user-1");
    verify(casRateLimitService).recordSuccess("user-1");
    verify(analyticsEventService).trackCasImport("user-1", true);
  }

  @Test
  void successfulAutoImportSharesTheSuccessCooldown() throws Exception {
    when(casImportService.importCas("user-1", file, "secret"))
        .thenReturn(CasImportResult.builder().schemesImported(1).build());

    ResponseEntity<?> response = controller.importCasAuto(requestFor("user-1"), file, "secret");

    assertEquals(200, response.getStatusCode().value());
    verify(casRateLimitService).checkOrAcquire("user-1");
    verify(casRateLimitService).recordSuccess("user-1");
    verify(analyticsEventService).trackCasImport("user-1", true);
  }

  @Test
  @SuppressWarnings("unchecked")
  void parseFailureReturns400AndRecordsFailure() throws Exception {
    when(casImportService.importCas("user-1", file, "secret"))
        .thenThrow(new CasImportService.CasParseException("Invalid CAS password"));

    ResponseEntity<?> response = controller.importCas(requestFor("user-1"), file, "secret");

    assertEquals(400, response.getStatusCode().value());
    assertEquals(
        "Invalid CAS password", ((Map<String, Object>) response.getBody()).get("error"));
    verify(casRateLimitService).recordFailure("user-1");
    verify(casRateLimitService, never()).recordSuccess("user-1");
    verify(analyticsEventService).trackCasImport("user-1", false);
  }

  @Test
  void emptyFileReturns400WithoutConsultingTheLimiter() {
    MockMultipartFile empty =
        new MockMultipartFile("file", "empty.pdf", "application/pdf", new byte[0]);

    ResponseEntity<?> response = controller.importCas(requestFor("user-1"), empty, "secret");

    assertEquals(400, response.getStatusCode().value());
    verifyNoInteractions(casRateLimitService);
  }

  @Test
  void blockedImportBecomes429WithRetryAfter() {
    Instant blockedUntil = Instant.parse("2026-06-01T10:10:00Z");
    doThrow(
            new CasRateLimitException(
                "CAS import is limited to once every 10 minutes. Please wait 10m before importing.",
                600,
                blockedUntil))
        .when(casRateLimitService)
        .checkOrAcquire("user-1");

    ResponseEntity<?> response = controller.importCas(requestFor("user-1"), file, "secret");

    assertEquals(429, response.getStatusCode().value());
    assertEquals("600", response.getHeaders().getFirst("Retry-After"));
    Map<String, Object> body = (Map<String, Object>) response.getBody();
    assertEquals(
        "CAS import is limited to once every 10 minutes. Please wait 10m before importing.",
        body.get("error"));
    assertEquals(600L, body.get("retryAfterSeconds"));
    assertEquals(blockedUntil, body.get("nextAllowedAt"));
    verifyNoInteractions(casImportService);
  }

  @Test
  @SuppressWarnings("unchecked")
  void burstLockoutDuringFailureRecordingBecomes429() throws Exception {
    when(casImportService.importCas("user-1", file, "secret"))
        .thenThrow(new CasImportService.CasParseException("Invalid CAS password"));
    doThrow(
            new CasRateLimitException(
                "Too many failed CAS import attempts. Please wait 600s before trying again.",
                600,
                Instant.parse("2026-06-01T10:10:00Z")))
        .when(casRateLimitService)
        .recordFailure("user-1");

    ResponseEntity<?> response = controller.importCas(requestFor("user-1"), file, "secret");

    assertEquals(429, response.getStatusCode().value());
    assertTrue(
        ((Map<String, Object>) response.getBody())
            .get("error")
            .toString()
            .contains("Too many failed CAS import attempts"));
  }

  @Test
  void ioFailureBecomes500() throws Exception {
    when(casImportService.importCas("user-1", file, "secret"))
        .thenThrow(new IOException("boom"));

    ResponseEntity<?> response = controller.importCas(requestFor("user-1"), file, "secret");

    assertEquals(500, response.getStatusCode().value());
    verify(casRateLimitService, never()).recordSuccess("user-1");
  }

  @Test
  @SuppressWarnings("unchecked")
  void sidecarOutageBecomes503WithoutBurningTheFailureBudget() throws Exception {
    when(casImportService.importCas("user-1", file, "secret"))
        .thenThrow(new CasSidecarUnavailableException(new IOException("connection refused")));

    ResponseEntity<?> response = controller.importCas(requestFor("user-1"), file, "secret");

    assertEquals(503, response.getStatusCode().value());
    assertEquals(
        CasSidecarUnavailableException.DEFAULT_MESSAGE,
        ((Map<String, Object>) response.getBody()).get("error"));
    // A sidecar outage must not consume the success cooldown or the failed-attempt burst budget.
    verify(casRateLimitService, never()).recordSuccess("user-1");
    verify(casRateLimitService, never()).recordFailure("user-1");
    verifyNoInteractions(analyticsEventService);
  }

  @Test
  void demoUserIsRejectedBeforeRateLimiting() {
    assertThrows(
        DemoModeException.class,
        () -> controller.importCas(demoRequest(), file, "secret"));
    assertThrows(
        DemoModeException.class,
        () -> controller.importCasAuto(demoRequest(), file, "secret"));
    verifyNoInteractions(casRateLimitService);
    verifyNoInteractions(analyticsEventService);
  }

  @Test
  void statusEndpointDelegatesToRateLimitService() {
    when(casRateLimitService.getStatus("user-1"))
        .thenReturn(new CasRateLimitService.CasImportStatus(10, 0, null, null, null));

    var status = controller.getImportStatus(requestFor("user-1"));

    assertEquals(10, status.cooldownMinutes());
    verify(casRateLimitService).getStatus("user-1");
  }
}