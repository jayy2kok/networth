package com.networth.security;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.springframework.stereotype.Service;

/**
 * Issues and consumes single-use login codes that bridge the OAuth2 redirect
 * on the backend to the token exchange call from the frontend.
 */
@Service
public class OneTimeCodeService {

    private static final Duration DEFAULT_TTL = Duration.ofSeconds(60);
    private static final int CODE_BYTES = 32;

    private final ConcurrentMap<String, CodeEntry> codes = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final Duration ttl;

    public OneTimeCodeService() {
        this(DEFAULT_TTL);
    }

    OneTimeCodeService(Duration ttl) {
        this.ttl = ttl;
    }

    /** Creates a new single-use code bound to the given user id. */
    public String issue(String userId) {
        Instant now = Instant.now();
        codes.entrySet().removeIf(entry -> !now.isBefore(entry.getValue().expiresAt()));

        byte[] bytes = new byte[CODE_BYTES];
        random.nextBytes(bytes);
        String code = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        codes.put(code, new CodeEntry(userId, now.plus(ttl)));
        return code;
    }

    /** Consumes a code, returning its user id exactly once while it is still valid. */
    public Optional<String> consume(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        CodeEntry entry = codes.remove(code);
        if (entry == null || !Instant.now().isBefore(entry.expiresAt())) {
            return Optional.empty();
        }
        return Optional.of(entry.userId());
    }

    private record CodeEntry(String userId, Instant expiresAt) {
    }
}
