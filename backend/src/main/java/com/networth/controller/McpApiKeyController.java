package com.networth.controller;

import com.networth.model.document.McpApiKeyDocument;
import com.networth.security.AuthConstants;
import com.networth.security.DemoActionGuard;
import com.networth.service.McpApiKeyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Owner-scoped MCP API key management: create (show-once secret), list, revoke, and purge revoked
 * keys. Requires JWT authentication outside the {@code dev} profile; all operations resolve the
 * owner from {@link com.networth.security.AuthConstants#CURRENT_USER_ID_ATTR}. Not designed for
 * multi-user tenancy.
 */
@RestController
@RequestMapping("/api/mcp-keys")
@RequiredArgsConstructor
@Tag(name = "MCP API Keys")
public class McpApiKeyController {

  private final McpApiKeyService service;

  /** Creates a new MCP API key and returns its one-time plaintext value. */
  @PostMapping
  @Operation(operationId = "createMcpApiKey", summary = "Create a show-once MCP API key")
  public ResponseEntity<CreatedKeyResponse> create(
      HttpServletRequest request, @Valid @RequestBody CreateKeyRequest body) {
    DemoActionGuard.rejectIfDemo(request, "MCP API key management is disabled in demo mode");
    McpApiKeyService.CreatedKey created =
        service.create(userId(request), body.label(), body.scopes(), body.expiresAt());
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(new CreatedKeyResponse(toResponse(created.key()), created.plaintextKey()));
  }

  /** Lists MCP API key metadata for the authenticated user. */
  @GetMapping
  @Operation(operationId = "listMcpApiKeys", summary = "List MCP API key metadata")
  public List<KeyResponse> list(HttpServletRequest request) {
    return service.list(userId(request)).stream().map(this::toResponse).toList();
  }

  /**
   * Revokes an MCP API key owned by the authenticated user. With {@code permanent=true} it deletes
   * an already-revoked key so stale entries can be cleared from the list.
   */
  @DeleteMapping("/{id}")
  @Operation(
      operationId = "revokeMcpApiKey",
      summary = "Revoke an MCP API key (permanent=true deletes a revoked key)")
  public ResponseEntity<Void> revoke(
      HttpServletRequest request,
      @PathVariable String id,
      @RequestParam(name = "permanent", defaultValue = "false") boolean permanent) {
    DemoActionGuard.rejectIfDemo(request, "MCP API key management is disabled in demo mode");
    if (permanent) {
      service.deleteRevoked(userId(request), id);
    } else {
      service.revoke(userId(request), id);
    }
    return ResponseEntity.noContent().build();
  }

  /** Maps invalid API key requests to a bad-request response. */
  @ExceptionHandler(IllegalArgumentException.class)
  public ResponseEntity<Map<String, String>> invalidRequest(IllegalArgumentException exception) {
    return ResponseEntity.badRequest().body(Map.of("error", exception.getMessage()));
  }

  private String userId(HttpServletRequest request) {
    return (String) request.getAttribute(AuthConstants.CURRENT_USER_ID_ATTR);
  }

  private KeyResponse toResponse(McpApiKeyDocument key) {
    return new KeyResponse(
        key.getId(),
        key.getKeyId(),
        key.getLabel(),
        key.getScopes(),
        key.getCreatedAt(),
        key.getExpiresAt(),
        key.getRevokedAt());
  }

  /** Request body for creating an MCP API key. */
  public record CreateKeyRequest(
      @NotBlank String label, @NotEmpty List<String> scopes, @NotNull Instant expiresAt) {}

  /** Metadata describing an MCP API key. */
  public record KeyResponse(
      String id,
      String keyId,
      String label,
      List<String> scopes,
      Instant createdAt,
      Instant expiresAt,
      Instant revokedAt) {}

  /** Response containing key metadata and the one-time plaintext key. */
  public record CreatedKeyResponse(KeyResponse key, String plaintextKey) {}
}
