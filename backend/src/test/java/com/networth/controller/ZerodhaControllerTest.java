package com.networth.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.networth.exception.DemoModeException;
import com.networth.security.AuthConstants;
import com.networth.service.ZerodhaService;
import java.net.URI;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;

class ZerodhaControllerTest {
  private static final String DEFAULT_FRONTEND = "https://networth.vercel.app";
  private static final String ALLOWED_ORIGINS = "https://networth.vercel.app, http://localhost:5050";

  private final ZerodhaService service = mock(ZerodhaService.class);
  private final ZerodhaController controller =
      new ZerodhaController(service, DEFAULT_FRONTEND + "/", ALLOWED_ORIGINS);

  private static MockHttpServletRequest authenticatedRequest(String userId) {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setAttribute(AuthConstants.CURRENT_USER_ID_ATTR, userId);
    return request;
  }

  private static MockHttpServletRequest demoRequest(String userId) {
    MockHttpServletRequest request = authenticatedRequest(userId);
    request.setAttribute(AuthConstants.IS_DEMO_USER_ATTR, true);
    return request;
  }

  @Test
  void loginResponseIncludesConfiguredAndUrl() {
    when(service.getLoginUrl("user-1")).thenReturn("https://kite.example/login");

    var response = controller.loginUrl(authenticatedRequest("user-1"));

    assertEquals(true, response.get("configured"));
    assertEquals("https://kite.example/login", response.get("loginUrl"));
  }

  @Test
  void unconfiguredIntegrationReturnsServiceUnavailable() {
    var error = new ZerodhaService.ZerodhaException("Zerodha integration is not configured", 503);
    var response = controller.handleZerodha(error);

    assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
    assertEquals("Zerodha integration is not configured", response.getBody().get("error"));
  }

  @Test
  void getCredentialsDelegatesToServiceForRegularUser() {
    var status = new ZerodhaService.CredentialStatus(true, "abcd••••wxyz", null);
    when(service.getCredentialStatus("user-1")).thenReturn(status);

    var response = controller.getCredentials(authenticatedRequest("user-1"));

    assertEquals(status, response);
    assertTrue(response.configured());
  }

  @Test
  void getCredentialsReturnsUnconfiguredForDemoUser() {
    var response = controller.getCredentials(demoRequest("demo"));

    assertFalse(response.configured());
    assertNull(response.apiKeyMasked());
    assertNull(response.updatedAt());
    verifyNoInteractions(service);
  }

  @Test
  void saveCredentialsDelegatesValidatedBody() {
    var status = new ZerodhaService.CredentialStatus(true, "abcd••••wxyz", null);
    when(service.saveCredentials("user-1", "api-key", "api-secret")).thenReturn(status);

    var response =
        controller.saveCredentials(
            authenticatedRequest("user-1"),
            new ZerodhaController.UpsertCredentialsRequest("api-key", "api-secret"));

    assertEquals(status, response);
    verify(service).saveCredentials("user-1", "api-key", "api-secret");
  }

  @Test
  void saveCredentialsIsRejectedForDemoUser() {
    var request = demoRequest("demo");

    DemoModeException error =
        assertThrows(
            DemoModeException.class,
            () ->
                controller.saveCredentials(
                    request,
                    new ZerodhaController.UpsertCredentialsRequest("api-key", "api-secret")));

    assertEquals("Zerodha credential management is disabled in demo mode", error.getMessage());
    verifyNoInteractions(service);
  }

  @Test
  void deleteCredentialsReturnsNoContent() {
    var response = controller.deleteCredentials(authenticatedRequest("user-1"));

    assertEquals(HttpStatus.NO_CONTENT, response.getStatusCode());
    verify(service).deleteCredentials("user-1");
  }

  @Test
  void deleteCredentialsIsRejectedForDemoUser() {
    var request = demoRequest("demo");

    DemoModeException error =
        assertThrows(DemoModeException.class, () -> controller.deleteCredentials(request));

    assertEquals("Zerodha credential management is disabled in demo mode", error.getMessage());
    verifyNoInteractions(service);
  }

  @Test
  void callbackRedirectsToAllowlistedOriginWithQueryParams() {
    var response =
        controller.callback("req-123", "state-456", "http://localhost:5050/", "success", "login");

    assertEquals(HttpStatus.FOUND, response.getStatusCode());
    assertEquals(
        URI.create(
            "http://localhost:5050/investments"
                + "?request_token=req-123&zerodha_state=state-456&status=success&action=login"),
        response.getHeaders().getLocation());
  }

  @Test
  void callbackFallsBackToDefaultFrontendWhenOriginNotAllowlisted() {
    var response =
        controller.callback(
            "req-123", "state-456", "https://evil.example.com", "success", "login");

    assertEquals(HttpStatus.FOUND, response.getStatusCode());
    assertEquals(
        URI.create(
            DEFAULT_FRONTEND
                + "/investments"
                + "?request_token=req-123&zerodha_state=state-456&status=success&action=login"),
        response.getHeaders().getLocation());
  }

  @Test
  void callbackRejectsOriginWithPathOrUserInfoAndFallsBack() {
    var withPath =
        controller.callback(
            "req-1", "state-1", "https://networth.vercel.app/phish", "success", null);
    var withUserInfo =
        controller.callback(
            "req-2", "state-2", "https://user@networth.vercel.app", "success", null);

    assertEquals(
        URI.create(
            DEFAULT_FRONTEND
                + "/investments?request_token=req-1&zerodha_state=state-1&status=success"),
        withPath.getHeaders().getLocation());
    assertEquals(
        URI.create(
            DEFAULT_FRONTEND
                + "/investments?request_token=req-2&zerodha_state=state-2&status=success"),
        withUserInfo.getHeaders().getLocation());
  }

  @Test
  void callbackEncodesSpecialCharactersInQueryParameters() {
    var response = controller.callback("a+b&c={d}", "st=1", null, "success", null);

    assertEquals(HttpStatus.FOUND, response.getStatusCode());
    URI location = response.getHeaders().getLocation();
    assertNotNull(location);
    assertEquals(
        "https://networth.vercel.app/investments"
            + "?request_token=a%2Bb%26c%3D%7Bd%7D&zerodha_state=st%3D1&status=success",
        location.toString());
  }
}
