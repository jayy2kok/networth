package com.networth;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Spring Boot entry point for the Net Worth backend application. */
@SpringBootApplication
@EnableScheduling // Phase 4: enables monthly auto-snapshot cron
public class NetworthApplication {
  /** Starts the Spring Boot application. */
  public static void main(String[] args) {
    SpringApplication.run(NetworthApplication.class, args);
  }
}
