package com.networth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.networth.exception.CasSidecarUnavailableException;
import com.networth.model.document.FinancialProfileDocument;
import com.networth.model.document.InvestmentEntry;
import com.networth.model.document.MutualFundTransactionDocument;
import com.networth.repository.FinancialProfileRepository;
import com.networth.repository.MutualFundTransactionRepository;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class CasImportServiceTest {

  private final ObjectMapper objectMapper = new ObjectMapper();
  private final FinancialProfileRepository profileRepository =
      mock(FinancialProfileRepository.class);
  private final MutualFundTransactionRepository transactionRepository =
      mock(MutualFundTransactionRepository.class);
  private final MfPricingService mfPricingService = mock(MfPricingService.class);
  private final ExchangeRateService fxService = mock(ExchangeRateService.class);
  private final RestTemplate restTemplate = mock(RestTemplate.class);

  private CasImportService service;

  private MockMultipartFile file;

  @BeforeEach
  void setUp() {
    service =
        new CasImportService(
            profileRepository, transactionRepository, mfPricingService, fxService, objectMapper);
    service.setSidecarRestTemplate(restTemplate);
    // @Value does not apply outside the Spring container; pin the sidecar URL for the test.
    ReflectionTestUtils.setField(service, "casparserUrl", "http://casparser:7070");
    file = new MockMultipartFile("file", "cas.pdf", "application/pdf", "pdf".getBytes());
    when(profileRepository.findByUserId(anyString())).thenReturn(Optional.empty());
    when(profileRepository.save(any(FinancialProfileDocument.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));
    when(mfPricingService.fetchLatestNav(anyString())).thenReturn(null);
    when(fxService.toInr(anyDouble(), anyString())).thenReturn(0.0);
  }

  private CasImportService newServiceWithSpy() {
    return spy(
        new CasImportService(
            profileRepository, transactionRepository, mfPricingService, fxService, objectMapper));
  }

  /** Replaces the sidecar template with a real RestTemplate wired to the mock server. */
  private static MockRestServiceServer bindSidecar(
      CasImportService target, RestTemplate template) {
    MockRestServiceServer server = MockRestServiceServer.bindTo(template).build();
    target.setSidecarRestTemplate(template);
    return server;
  }

  @Test
  void blankPasswordIsRejectedBeforeCallingTheSidecar() {
    assertThrows(
        CasImportService.CasParseException.class, () -> service.importCas("user-1", file, null));
    CasImportService.CasParseException blank =
        assertThrows(
            CasImportService.CasParseException.class,
            () -> service.importCas("user-1", file, "   "));
    assertEquals("PDF password is required", blank.getMessage());
    verifyNoInteractions(restTemplate);
  }

  @Test
  void lowercasePanIsRetriedOnceWithUppercasePan() throws Exception {
    CasImportService spy = newServiceWithSpy();
    JsonNode emptyCas = objectMapper.readTree("{\"file_type\":\"CAMS\",\"folios\":[]}");
    doThrow(new CasImportService.CasParseException("Invalid CAS password"))
        .doReturn(emptyCas)
        .when(spy)
        .callSidecar(any(MockMultipartFile.class), anyString());

    var result = spy.importCas("user-1", file, "abcde1234f");

    assertEquals("CAMS", result.getFileType());
    verify(spy).callSidecar(file, "abcde1234f");
    verify(spy).callSidecar(file, "ABCDE1234F");
  }

  @Test
  void nonPanPasswordIsNotRetried() throws Exception {
    CasImportService spy = newServiceWithSpy();
    doThrow(new CasImportService.CasParseException("Invalid CAS password"))
        .when(spy)
        .callSidecar(any(MockMultipartFile.class), anyString());

    assertThrows(
        CasImportService.CasParseException.class,
        () -> spy.importCas("user-1", file, "my secret password"));

    verify(spy, times(1)).callSidecar(any(MockMultipartFile.class), anyString());
  }

  @Test
  void alreadyUppercasePanIsNotRetried() throws Exception {
    CasImportService spy = newServiceWithSpy();
    doThrow(new CasImportService.CasParseException("Invalid CAS password"))
        .when(spy)
        .callSidecar(any(MockMultipartFile.class), anyString());

    assertThrows(
        CasImportService.CasParseException.class,
        () -> spy.importCas("user-1", file, "ABCDE1234F"));

    verify(spy, times(1)).callSidecar(any(MockMultipartFile.class), anyString());
  }

  @Test
  void sidecarDetailFieldIsSurfacedOnClientError() {
    RestTemplate template = new RestTemplate();
    MockRestServiceServer server = bindSidecar(service, template);
    server
        .expect(requestTo("http://casparser:7070/parse"))
        .andRespond(
            withStatus(HttpStatus.BAD_REQUEST).body("{\"detail\":\"Invalid CAS password\"}"));

    CasImportService.CasParseException exception =
        assertThrows(
            CasImportService.CasParseException.class, () -> service.callSidecar(file, "secret"));

    assertEquals("Invalid CAS password", exception.getMessage());
  }

  @Test
  void sidecarClientErrorWithoutDetailFallsBackToStatusCode() {
    RestTemplate template = new RestTemplate();
    MockRestServiceServer server = bindSidecar(service, template);
    server
        .expect(requestTo("http://casparser:7070/parse"))
        .andRespond(withStatus(HttpStatus.BAD_REQUEST).body("not json"));

    CasImportService.CasParseException exception =
        assertThrows(
            CasImportService.CasParseException.class, () -> service.callSidecar(file, "secret"));

    assertTrue(exception.getMessage().contains("HTTP 400"));
  }

  @Test
  void sidecarConnectivityFailureIsOutageNotParseFailure() {
    RestTemplate template = new RestTemplate();
    MockRestServiceServer server = bindSidecar(service, template);
    server
        .expect(requestTo("http://casparser:7070/parse"))
        .andRespond(withException(new IOException("connection refused")));

    CasSidecarUnavailableException exception =
        assertThrows(
            CasSidecarUnavailableException.class, () -> service.callSidecar(file, "secret"));

    assertEquals(CasSidecarUnavailableException.DEFAULT_MESSAGE, exception.getMessage());
  }

  @Test
  void sidecarServerErrorIsOutageNotParseFailure() {
    RestTemplate template = new RestTemplate();
    MockRestServiceServer server = bindSidecar(service, template);
    server
        .expect(requestTo("http://casparser:7070/parse"))
        .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR).body("sidecar failed"));

    CasSidecarUnavailableException exception =
        assertThrows(
            CasSidecarUnavailableException.class, () -> service.callSidecar(file, "secret"));

    assertEquals(CasSidecarUnavailableException.DEFAULT_MESSAGE, exception.getMessage());
  }

  @Test
  void sidecarOutageDoesNotTriggerPanRetry() throws Exception {
    CasImportService spy = newServiceWithSpy();
    doThrow(new CasSidecarUnavailableException(new IOException("connection refused")))
        .when(spy)
        .callSidecar(any(MockMultipartFile.class), anyString());

    assertThrows(
        CasSidecarUnavailableException.class,
        () -> spy.importCas("user-1", file, "abcde1234f"));

    // An outage must not trigger the redundant PAN-uppercase retry.
    verify(spy, times(1)).callSidecar(any(MockMultipartFile.class), anyString());
  }

  @Test
  void successfulSidecarCallReturnsParsedJson() throws Exception {
    RestTemplate template = new RestTemplate();
    MockRestServiceServer server = bindSidecar(service, template);
    server
        .expect(requestTo("http://casparser:7070/parse"))
        .andRespond(withSuccess("{\"file_type\":\"CAMS\"}", APPLICATION_JSON));

    JsonNode node = service.callSidecar(file, "secret");

    assertEquals("CAMS", node.path("file_type").asText());
  }

  @Test
  void importsSchemesAndTransactionsWithDeduplication() throws Exception {
    String casJson =
        """
        {
          "file_type": "CAMS",
          "investor_info": {"name": "Jay Rajput"},
          "statement_period": {"from": "01-Apr-2024", "to": "30-Jun-2025"},
          "folios": [
            {
              "folio": "12345678",
              "amc": "HDFC AMC",
              "schemes": [
                {
                  "scheme": "HDFC Top 100 Fund - Direct Plan - Growth",
                  "amfi": "125497",
                  "isin": "INF179K01DK5",
                  "type": "EQUITY",
                  "close": "100",
                  "valuation": {"cost": "100000", "value": "150000"},
                  "transactions": [
                    {"date": "01-Apr-2024", "description": "PURCHASE", "amount": "10000",
                     "units": "100", "nav": "100", "balance": "100", "type": "PURCHASE"},
                    {"date": "02-Apr-2024", "description": "PURCHASE", "amount": "5000",
                     "units": "50", "nav": "100", "balance": "150", "type": "PURCHASE"}
                  ]
                }
              ]
            }
          ]
        }
        """;
    JsonNode casNode = objectMapper.readTree(casJson);
    CasImportService spy = newServiceWithSpy();
    doReturn(casNode).when(spy).callSidecar(any(MockMultipartFile.class), anyString());
    when(mfPricingService.fetchLatestNav("125497")).thenReturn(150.0);
    doAnswer(invocation -> invocation.getArgument(0))
        .doThrow(new DuplicateKeyException("duplicate"))
        .when(transactionRepository)
        .save(any(MutualFundTransactionDocument.class));

    var result = spy.importCas("user-1", file, "ABCDE1234F");

    assertEquals("CAMS", result.getFileType());
    assertEquals("Jay Rajput", result.getInvestorName());
    assertEquals("01-Apr-2024", result.getPeriodFrom());
    assertEquals("30-Jun-2025", result.getPeriodTo());
    assertEquals(1, result.getSchemesImported());
    assertEquals(0, result.getSchemesUpdated());
    assertEquals(1, result.getTransactionsAdded());
    assertEquals(1, result.getTransactionsSkipped());
    assertNotNull(result.getSchemes().get(0));
    verify(transactionRepository, times(2)).save(any(MutualFundTransactionDocument.class));
  }

  @Test
  void existingMatchIsUpdatedNotReimported() throws Exception {
    String casJson =
        """
        {
          "file_type": "CAMS",
          "folios": [
            {
              "folio": "12345678",
              "amc": "HDFC AMC",
              "schemes": [
                {
                  "scheme": "HDFC Top 100 Fund",
                  "amfi": "125497",
                  "type": "EQUITY",
                  "close": "200",
                  "valuation": {"cost": "200000", "value": "300000"},
                  "transactions": []
                }
              ]
            }
          ]
        }
        """;
    JsonNode casNode = objectMapper.readTree(casJson);
    CasImportService spy = newServiceWithSpy();
    doReturn(casNode).when(spy).callSidecar(any(MockMultipartFile.class), anyString());
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .userId("user-1")
            .investments(
                new ArrayList<>(
                    List.of(
                        InvestmentEntry.builder()
                            .id("inv-1")
                            .source("CAS_IMPORT")
                            .folio("12345678")
                            .amfiCode("125497")
                            .build())))
            .build();
    when(profileRepository.findByUserId("user-1")).thenReturn(Optional.of(profile));
    when(mfPricingService.fetchLatestNav("125497")).thenReturn(150.0);

    var result = spy.importCas("user-1", file, "ABCDE1234F");

    assertEquals(0, result.getSchemesImported());
    assertEquals(1, result.getSchemesUpdated());
    verify(profileRepository).save(profile);
  }
}