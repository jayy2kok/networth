package com.networth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.networth.model.document.FinancialProfileDocument;
import com.networth.model.document.GoalAllocation;
import com.networth.model.document.GoalEntry;
import com.networth.model.document.InvestmentEntry;
import com.networth.model.document.ZerodhaCredentialDocument;
import com.networth.repository.FinancialProfileRepository;
import com.networth.repository.ZerodhaCredentialRepository;
import com.zerodhatech.kiteconnect.KiteConnect;
import com.zerodhatech.kiteconnect.kitehttp.exceptions.KiteException;
import com.zerodhatech.models.Holding;
import com.zerodhatech.models.MFHolding;
import com.zerodhatech.models.Margin;
import com.zerodhatech.models.User;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

class ZerodhaServiceTest {
  private final FinancialProfileRepository repository = mock(FinancialProfileRepository.class);
  private final MongoTemplate mongoTemplate = mock(MongoTemplate.class);
  private final ZerodhaCredentialRepository credentialRepository =
      mock(ZerodhaCredentialRepository.class);
  private final CredentialCryptoService cryptoService = mock(CredentialCryptoService.class);
  private final AnalyticsEventService analyticsEventService = mock(AnalyticsEventService.class);
  private final KiteConnect kite = mock(KiteConnect.class);
  private final ZerodhaService service =
      spy(
          new ZerodhaService(
              repository,
              mongoTemplate,
              credentialRepository,
              cryptoService,
              analyticsEventService));

  private void setup() throws Exception, KiteException {
    stubCredentials("u");
    doReturn(kite).when(service).createClient("key");
    User user = new User();
    user.accessToken = "token";
    when(kite.generateSession("request", "secret")).thenReturn(user);
  }

  private void stubCredentials(String userId) {
    ZerodhaCredentialDocument doc =
        ZerodhaCredentialDocument.builder()
            .userId(userId)
            .encryptedApiKey("enc-key")
            .encryptedApiSecret("enc-secret")
            .apiKeyMasked("••••")
            .build();
    when(credentialRepository.findByUserId(userId)).thenReturn(Optional.of(doc));
    when(cryptoService.decrypt("enc-key")).thenReturn("key");
    when(cryptoService.decrypt("enc-secret")).thenReturn("secret");
  }

  @Test
  void replacesOnlyZerodhaAfterAllFetches() throws Exception, KiteException {
    setup();
    Holding holding = new Holding();
    holding.tradingSymbol = "GOLDBEES";
    holding.quantity = 2;
    holding.averagePrice = 10.0;
    holding.lastPrice = 15.0;
    MFHolding fund = new MFHolding();
    fund.fund = "Fund";
    fund.quantity = 3;
    fund.averagePrice = 10;
    fund.lastPrice = 12;
    Margin margin = new Margin();
    margin.available = new Margin.Available();
    margin.available.cash = "42.5";
    when(kite.getHoldings()).thenReturn(List.of(holding));
    when(kite.getMFHoldings()).thenReturn(List.of(fund));
    when(kite.getMargins("equity")).thenReturn(margin);
    InvestmentEntry manual = InvestmentEntry.builder().source("MANUAL").name("keep").build();
    InvestmentEntry old = InvestmentEntry.builder().source("ZERODHA").name("old").build();
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .userId("u")
            .investments(new ArrayList<>(List.of(manual, old)))
            .build();
    when(repository.findByUserId("u")).thenReturn(Optional.of(profile));
    var result = service.syncPortfolio("u", "request");
    assertEquals(1, result.equitiesCount());
    assertEquals(1, result.mutualFundsCount());
    assertEquals(42.5, result.cashBalance());
    ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
    ArgumentCaptor<Query> query = ArgumentCaptor.forClass(Query.class);
    verify(mongoTemplate)
        .upsert(query.capture(), update.capture(), eq(FinancialProfileDocument.class));
    assertEquals("u", query.getValue().getQueryObject().get("userId"));
    var fields = (org.bson.Document) update.getValue().getUpdateObject().get("$set");
    assertEquals(2, fields.size());
    assertNotNull(fields.get("updatedAt"));
    List<?> investments = (List<?>) fields.get("investments");
    assertEquals(4, investments.size());
    assertSame(manual, investments.getFirst());
    InvestmentEntry equity = (InvestmentEntry) investments.get(1);
    assertEquals("ETF", equity.getInvestmentType());
    assertEquals(List.of("LIQUID", "DOMESTIC", "METALS"), equity.getCategories());
    assertEquals(
        List.of("LIQUID", "DOMESTIC"), ((InvestmentEntry) investments.get(2)).getCategories());
    assertEquals(
        List.of("LIQUID", "DOMESTIC"), ((InvestmentEntry) investments.get(3)).getCategories());
    assertEquals(30.0, equity.getCurrentValue());
    verify(repository, never()).save(any());
    verify(analyticsEventService).trackZerodhaSync("u", true);
  }

  @Test
  void resyncKeepsEquityIdAndCreatedAtByIsin() throws Exception, KiteException {
    setup();
    Holding holding = new Holding();
    holding.tradingSymbol = "GOLDBEES";
    holding.isin = "INF204K01N19";
    holding.quantity = 2;
    holding.averagePrice = 10.0;
    holding.lastPrice = 15.0;
    when(kite.getHoldings()).thenReturn(List.of(holding));
    when(kite.getMFHoldings()).thenReturn(List.of());
    when(kite.getMargins("equity")).thenReturn(cashMargin("42.5"));
    Instant priorCreatedAt = Instant.parse("2025-01-01T00:00:00Z");
    InvestmentEntry prior =
        InvestmentEntry.builder()
            .id("eq-1")
            .name("GOLDBEES")
            .investmentType("ETF")
            .isin("INF204K01N19")
            .source("ZERODHA")
            .createdAt(priorCreatedAt)
            .build();
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .userId("u")
            .investments(new ArrayList<>(List.of(prior)))
            .build();
    when(repository.findByUserId("u")).thenReturn(Optional.of(profile));
    var result = service.syncPortfolio("u", "request");
    assertEquals(1, result.equitiesCount());
    InvestmentEntry equity = (InvestmentEntry) syncedInvestments().get(0);
    assertEquals("eq-1", equity.getId());
    assertEquals(priorCreatedAt, equity.getCreatedAt());
    assertEquals(30.0, equity.getCurrentValue());
  }

  @Test
  void resyncKeepsMutualFundIdAndCreatedAtByFolioAndName() throws Exception, KiteException {
    setup();
    when(kite.getHoldings()).thenReturn(List.of());
    MFHolding fund = new MFHolding();
    fund.fund = "HDFC Flexi Cap";
    fund.folio = "12345678";
    fund.quantity = 3;
    fund.averagePrice = 10;
    fund.lastPrice = 12;
    when(kite.getMFHoldings()).thenReturn(List.of(fund));
    when(kite.getMargins("equity")).thenReturn(cashMargin("42.5"));
    Instant priorCreatedAt = Instant.parse("2025-01-01T00:00:00Z");
    InvestmentEntry prior =
        InvestmentEntry.builder()
            .id("mf-1")
            .name("HDFC Flexi Cap")
            .investmentType("EQUITY")
            .folio("12345678")
            .source("ZERODHA")
            .createdAt(priorCreatedAt)
            .build();
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .userId("u")
            .investments(new ArrayList<>(List.of(prior)))
            .build();
    when(repository.findByUserId("u")).thenReturn(Optional.of(profile));
    service.syncPortfolio("u", "request");
    List<?> investments = syncedInvestments();
    assertEquals(2, investments.size());
    InvestmentEntry fundEntry = (InvestmentEntry) investments.get(0);
    assertEquals("mf-1", fundEntry.getId());
    assertEquals(priorCreatedAt, fundEntry.getCreatedAt());
    assertEquals(36.0, fundEntry.getCurrentValue());
  }

  @Test
  void resyncKeepsCashIdByTypeAndName() throws Exception, KiteException {
    setup();
    when(kite.getHoldings()).thenReturn(List.of());
    when(kite.getMFHoldings()).thenReturn(List.of());
    when(kite.getMargins("equity")).thenReturn(cashMargin("42.5"));
    Instant priorCreatedAt = Instant.parse("2025-01-01T00:00:00Z");
    InvestmentEntry prior =
        InvestmentEntry.builder()
            .id("cash-1")
            .name("Zerodha Trading Balance")
            .investmentType("CASH_EQUIVALENT")
            .source("ZERODHA")
            .createdAt(priorCreatedAt)
            .build();
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .userId("u")
            .investments(new ArrayList<>(List.of(prior)))
            .build();
    when(repository.findByUserId("u")).thenReturn(Optional.of(profile));
    service.syncPortfolio("u", "request");
    InvestmentEntry cash = (InvestmentEntry) syncedInvestments().get(0);
    assertEquals("cash-1", cash.getId());
    assertEquals(priorCreatedAt, cash.getCreatedAt());
    assertEquals(42.5, cash.getCurrentValue());
  }

  /** A sold ZERODHA holding that vanishes on re-sync prunes the goal allocations that pinned it. */
  @Test
  void resyncPrunesGoalAllocationsToSoldZerodhaHoldings() throws Exception, KiteException {
    setup();
    when(kite.getHoldings()).thenReturn(List.of());
    when(kite.getMFHoldings()).thenReturn(List.of());
    when(kite.getMargins("equity")).thenReturn(cashMargin("42.5"));
    InvestmentEntry sold =
        InvestmentEntry.builder()
            .id("eq-sold")
            .name("SOLD STOCK")
            .investmentType("EQUITY")
            .source("ZERODHA")
            .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
            .build();
    GoalEntry goal =
        GoalEntry.builder()
            .id("g-ef")
            .name("Emergency")
            .category("EMERGENCY")
            .targetAmount(100000.0)
            .targetAmountInr(100000.0)
            .currency("INR")
            .targetDate(LocalDate.now().plusMonths(12))
            .allocations(
                new ArrayList<>(
                    List.of(
                        GoalAllocation.builder()
                            .assetType("INVESTMENT")
                            .assetId("eq-sold")
                            .allocationPct(50.0)
                            .build())))
            .build();
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .userId("u")
            .investments(new ArrayList<>(List.of(sold)))
            .goals(List.of(goal))
            .build();
    when(repository.findByUserId("u")).thenReturn(Optional.of(profile));

    service.syncPortfolio("u", "request");

    // The same Update that replaces investments also carries the pruned goals array.
    ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
    verify(mongoTemplate)
        .upsert(any(Query.class), update.capture(), eq(FinancialProfileDocument.class));
    org.bson.Document fields =
        (org.bson.Document) update.getValue().getUpdateObject().get("$set");
    List<GoalEntry> goals = (List<GoalEntry>) fields.get("goals");
    assertNotNull(goals);
    assertEquals(1, goals.size());
    assertEquals(0, goals.get(0).getAllocations().size());
  }

  /** A re-sync with no sold holdings leaves the goals array untouched (no goals write). */
  @Test
  void resyncWithNothingSoldDoesNotWriteGoals() throws Exception, KiteException {
    setup();
    when(kite.getHoldings()).thenReturn(List.of());
    when(kite.getMFHoldings()).thenReturn(List.of());
    when(kite.getMargins("equity")).thenReturn(cashMargin("42.5"));
    InvestmentEntry held =
        InvestmentEntry.builder()
            .id("cash-kept")
            .name("Zerodha Trading Balance")
            .investmentType("CASH_EQUIVALENT")
            .source("ZERODHA")
            .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
            .build();
    GoalEntry goal =
        GoalEntry.builder()
            .id("g-ef")
            .name("Emergency")
            .category("EMERGENCY")
            .targetAmount(100000.0)
            .targetAmountInr(100000.0)
            .currency("INR")
            .targetDate(LocalDate.now().plusMonths(12))
            .allocations(
                new ArrayList<>(
                    List.of(
                        GoalAllocation.builder()
                            .assetType("INVESTMENT")
                            .assetId("cash-kept")
                            .allocationPct(50.0)
                            .build())))
            .build();
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .userId("u")
            .investments(new ArrayList<>(List.of(held)))
            .goals(List.of(goal))
            .build();
    when(repository.findByUserId("u")).thenReturn(Optional.of(profile));

    service.syncPortfolio("u", "request");

    // The cash entry keeps its id, so no allocation is pruned and the Update only touches
    // investments + updatedAt — never the goals array.
    ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
    verify(mongoTemplate)
        .upsert(any(Query.class), update.capture(), eq(FinancialProfileDocument.class));
    org.bson.Document fields =
        (org.bson.Document) update.getValue().getUpdateObject().get("$set");
    assertFalse(fields.containsKey("goals"));
    List<?> investments = (List<?>) fields.get("investments");
    assertEquals(1, investments.size());
    assertEquals("cash-kept", ((InvestmentEntry) investments.get(0)).getId());
  }

  @Test
  void duplicateExistingZerodhaEntriesKeepFirstIdentity() throws Exception, KiteException {
    setup();
    Holding holding = new Holding();
    holding.tradingSymbol = "GOLDBEES";
    holding.isin = "INF204K01N19";
    holding.quantity = 2;
    holding.averagePrice = 10.0;
    holding.lastPrice = 15.0;
    when(kite.getHoldings()).thenReturn(List.of(holding));
    when(kite.getMFHoldings()).thenReturn(List.of());
    when(kite.getMargins("equity")).thenReturn(cashMargin("42.5"));
    InvestmentEntry first =
        InvestmentEntry.builder()
            .id("eq-first")
            .name("GOLDBEES")
            .investmentType("ETF")
            .isin("INF204K01N19")
            .source("ZERODHA")
            .createdAt(Instant.parse("2025-01-01T00:00:00Z"))
            .build();
    InvestmentEntry second =
        InvestmentEntry.builder()
            .id("eq-second")
            .name("GOLDBEES")
            .investmentType("ETF")
            .isin("INF204K01N19")
            .source("ZERODHA")
            .createdAt(Instant.parse("2026-01-01T00:00:00Z"))
            .build();
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .userId("u")
            .investments(new ArrayList<>(List.of(first, second)))
            .build();
    when(repository.findByUserId("u")).thenReturn(Optional.of(profile));
    service.syncPortfolio("u", "request");
    List<?> investments = syncedInvestments();
    assertEquals(2, investments.size());
    InvestmentEntry equity = (InvestmentEntry) investments.get(0);
    assertEquals("eq-first", equity.getId());
    assertEquals(Instant.parse("2025-01-01T00:00:00Z"), equity.getCreatedAt());
  }

  @Test
  void failedFetchDoesNotReadOrModifyProfile() throws Exception, KiteException {
    setup();
    when(kite.getHoldings()).thenReturn(List.of());
    when(kite.getMFHoldings()).thenThrow(new KiteException("sensitive", 403));
    assertThrows(
        ZerodhaService.ZerodhaException.class, () -> service.syncPortfolio("u", "request"));
    verifyNoInteractions(repository);
    verifyNoInteractions(mongoTemplate);
    verify(analyticsEventService).trackZerodhaSync("u", false);
  }

  @Test
  void malformedMarginDoesNotModifyProfile() throws Exception, KiteException {
    setup();
    when(kite.getHoldings()).thenReturn(List.of());
    when(kite.getMFHoldings()).thenReturn(List.of());
    Margin margin = new Margin();
    margin.net = "invalid";
    when(kite.getMargins("equity")).thenReturn(margin);
    assertThrows(
        ZerodhaService.ZerodhaException.class, () -> service.syncPortfolio("u", "request"));
    verifyNoInteractions(repository);
    verifyNoInteractions(mongoTemplate);
  }

  @Test
  void authenticationFailureReturns401WithSettingsHint() throws Exception, KiteException {
    setup();
    when(kite.generateSession("request", "secret"))
        .thenThrow(new KiteException("unauthorized", 403));

    ZerodhaService.ZerodhaException error =
        assertThrows(
            ZerodhaService.ZerodhaException.class, () -> service.syncPortfolio("u", "request"));

    assertEquals(401, error.getStatus());
    assertEquals(
        "Zerodha authentication failed. Check your API Key and API Secret in Settings, "
            + "then try again.",
        error.getMessage());
    verifyNoInteractions(mongoTemplate);
  }

  @Test
  void missingCredentialsFailWith503() {
    when(credentialRepository.findByUserId("u")).thenReturn(Optional.empty());

    ZerodhaService.ZerodhaException error =
        assertThrows(ZerodhaService.ZerodhaException.class, () -> service.getLoginUrl("u"));

    assertEquals(503, error.getStatus());
    assertEquals(
        "Zerodha API Key and Secret are not configured. "
            + "Please add them in Settings first.",
        error.getMessage());
    verifyNoInteractions(repository);
  }

  @Test
  void decryptionFailureFailsWith422() throws Exception, KiteException {
    stubCredentials("u");
    when(cryptoService.decrypt("enc-key"))
        .thenThrow(new CredentialCryptoService.CredentialCryptoException("bad ciphertext"));

    ZerodhaService.ZerodhaException error =
        assertThrows(
            ZerodhaService.ZerodhaException.class, () -> service.syncPortfolio("u", "request"));

    assertEquals(422, error.getStatus());
    assertEquals(
        "Stored Zerodha credentials could not be decrypted. Please re-save them in Settings.",
        error.getMessage());
    verifyNoInteractions(repository);
    verifyNoInteractions(mongoTemplate);
    verifyNoInteractions(analyticsEventService);
  }

  @Test
  void savesCredentialsEncryptedAndMasksLongApiKey() {
    when(credentialRepository.findByUserId("u")).thenReturn(Optional.empty());
    when(cryptoService.encrypt("abcdefgh1234")).thenReturn("enc-key");
    when(cryptoService.encrypt("secret-value")).thenReturn("enc-secret");
    when(credentialRepository.save(any(ZerodhaCredentialDocument.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    ZerodhaService.CredentialStatus status =
        service.saveCredentials("u", "  abcdefgh1234 ", " secret-value ");

    assertTrue(status.configured());
    assertEquals("abcd••••1234", status.apiKeyMasked());
    ArgumentCaptor<ZerodhaCredentialDocument> saved =
        ArgumentCaptor.forClass(ZerodhaCredentialDocument.class);
    verify(credentialRepository).save(saved.capture());
    assertEquals("u", saved.getValue().getUserId());
    assertEquals("enc-key", saved.getValue().getEncryptedApiKey());
    assertEquals("enc-secret", saved.getValue().getEncryptedApiSecret());
    assertEquals("abcd••••1234", saved.getValue().getApiKeyMasked());
  }

  @Test
  void savingCredentialsPreservesExistingDocumentIdAndCreatedAt() {
    ZerodhaCredentialDocument existing =
        ZerodhaCredentialDocument.builder()
            .id("doc-1")
            .userId("u")
            .createdAt(java.time.Instant.parse("2026-01-01T00:00:00Z"))
            .build();
    when(credentialRepository.findByUserId("u")).thenReturn(Optional.of(existing));
    when(cryptoService.encrypt("short")).thenReturn("enc-short");
    when(cryptoService.encrypt("s3cr3t")).thenReturn("enc-s");
    when(credentialRepository.save(any(ZerodhaCredentialDocument.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    ZerodhaService.CredentialStatus status = service.saveCredentials("u", "short", "s3cr3t");

    assertEquals("••••rt", status.apiKeyMasked());
    ArgumentCaptor<ZerodhaCredentialDocument> saved =
        ArgumentCaptor.forClass(ZerodhaCredentialDocument.class);
    verify(credentialRepository).save(saved.capture());
    assertEquals("doc-1", saved.getValue().getId());
    assertNotNull(saved.getValue().getCreatedAt());
  }

  @Test
  void masksShortApiKeys() {
    when(credentialRepository.findByUserId("u")).thenReturn(Optional.empty());
    when(cryptoService.encrypt(any())).thenReturn("enc");
    when(credentialRepository.save(any(ZerodhaCredentialDocument.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    assertEquals("••••", service.saveCredentials("u", "ab", "s").apiKeyMasked());
    assertEquals("••••cd", service.saveCredentials("u", "abcd", "s").apiKeyMasked());
  }

  @Test
  void rejectsBlankAndWhitespaceCredentials() {
    assertEquals(400, saveWithWhitespaceStatus("my key", "secret"));
    assertEquals(400, saveWithWhitespaceStatus("mykey", "my secret"));
    assertEquals(400, saveWithWhitespaceStatus("", "secret"));
    assertEquals(400, saveWithWhitespaceStatus("mykey", "   "));
    verify(credentialRepository, never()).save(any());
  }

  @Test
  void deletesCredentialsByUserId() {
    service.deleteCredentials("u");

    verify(credentialRepository).deleteByUserId("u");
  }

  @Test
  void credentialStatusReportsConfiguredAndUnconfigured() {
    ZerodhaCredentialDocument doc =
        ZerodhaCredentialDocument.builder()
            .userId("u")
            .apiKeyMasked("abcd••••wxyz")
            .updatedAt(java.time.Instant.parse("2026-02-02T10:00:00Z"))
            .build();
    when(credentialRepository.findByUserId("u")).thenReturn(Optional.of(doc));
    when(credentialRepository.findByUserId("other")).thenReturn(Optional.empty());

    ZerodhaService.CredentialStatus configured = service.getCredentialStatus("u");
    assertTrue(configured.configured());
    assertEquals("abcd••••wxyz", configured.apiKeyMasked());
    assertEquals(java.time.Instant.parse("2026-02-02T10:00:00Z"), configured.updatedAt());

    ZerodhaService.CredentialStatus unconfigured = service.getCredentialStatus("other");
    assertFalse(unconfigured.configured());
    assertNull(unconfigured.apiKeyMasked());
    assertNull(unconfigured.updatedAt());
  }

  private int saveWithWhitespaceStatus(String apiKey, String apiSecret) {
    return assertThrows(
            ZerodhaService.ZerodhaException.class,
            () -> service.saveCredentials("u", apiKey, apiSecret))
        .getStatus();
  }

  private Margin cashMargin(String cash) {
    Margin margin = new Margin();
    margin.available = new Margin.Available();
    margin.available.cash = cash;
    return margin;
  }

  private List<?> syncedInvestments() {
    ArgumentCaptor<Update> update = ArgumentCaptor.forClass(Update.class);
    verify(mongoTemplate)
        .upsert(any(Query.class), update.capture(), eq(FinancialProfileDocument.class));
    org.bson.Document fields =
        (org.bson.Document) update.getValue().getUpdateObject().get("$set");
    return (List<?>) fields.get("investments");
  }
}
