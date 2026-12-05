package com.networth.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/**
 * Web client configuration. Provides a RestClient.Builder bean for outbound HTTP calls (casparser
 * sidecar, mfapi.in).
 */
@Configuration
public class WebConfig {

  /** Provides the shared HTTP client builder used by outbound integrations. */
  @Bean
  public RestClient.Builder restClientBuilder() {
    return RestClient.builder();
  }
}
