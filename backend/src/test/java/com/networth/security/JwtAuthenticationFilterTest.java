package com.networth.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

class JwtAuthenticationFilterTest {

  private static final String SECRET = "test-secret-key-that-is-at-least-32-bytes-long!!";

  @AfterEach
  void clearSecurityContext() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void validBearerTokenSetsContextAndRequestAttribute() throws Exception {
    JwtService jwtService = new JwtService(SECRET, 86_400_000);
    String token = jwtService.generateToken("user-42", "a@b.co");
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("Authorization", "Bearer " + token);

    new JwtAuthenticationFilter(jwtService)
        .doFilter(
            request,
            new MockHttpServletResponse(),
            (req, res) -> {
              assertEquals("user-42", req.getAttribute(AuthConstants.CURRENT_USER_ID_ATTR));
              assertEquals(false, req.getAttribute(AuthConstants.IS_DEMO_USER_ATTR));
              assertNotNull(SecurityContextHolder.getContext().getAuthentication());
              assertEquals(
                  "user-42", SecurityContextHolder.getContext().getAuthentication().getName());
            });
  }

  @Test
  void demoBearerTokenSetsDemoRequestAttribute() throws Exception {
    JwtService jwtService = new JwtService(SECRET, 86_400_000);
    String token = jwtService.generateToken("demo-id", "demo@networth.local", true);
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("Authorization", "Bearer " + token);

    new JwtAuthenticationFilter(jwtService)
        .doFilter(
            request,
            new MockHttpServletResponse(),
            (req, res) -> assertEquals(true, req.getAttribute(AuthConstants.IS_DEMO_USER_ATTR)));
  }

  @Test
  void missingAuthorizationHeaderIsIgnored() throws Exception {
    JwtService jwtService = new JwtService(SECRET, 86_400_000);

    new JwtAuthenticationFilter(jwtService)
        .doFilter(
            new MockHttpServletRequest(),
            new MockHttpServletResponse(),
            (req, res) -> {
              assertNull(req.getAttribute(AuthConstants.CURRENT_USER_ID_ATTR));
              assertNull(SecurityContextHolder.getContext().getAuthentication());
            });
  }

  @Test
  void nonBearerAuthorizationHeaderIsIgnored() throws Exception {
    JwtService jwtService = new JwtService(SECRET, 86_400_000);
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("Authorization", "Basic dXNlcjpwYXNz");

    new JwtAuthenticationFilter(jwtService)
        .doFilter(
            request,
            new MockHttpServletResponse(),
            (req, res) -> {
              assertNull(req.getAttribute(AuthConstants.CURRENT_USER_ID_ATTR));
              assertNull(SecurityContextHolder.getContext().getAuthentication());
            });
  }

  @Test
  void invalidTokenIsIgnored() throws Exception {
    JwtService jwtService = new JwtService(SECRET, 86_400_000);
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("Authorization", "Bearer not.a.jwt");

    new JwtAuthenticationFilter(jwtService)
        .doFilter(
            request,
            new MockHttpServletResponse(),
            (req, res) -> {
              assertNull(req.getAttribute(AuthConstants.CURRENT_USER_ID_ATTR));
              assertNull(SecurityContextHolder.getContext().getAuthentication());
            });
  }
}
