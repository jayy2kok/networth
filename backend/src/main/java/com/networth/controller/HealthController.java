package com.networth.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Unauthenticated liveness endpoint used by Coolify/Traefik health checks. */
@RestController
@Tag(name = "Health")
public class HealthController {

  /** Reports unauthenticated service health. */
  @GetMapping("/api/health")
  @Operation(operationId = "getHealth", summary = "Unauthenticated health check")
  public Map<String, String> health() {
    return Map.of("status", "ok");
  }
}
