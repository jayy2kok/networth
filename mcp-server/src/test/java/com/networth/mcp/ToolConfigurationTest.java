package com.networth.mcp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

import com.networth.mcp.service.PortfolioReadService;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class ToolConfigurationTest {
  @Test
  void registersAllPortfolioTools() {
    var callbacks =
        new ToolConfiguration()
            .portfolioToolCallbacks(new PortfolioTools(mock(PortfolioReadService.class)))
            .getToolCallbacks();
    var names =
        Arrays.stream(callbacks)
            .map(callback -> callback.getToolDefinition().name())
            .sorted()
            .toList();
    assertEquals(
        java.util.List.of(
            "getFinancialGoals",
            "getFinancialSummary",
            "getNetworthHistory",
            "getPortfolioHoldings"),
        names);
  }
}
