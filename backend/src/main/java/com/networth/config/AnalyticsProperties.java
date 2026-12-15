package com.networth.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Configuration for user-activity analytics events forwarded to a self-hosted Umami instance.
 *
 * <p>When both {@code umamiUrl} and {@code websiteId} are unset (the default in dev), analytics
 * are disabled and no events are sent.
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.analytics")
public class AnalyticsProperties {

  /** Base URL of the self-hosted Umami server, e.g. {@code https://analytics.example.org}. */
  private String umamiUrl = "";

  /** Umami website id (not a secret) that events are attributed to. */
  private String websiteId = "";

  /** Host reported on events (the app origin), used by Umami for domain filtering. */
  private String hostname = "";

  /** Whether analytics delivery is active (requires both the Umami URL and website id). */
  public boolean isEnabled() {
    return isNotBlank(umamiUrl) && isNotBlank(websiteId);
  }

  private static boolean isNotBlank(String value) {
    return value != null && !value.isBlank();
  }
}