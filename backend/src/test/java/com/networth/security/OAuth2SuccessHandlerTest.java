package com.networth.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.networth.model.document.UserDocument;
import com.networth.repository.UserRepository;
import com.networth.service.AnalyticsEventService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;

@SuppressWarnings("AbbreviationAsWordInName")
class OAuth2SuccessHandlerTest {

  private static final String FRONTEND = "http://localhost:5050/";

  private UserRepository userRepository;
  private OneTimeCodeService codeService;
  private AnalyticsEventService analyticsEventService;
  private MockHttpServletResponse response;

  @BeforeEach
  void setUp() {
    userRepository = mock(UserRepository.class);
    codeService = new OneTimeCodeService();
    analyticsEventService = mock(AnalyticsEventService.class);
    response = new MockHttpServletResponse();
  }

  private OAuth2SuccessHandler handler(String allowedEmails, String migrateEmail) {
    return new OAuth2SuccessHandler(
        userRepository,
        codeService,
        analyticsEventService,
        FRONTEND,
        allowedEmails,
        migrateEmail);
  }

  private static UsernamePasswordAuthenticationToken googleAuth(Map<String, Object> attributes) {
    OAuth2User principal =
        new DefaultOAuth2User(List.of(new SimpleGrantedAuthority("ROLE_USER")), attributes, "sub");
    return new UsernamePasswordAuthenticationToken(principal, "credentials");
  }

  @Test
  void unverifiedEmailIsRejectedWith403() throws Exception {
    Map<String, Object> attributes = new LinkedHashMap<>();
    attributes.put("sub", "g-1");
    attributes.put("email", "user@example.com");
    attributes.put("email_verified", false);

    handler("user@example.com", null)
        .onAuthenticationSuccess(new MockHttpServletRequest(), response, googleAuth(attributes));

    assertEquals(403, response.getStatus());
    assertTrue(response.getContentAsString().contains("not verified"));
    verifyNoInteractions(userRepository);
  }

  @Test
  void missingEmailIsRejectedWith403() throws Exception {
    Map<String, Object> attributes = Map.of("sub", "g-1", "email_verified", true);

    handler("user@example.com", null)
        .onAuthenticationSuccess(new MockHttpServletRequest(), response, googleAuth(attributes));

    assertEquals(403, response.getStatus());
    verifyNoInteractions(userRepository);
  }

  @Test
  void emailOutsideAllowedEmailsIsRejectedWith403() throws Exception {
    Map<String, Object> attributes =
        Map.of(
            "sub", "g-1",
            "email", "stranger@example.com",
            "email_verified", Boolean.TRUE);

    handler("owner@example.com", null)
        .onAuthenticationSuccess(new MockHttpServletRequest(), response, googleAuth(attributes));

    assertEquals(403, response.getStatus());
    assertTrue(response.getContentAsString().contains("not allowed"));
    verifyNoInteractions(userRepository);
    verifyNoInteractions(analyticsEventService);
  }

  @Test
  void verifiedAllowlistedUserIsRedirectedWithConsumableCode() throws Exception {
    when(userRepository.findByGoogleId("g-1")).thenReturn(Optional.empty());
    when(userRepository.findByEmail("user@example.com")).thenReturn(Optional.empty());
    when(userRepository.save(any(UserDocument.class)))
        .thenAnswer(
            invocation -> {
              UserDocument created = invocation.getArgument(0);
              created.setId("new-id");
              return created;
            });

    Map<String, Object> attributes =
        Map.of(
            "sub", "g-1",
            "email", "user@example.com",
            "email_verified", Boolean.TRUE,
            "given_name", "Ada",
            "family_name", "Lovelace",
            "picture", "https://example.com/ada.png");

    handler("user@example.com", null)
        .onAuthenticationSuccess(new MockHttpServletRequest(), response, googleAuth(attributes));

    assertEquals(302, response.getStatus());

    ArgumentCaptor<UserDocument> captor = ArgumentCaptor.forClass(UserDocument.class);
    verify(userRepository).save(captor.capture());
    UserDocument saved = captor.getValue();
    assertEquals("g-1", saved.getGoogleId());
    assertEquals("user@example.com", saved.getEmail());
    assertEquals("Ada", saved.getFirstName());
    assertEquals("Lovelace", saved.getLastName());
    assertEquals("https://example.com/ada.png", saved.getAvatarUrl());
    assertNotNull(saved.getSettings());

    String redirect = response.getRedirectedUrl();
    assertNotNull(redirect);
    assertTrue(redirect.startsWith(FRONTEND + "auth/callback?code="));
    String code = redirect.substring(redirect.lastIndexOf('=') + 1);
    assertEquals("new-id", codeService.consume(code).orElseThrow());
    assertTrue(codeService.consume(code).isEmpty());
    verify(analyticsEventService).trackLogin("new-id");
  }

  @Test
  void dummyDevUserIsMigratedInPlacePreservingId() throws Exception {
    UserDocument dummy =
        UserDocument.builder()
            .id("dummy-id")
            .googleId(AuthConstants.DUMMY_GOOGLE_ID)
            .email(AuthConstants.DUMMY_USER_EMAIL)
            .firstName("Dev")
            .lastName("User")
            .build();
    when(userRepository.findByGoogleId("google-real-1")).thenReturn(Optional.empty());
    when(userRepository.findByEmail(AuthConstants.DUMMY_USER_EMAIL)).thenReturn(Optional.empty());
    when(userRepository.findByGoogleId(AuthConstants.DUMMY_GOOGLE_ID))
        .thenReturn(Optional.of(dummy));
    when(userRepository.save(any(UserDocument.class)))
        .thenAnswer(invocation -> invocation.getArgument(0));

    Map<String, Object> attributes =
        Map.of(
            "sub", "google-real-1",
            "email", AuthConstants.DUMMY_USER_EMAIL,
            "email_verified", Boolean.TRUE,
            "given_name", "Jay",
            "family_name", "R");

    handler("", "DEV@Networth.LOCAL")
        .onAuthenticationSuccess(new MockHttpServletRequest(), response, googleAuth(attributes));

    assertEquals(302, response.getStatus());

    ArgumentCaptor<UserDocument> captor = ArgumentCaptor.forClass(UserDocument.class);
    verify(userRepository).save(captor.capture());
    UserDocument saved = captor.getValue();
    assertEquals("dummy-id", saved.getId());
    assertEquals("google-real-1", saved.getGoogleId());
    assertEquals(AuthConstants.DUMMY_USER_EMAIL, saved.getEmail());
    assertEquals("Jay", saved.getFirstName());
    assertEquals("R", saved.getLastName());
    assertNotNull(saved.getSettings());
  }
}
