package com.networth.security;

/**
 * Shared request attributes and synthetic-identity constants used by the
 * authentication layer.
 */
public final class AuthConstants {

    /** Request attribute holding the authenticated user's MongoDB id. */
    public static final String CURRENT_USER_ID_ATTR = "currentUserId";

    /** Google id of the synthetic user used by the local {@code dev} profile. */
    public static final String DUMMY_GOOGLE_ID = "dummy-local-dev";

    /** Email of the synthetic user used by the local {@code dev} profile. */
    public static final String DUMMY_USER_EMAIL = "dev@networth.local";

    private AuthConstants() {
    }
}
