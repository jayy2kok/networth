package com.networth.mcp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Boots the MCP server that exposes owner-scoped net-worth tools. */
@SpringBootApplication
public class NetworthMcpApplication {
  /**
   * Starts the Spring Boot application.
   *
   * @param args command-line arguments
   */
  public static void main(String[] args) {
    SpringApplication.run(NetworthMcpApplication.class, args);
  }
}
