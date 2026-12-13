package com.networth.controller;

import com.networth.model.document.CasAutoKeyDocument;
import com.networth.security.AuthConstants;
import com.networth.security.DemoActionGuard;
import com.networth.service.CasAutoKeyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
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
 * Owner-scoped CAS auto-import token management: create (show-once token for the user's own Google
 * Apps Script), list, revoke, and purge revoked tokens. Requires ROLE_USER outside the {@code dev}
 * profile; the demo account is blocked from creating or revoking tokens via {@link
 * DemoActionGuard}.
 */
@RestController
@RequestMapping("/api/cas/auto-keys")
@RequiredArgsConstructor
@Tag(name = "Mutual Funds")
public class CasAutoKeyController {

  private final CasAutoKeyService service;

  /** Creates a new CAS auto-import token and returns its one-time plaintext value. */
  @PostMapping
  @Operation(
      operationId = "createCasAutoKey",
      summary = "Create a show-once scoped CAS auto-import token")
  public ResponseEntity<CreatedCasAutoKeyResponse> create(
      HttpServletRequest request, @Valid @RequestBody CreateCasAutoKeyRequest body) {
    DemoActionGuard.rejectIfDemo(
        request, "CAS auto-import token management is disabled in demo mode");
    CasAutoKeyService.CreatedKey created = service.create(userId(request), body.label());
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(new CreatedCasAutoKeyResponse(toResponse(created.key()), created.plaintextKey()));
  }

  /** Lists CAS auto-import token metadata for the authenticated user. */
  @GetMapping
  @Operation(operationId = "listCasAutoKeys", summary = "List CAS auto-import token metadata")
  public List<CasAutoKeyResponse> list(HttpServletRequest request) {
    return service.list(userId(request)).stream().map(this::toResponse).toList();
  }

  /**
   * Revokes a CAS auto-import token owned by the authenticated user. With {@code permanent=true} it
   * deletes an already-revoked token so stale entries can be cleared from the list.
   */
  @DeleteMapping("/{id}")
  @Operation(
      operationId = "revokeCasAutoKey",
      summary = "Revoke a CAS auto-import token (permanent=true deletes a revoked token)")
  public ResponseEntity<Void> revoke(
      HttpServletRequest request,
      @PathVariable String id,
      @RequestParam(name = "permanent", defaultValue = "false") boolean permanent) {
    DemoActionGuard.rejectIfDemo(
        request, "CAS auto-import token management is disabled in demo mode");
    if (permanent) {
      service.deleteRevoked(userId(request), id);
    } else {
      service.revoke(userId(request), id);
    }
    return ResponseEntity.noContent().build();
  }

  /** Maps invalid token requests to a bad-request response. */
  @ExceptionHandler(IllegalArgumentException.class)
  public ResponseEntity<Map<String, String>> invalidRequest(IllegalArgumentException exception) {
    return ResponseEntity.badRequest().body(Map.of("error", exception.getMessage()));
  }

  private String userId(HttpServletRequest request) {
    return (String) request.getAttribute(AuthConstants.CURRENT_USER_ID_ATTR);
  }

  private CasAutoKeyResponse toResponse(CasAutoKeyDocument key) {
    return new CasAutoKeyResponse(
        key.getId(),
        key.getKeyId(),
        key.getLabel(),
        key.getCreatedAt(),
        key.getLastUsedAt(),
        key.getRevokedAt());
  }

  /** Request body for creating a CAS auto-import token. */
  public record CreateCasAutoKeyRequest(
      @NotBlank @Size(max = 80) String label) {}

  /** Metadata describing a CAS auto-import token. */
  public record CasAutoKeyResponse(
      String id,
      String keyId,
      String label,
      Instant createdAt,
      Instant lastUsedAt,
      Instant revokedAt) {}

  /** Response containing token metadata and the one-time plaintext token. */
  public record CreatedCasAutoKeyResponse(CasAutoKeyResponse key, String plaintextKey) {}
}