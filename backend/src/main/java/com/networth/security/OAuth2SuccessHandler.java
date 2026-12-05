package com.networth.security;

import com.networth.model.document.UserDocument;
import com.networth.model.document.UserSettingsDocument;
import com.networth.repository.UserRepository;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

/**
 * Completes the Google OAuth2 login: validates the Google identity, finds or
 * provisions the local user, then redirects the browser to the frontend with a
 * single-use code that the frontend exchanges for a JWT.
 */
@Component
public class OAuth2SuccessHandler implements AuthenticationSuccessHandler {

    private static final String ERROR_UNVERIFIED = "Google account email is not verified";
    private static final String ERROR_NOT_ALLOWED = "Google account is not allowed to sign in";
    private static final String CALLBACK_PATH = "/auth/callback";

    private final UserRepository userRepository;
    private final OneTimeCodeService oneTimeCodeService;
    private final String frontendUrl;
    private final Set<String> allowedEmails;
    private final String migrateDummyUserEmail;

    public OAuth2SuccessHandler(
            UserRepository userRepository,
            OneTimeCodeService oneTimeCodeService,
            @Value("${app.auth.frontend-url}") String frontendUrl,
            @Value("${app.auth.allowed-emails:}") String allowedEmails,
            @Value("${app.auth.migrate-dummy-user-email:}") String migrateDummyUserEmail) {
        this.userRepository = userRepository;
        this.oneTimeCodeService = oneTimeCodeService;
        this.frontendUrl = stripTrailingSlash(frontendUrl);
        this.allowedEmails = parseEmails(allowedEmails);
        this.migrateDummyUserEmail = migrateDummyUserEmail == null ? "" : migrateDummyUserEmail.trim();
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request,
                                        HttpServletResponse response,
                                        Authentication authentication)
            throws IOException, ServletException {
        Map<String, Object> attributes = attributes(authentication);
        String googleId = stringAttribute(attributes, "sub");
        String email = stringAttribute(attributes, "email");

        if (googleId == null || email == null) {
            reject(response, ERROR_UNVERIFIED);
            return;
        }
        if (!Boolean.parseBoolean(String.valueOf(attributes.get("email_verified")))) {
            reject(response, ERROR_UNVERIFIED);
            return;
        }
        if (!allowedEmails.isEmpty() && !allowedEmails.contains(email.toLowerCase(Locale.ROOT))) {
            reject(response, ERROR_NOT_ALLOWED);
            return;
        }

        UserDocument user = findOrCreateUser(googleId, email, attributes);
        String code = oneTimeCodeService.issue(user.getId());
        response.sendRedirect(frontendUrl + CALLBACK_PATH + "?code=" + code);
    }

    private UserDocument findOrCreateUser(String googleId, String email,
                                          Map<String, Object> attributes) {
        Optional<UserDocument> existing = userRepository.findByGoogleId(googleId);
        if (existing.isEmpty()) {
            existing = userRepository.findByEmail(email);
        }
        if (existing.isEmpty() && !migrateDummyUserEmail.isBlank()
                && migrateDummyUserEmail.equalsIgnoreCase(email)) {
            existing = userRepository.findByGoogleId(AuthConstants.DUMMY_GOOGLE_ID);
        }
        if (existing.isPresent()) {
            return userRepository.save(applyGoogleProfile(existing.get(), googleId, email, attributes));
        }

        UserDocument created = UserDocument.builder()
                .googleId(googleId)
                .email(email)
                .firstName(stringAttribute(attributes, "given_name"))
                .lastName(stringAttribute(attributes, "family_name"))
                .avatarUrl(stringAttribute(attributes, "picture"))
                .settings(defaultSettings())
                .build();
        return userRepository.save(created);
    }

    private UserDocument applyGoogleProfile(UserDocument user, String googleId, String email,
                                            Map<String, Object> attributes) {
        user.setGoogleId(googleId);
        user.setEmail(email);
        setIfPresent(attributes, "given_name", user::setFirstName);
        setIfPresent(attributes, "family_name", user::setLastName);
        setIfPresent(attributes, "picture", user::setAvatarUrl);
        if (user.getSettings() == null) {
            user.setSettings(defaultSettings());
        }
        return user;
    }

    private void setIfPresent(Map<String, Object> attributes, String key, Consumer<String> setter) {
        String value = stringAttribute(attributes, key);
        if (value != null) {
            setter.accept(value);
        }
    }

    private static Map<String, Object> attributes(Authentication authentication) {
        if (authentication.getPrincipal() instanceof OAuth2User oauth2User) {
            return oauth2User.getAttributes();
        }
        return Map.of();
    }

    private static String stringAttribute(Map<String, Object> attributes, String key) {
        Object value = attributes.get(key);
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : text;
    }

    private static Set<String> parseEmails(String raw) {
        if (raw == null || raw.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(email -> !email.isEmpty())
                .map(email -> email.toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
    }

    private static UserSettingsDocument defaultSettings() {
        return UserSettingsDocument.builder()
                .currencyCode("INR")
                .retirementAge(60)
                .expectedReturnRate(12.0)
                .inflationRate(6.0)
                .build();
    }

    private static String stripTrailingSlash(String url) {
        if (url == null || url.isBlank()) {
            return "";
        }
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private static void reject(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write("{\"error\":\"" + message + "\"}");
    }
}
