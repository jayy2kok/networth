package com.networth.security;

/** Shared request attributes and synthetic-identity constants used by the authentication layer. */
public final class AuthConstants {

  /** Request attribute holding the authenticated user's MongoDB id. */
  public static final String CURRENT_USER_ID_ATTR = "currentUserId";

  /** Request attribute indicating the authenticated user is the public demo account. */
  public static final String IS_DEMO_USER_ATTR = "isDemoUser";

  /** Google id of the synthetic user used by the local {@code dev} profile. */
  public static final String DUMMY_GOOGLE_ID = "dummy-local-dev";

  /** Email of the synthetic user used by the local {@code dev} profile. */
  public static final String DUMMY_USER_EMAIL = "dev@networth.local";

  /** Google id of the public demo user reset on every deployment. */
  public static final String DEMO_GOOGLE_ID = "demo-account";

  /** Email of the public demo user reset on every deployment. */
  public static final String DEMO_USER_EMAIL = "demo@networth.local";

  private AuthConstants() {}
}
