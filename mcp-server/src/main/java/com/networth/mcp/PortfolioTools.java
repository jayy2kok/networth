package com.networth.mcp;

import com.networth.mcp.security.McpApiKeyFilter;
import com.networth.mcp.service.PortfolioReadService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Exposes owner-scoped portfolio reads as MCP tools. */
@Component
public class PortfolioTools {
  private final PortfolioReadService portfolioReadService;

  /**
   * Creates the tool facade backed by the given read service.
   *
   * @param portfolioReadService service used for all owner-scoped reads
   */
  public PortfolioTools(PortfolioReadService portfolioReadService) {
    this.portfolioReadService = portfolioReadService;
  }

  /**
   * Returns the aggregate financial summary for the authenticated owner.
   *
   * @return totals, metadata, and data-quality warnings
   */
  @Tool(
      description =
          "Get the authenticated owner's current financial summary. Totals are based on stored INR"
              + " values and include warnings for limitations.")
  public Map<String, Object> getFinancialSummary() {
    return portfolioReadService.summary(ownerId());
  }

  /**
   * Lists the authenticated owner's holdings with an optional type filter.
   *
   * @param investmentType optional investment type filter, such as EQUITY or ETF
   * @param limit maximum holdings to return, from 1 through 100
   * @return bounded holdings, metadata, and data-quality warnings
   */
  @Tool(
      description =
          "Get a bounded list of the authenticated owner's portfolio holdings. Stored values are"
              + " observations and may not be live prices.")
  public Map<String, Object> getPortfolioHoldings(
      @ToolParam(
              description = "Optional investment type filter, such as EQUITY or ETF.",
              required = false)
          String investmentType,
      @ToolParam(description = "Maximum holdings to return, from 1 through 100.", required = false)
          int limit) {
    return portfolioReadService.holdings(ownerId(), investmentType, limit);
  }

  /**
   * Returns a bounded net-worth snapshot history for the authenticated owner.
   *
   * @param from optional inclusive ISO-8601 start date
   * @param to optional inclusive ISO-8601 end date
   * @param limit maximum snapshots to return, from 1 through 100
   * @return snapshot values, metadata, and data-quality warnings
   */
  @Tool(
      description =
          "Get a bounded history of the authenticated owner's aggregate net-worth snapshots."
              + " Snapshot changes are not investment returns.")
  public Map<String, Object> getNetworthHistory(
      @ToolParam(
              description = "Optional inclusive start date in ISO-8601 YYYY-MM-DD format.",
              required = false)
          String from,
      @ToolParam(
              description = "Optional inclusive end date in ISO-8601 YYYY-MM-DD format.",
              required = false)
          String to,
      @ToolParam(description = "Maximum snapshots to return, from 1 through 100.", required = false)
          int limit) {
    return portfolioReadService.history(ownerId(), from, to, limit);
  }

  /**
   * Returns the authenticated owner's savings goals with derived progress metrics.
   *
   * @return bounded goals, metadata, and data-quality warnings
   */
  @Tool(
      description =
          "Get the authenticated owner's savings goals with funding progress, required monthly"
              + " contribution, status, and projected completion. Projections assume the owner's"
              + " expected annual return and zero additional contributions.")
  public Map<String, Object> getFinancialGoals() {
    return portfolioReadService.goals(ownerId());
  }

  private String ownerId() {
    ServletRequestAttributes attributes =
        (ServletRequestAttributes) RequestContextHolder.currentRequestAttributes();
    HttpServletRequest request = attributes.getRequest();
    return (String) request.getAttribute(McpApiKeyFilter.OWNER_ID_ATTRIBUTE);
  }
}
