package com.networth.security;

import com.networth.exception.DemoModeException;
import jakarta.servlet.http.HttpServletRequest;

/** Rejects restricted actions invoked by the public demo account. */
public final class DemoActionGuard {

  private DemoActionGuard() {}

  /**
   * Throws a {@link DemoModeException} when the request belongs to the public demo account.
   *
   * @param request the current HTTP request
   * @param message the client-facing error message
   */
  public static void rejectIfDemo(HttpServletRequest request, String message) {
    if (Boolean.TRUE.equals(request.getAttribute(AuthConstants.IS_DEMO_USER_ATTR))) {
      throw new DemoModeException(message);
    }
  }
}
