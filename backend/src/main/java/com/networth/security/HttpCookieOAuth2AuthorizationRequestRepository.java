package com.networth.security;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.security.oauth2.client.web.AuthorizationRequestRepository;
import org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Stores the OAuth2 authorization request in a signed HTTP cookie instead of the
 * HTTP session. This keeps the login flow working under a stateless session
 * policy and across the Vercel frontend / backend origin split.
 */
@Component
public class HttpCookieOAuth2AuthorizationRequestRepository
        implements AuthorizationRequestRepository<OAuth2AuthorizationRequest> {

    static final String COOKIE_NAME = "oauth2_auth_request";
    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final Duration COOKIE_MAX_AGE = Duration.ofMinutes(3);
    private static final String COOKIE_PATH = "/";
    private static final String SAME_SITE = "Lax";

    private final ObjectMapper objectMapper;
    private final SecretKeySpec signingKey;
    private final Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
    private final Base64.Decoder decoder = Base64.getUrlDecoder();

    public HttpCookieOAuth2AuthorizationRequestRepository(
            ObjectMapper objectMapper,
            @Value("${app.jwt.secret}") String cookieSecret) {
        this.objectMapper = objectMapper;
        this.signingKey = new SecretKeySpec(cookieSecret.getBytes(StandardCharsets.UTF_8),
                HMAC_ALGORITHM);
    }

    @Override
    public OAuth2AuthorizationRequest loadAuthorizationRequest(HttpServletRequest request) {
        Cookie cookie = findCookie(request);
        if (cookie == null) {
            return null;
        }
        return deserialize(cookie.getValue());
    }

    @Override
    public void saveAuthorizationRequest(OAuth2AuthorizationRequest authorizationRequest,
                                         HttpServletRequest request,
                                         HttpServletResponse response) {
        if (authorizationRequest == null) {
            clearCookie(request, response);
            return;
        }
        ResponseCookie cookie = cookieBuilder(serialize(authorizationRequest), request)
                .maxAge(COOKIE_MAX_AGE)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    @Override
    public OAuth2AuthorizationRequest removeAuthorizationRequest(HttpServletRequest request,
                                                                  HttpServletResponse response) {
        OAuth2AuthorizationRequest authorizationRequest = loadAuthorizationRequest(request);
        clearCookie(request, response);
        return authorizationRequest;
    }

    private String serialize(OAuth2AuthorizationRequest authorizationRequest) {
        StoredAuthorizationRequest stored = new StoredAuthorizationRequest(
                authorizationRequest.getAuthorizationUri(),
                authorizationRequest.getClientId(),
                authorizationRequest.getRedirectUri(),
                authorizationRequest.getState(),
                authorizationRequest.getScopes(),
                authorizationRequest.getAdditionalParameters(),
                authorizationRequest.getAuthorizationRequestUri(),
                authorizationRequest.getAttributes());
        String payload = encoder.encodeToString(objectMapper.writeValueAsBytes(stored));
        return payload + "." + encoder.encodeToString(sign(payload));
    }

    private OAuth2AuthorizationRequest deserialize(String value) {
        int separator = value.lastIndexOf('.');
        if (separator < 0) {
            return null;
        }
        String payload = value.substring(0, separator);
        byte[] signature;
        try {
            signature = decoder.decode(value.substring(separator + 1));
        } catch (IllegalArgumentException exception) {
            return null;
        }
        if (!MessageDigest.isEqual(sign(payload), signature)) {
            return null;
        }
        try {
            StoredAuthorizationRequest stored = objectMapper.readValue(
                    decoder.decode(payload), StoredAuthorizationRequest.class);
            return OAuth2AuthorizationRequest.authorizationCode()
                    .authorizationUri(stored.authorizationUri())
                    .clientId(stored.clientId())
                    .redirectUri(stored.redirectUri())
                    .state(stored.state())
                    .scopes(stored.scopes())
                    .additionalParameters(stored.additionalParameters())
                    .authorizationRequestUri(stored.authorizationRequestUri())
                    .attributes(stored.attributes())
                    .build();
        } catch (JacksonException | IllegalArgumentException exception) {
            return null;
        }
    }

    private byte[] sign(String payload) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(signingKey);
            return mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Unable to sign OAuth2 authorization cookie", exception);
        }
    }

    private Cookie findCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (COOKIE_NAME.equals(cookie.getName())) {
                return cookie;
            }
        }
        return null;
    }

    private void clearCookie(HttpServletRequest request, HttpServletResponse response) {
        ResponseCookie cookie = cookieBuilder("", request).maxAge(0).build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private ResponseCookie.ResponseCookieBuilder cookieBuilder(String value,
                                                               HttpServletRequest request) {
        return ResponseCookie.from(COOKIE_NAME, value)
                .httpOnly(true)
                .secure(request.isSecure())
                .sameSite(SAME_SITE)
                .path(COOKIE_PATH);
    }

    private record StoredAuthorizationRequest(
            String authorizationUri,
            String clientId,
            String redirectUri,
            String state,
            Set<String> scopes,
            Map<String, Object> additionalParameters,
            String authorizationRequestUri,
            Map<String, Object> attributes) {
    }
}
