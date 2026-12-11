package com.networth.controller;

import com.networth.init.DemoDataSeeder;
import com.networth.model.document.UserDocument;
import com.networth.security.AuthConstants;
import com.networth.security.JwtService;
import com.networth.security.OneTimeCodeService;
import com.networth.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Handles browser authentication, one-time code exchange, demo login, and logout. */
@RestController
@RequestMapping("/api/auth")
@Tag(name = "Authentication")
public class AuthController {

  private final UserService userService;
  private final OneTimeCodeService oneTimeCodeService;
  private final JwtService jwtService;
  private final DemoDataSeeder demoDataSeeder;
  private final boolean demoEnabled;

  /** Creates the controller with its auth collaborators and the demo-mode switch. */
  public AuthController(
      UserService userService,
      OneTimeCodeService oneTimeCodeService,
      JwtService jwtService,
      DemoDataSeeder demoDataSeeder,
      @Value("${app.auth.demo-enabled:true}") boolean demoEnabled) {
    this.userService = userService;
    this.oneTimeCodeService = oneTimeCodeService;
    this.jwtService = jwtService;
    this.demoDataSeeder = demoDataSeeder;
    this.demoEnabled = demoEnabled;
  }

  /** Returns whether the public demo account is enabled. */
  @GetMapping("/config")
  @Operation(operationId = "getAuthConfig", summary = "Get public authentication configuration")
  public ResponseEntity<AuthConfigResponse> getAuthConfig() {
    return ResponseEntity.ok(new AuthConfigResponse(demoEnabled));
  }

  /** Signs the visitor into the shared public demo account. */
  @PostMapping("/demo")
  @Operation(operationId = "loginDemo", summary = "Sign in to the public demo account")
  public ResponseEntity<?> loginDemo() {
    if (!demoEnabled) {
      return ResponseEntity.status(HttpStatus.FORBIDDEN)
          .body(Map.of("error", "Demo account is disabled"));
    }
    UserDocument user = demoDataSeeder.ensureSeeded();
    String token = jwtService.generateToken(user.getId(), user.getEmail(), true);
    return ResponseEntity.ok(new ExchangeResponse(token, user));
  }

  /** Returns the currently authenticated user. */
  @GetMapping("/me")
  @Operation(operationId = "getCurrentUser", summary = "Get current authenticated user")
  public ResponseEntity<UserDocument> getCurrentUser(HttpServletRequest request) {
    String userId = (String) request.getAttribute(AuthConstants.CURRENT_USER_ID_ATTR);
    if (userId == null) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
    }
    return ResponseEntity.ok(userService.getById(userId));
  }

  /** Exchanges a one-time login code for a JWT and user profile. */
  @PostMapping("/exchange")
  @Operation(
      operationId = "exchangeAuthorizationCode",
      summary = "Exchange a one-time login code for a JWT")
  public ResponseEntity<?> exchange(@RequestBody ExchangeRequest body) {
    if (body == null || body.code() == null || body.code().isBlank()) {
      return unauthorized();
    }
    Optional<String> userId = oneTimeCodeService.consume(body.code());
    if (userId.isEmpty()) {
      return unauthorized();
    }
    UserDocument user = userService.getById(userId.get());
    String token = jwtService.generateToken(user.getId(), user.getEmail());
    return ResponseEntity.ok(new ExchangeResponse(token, user));
  }

  /** Logs out by returning a response that tells the client to discard its token. */
  @PostMapping("/logout")
  @Operation(operationId = "logout", summary = "Logout (stateless — discard the client-side token)")
  public ResponseEntity<Void> logout() {
    return ResponseEntity.noContent().build();
  }

  private static ResponseEntity<Map<String, String>> unauthorized() {
    return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
        .body(Map.of("error", "Invalid or expired code"));
  }

  /** Request body carrying the one-time authorization code. */
  public record ExchangeRequest(String code) {}

  /** Response containing a JWT and the authenticated user. */
  public record ExchangeResponse(String token, UserDocument user) {}

  /** Response describing whether the public demo account is enabled. */
  public record AuthConfigResponse(boolean demoEnabled) {}
}
