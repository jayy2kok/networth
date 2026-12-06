package com.networth.mcp;

import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Registers the portfolio tool objects with the MCP server. */
@Configuration
public class ToolConfiguration {
  /**
   * Collects every {@code @Tool} method on the portfolio facade.
   *
   * @param tools portfolio tool facade
   * @return callback provider consumed by the MCP server
   */
  @Bean
  ToolCallbackProvider portfolioToolCallbacks(PortfolioTools tools) {
    return MethodToolCallbackProvider.builder().toolObjects(tools).build();
  }
}
