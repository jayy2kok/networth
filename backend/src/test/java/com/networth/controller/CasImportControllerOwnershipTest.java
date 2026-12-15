package com.networth.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.networth.exception.ResourceNotFoundException;
import com.networth.model.document.FinancialProfileDocument;
import com.networth.model.document.InvestmentEntry;
import com.networth.model.document.MutualFundTransactionDocument;
import com.networth.repository.FinancialProfileRepository;
import com.networth.repository.MutualFundTransactionRepository;
import com.networth.security.AuthConstants;
import com.networth.service.AnalyticsEventService;
import com.networth.service.CasImportService;
import com.networth.service.CasRateLimitService;
import com.networth.service.NavRefreshScheduler;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class CasImportControllerOwnershipTest {

  private MutualFundTransactionRepository transactionRepository;
  private FinancialProfileRepository financialProfileRepository;
  private CasImportController controller;

  @BeforeEach
  void setUp() {
    CasImportService casImportService = mock(CasImportService.class);
    transactionRepository = mock(MutualFundTransactionRepository.class);
    NavRefreshScheduler navRefreshScheduler = mock(NavRefreshScheduler.class);
    financialProfileRepository = mock(FinancialProfileRepository.class);
    CasRateLimitService casRateLimitService = mock(CasRateLimitService.class);
    controller =
        new CasImportController(
            casImportService,
            transactionRepository,
            navRefreshScheduler,
            financialProfileRepository,
            casRateLimitService,
            mock(AnalyticsEventService.class));
  }

  private static MockHttpServletRequest requestFor(String userId) {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setAttribute(AuthConstants.CURRENT_USER_ID_ATTR, userId);
    return request;
  }

  @Test
  void ownedInvestmentReturnsItsTransactions() {
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .userId("user-1")
            .investments(List.of(InvestmentEntry.builder().id("inv-1").build()))
            .build();
    when(financialProfileRepository.findByUserId("user-1")).thenReturn(Optional.of(profile));
    MutualFundTransactionDocument txn =
        MutualFundTransactionDocument.builder()
            .id("t-1")
            .investmentId("inv-1")
            .type("PURCHASE")
            .build();
    when(transactionRepository.findByInvestmentIdOrderByDateDesc("inv-1")).thenReturn(List.of(txn));

    var response = controller.getTransactions(requestFor("user-1"), "inv-1", "ALL");

    assertEquals(200, response.getStatusCode().value());
    assertEquals(List.of(txn), response.getBody());
    verify(transactionRepository).findByInvestmentIdOrderByDateDesc("inv-1");
  }

  @Test
  void investmentFromAnotherUsersProfileIsRejected() {
    FinancialProfileDocument profile =
        FinancialProfileDocument.builder()
            .userId("user-1")
            .investments(List.of(InvestmentEntry.builder().id("inv-1").build()))
            .build();
    when(financialProfileRepository.findByUserId("user-1")).thenReturn(Optional.of(profile));

    assertThrows(
        ResourceNotFoundException.class,
        () -> controller.getTransactions(requestFor("user-1"), "inv-2", "ALL"));
    verifyNoInteractions(transactionRepository);
  }

  @Test
  void missingProfileIsRejected() {
    when(financialProfileRepository.findByUserId("user-1")).thenReturn(Optional.empty());

    assertThrows(
        ResourceNotFoundException.class,
        () -> controller.getTransactions(requestFor("user-1"), "inv-1", "ALL"));
    verifyNoInteractions(transactionRepository);
  }
}
