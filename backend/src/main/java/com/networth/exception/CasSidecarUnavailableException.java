package com.networth.exception;

/**
 * Signals that the CAS parser sidecar is unreachable or failing (connectivity outage, timeouts, or
 * sidecar HTTP {@code 5xx}). Unlike a {@code CasParseException} — a malformed upload or wrong
 * password that the sidecar accepted and answered {@code 4xx} — this is a service outage: the
 * controller maps it to HTTP {@code 503}, never retries with an uppercase PAN, and does not burn
 * the user's failed-attempt burst budget.
 */
public class CasSidecarUnavailableException extends RuntimeException {

  /** Client-facing message returned with the HTTP 503 response. */
  public static final String DEFAULT_MESSAGE =
      "CAS parser service is temporarily unavailable. Please try again shortly.";

  /**
   * Creates the exception with the standard service-unavailable message.
   *
   * @param cause the underlying sidecar failure (connection, timeout, or HTTP 5xx)
   */
  public CasSidecarUnavailableException(Throwable cause) {
    super(DEFAULT_MESSAGE, cause);
  }
}