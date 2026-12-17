package com.networth.exception;

import com.networth.controller.PublicCalculatorController;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Maps public-calculators failures to RFC 9457 {@code application/problem+json} responses with
 * stable machine-readable {@code code}s (PUB-8): BAD_REQUEST, UNKNOWN_CALCULATOR,
 * INVALID_ARGUMENTS, CALCULATION_UNAVAILABLE, RATE_LIMITED, and UNSUPPORTED_MEDIA_TYPE for 415.
 * (405 METHOD_NOT_ALLOWED lives in {@link GlobalExceptionHandler}: it is raised during handler
 * mapping with no controller selected, so a {@code assignableTypes}-scoped advice cannot catch
 * it, and the unscoped handler path-guards the calculator routes.)
 *
 * <p>Scoped to {@link PublicCalculatorController} and ordered first so these specific handlers win
 * over {@link GlobalExceptionHandler#handleGeneral} for calculator endpoints, while every other
 * controller keeps its existing {@code {error}} shape.
 */
@RestControllerAdvice(assignableTypes = PublicCalculatorController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
public class PublicCalculatorExceptionHandler {

  /** RFC 9457 problem body serialized for the public calculators API (PUB-8). */
  record ProblemBody(
      String type,
      String title,
      int status,
      String detail,
      String code,
      String instance,
      List<FieldError> errors) {}

  /** Handles unknown calculator ids with HTTP 404 and code UNKNOWN_CALCULATOR. */
  @ExceptionHandler(UnknownCalculatorException.class)
  public ResponseEntity<ProblemBody> handleUnknown(
      UnknownCalculatorException ex, HttpServletRequest request) {
    return problem(
        HttpStatus.NOT_FOUND,
        "Calculator not found",
        ex.getMessage(),
        "UNKNOWN_CALCULATOR",
        request,
        null);
  }

  /** Handles failed input validation with HTTP 422 and per-field errors. */
  @ExceptionHandler(InvalidArgumentsException.class)
  public ResponseEntity<ProblemBody> handleInvalidArguments(
      InvalidArgumentsException ex, HttpServletRequest request) {
    return problem(
        HttpStatus.UNPROCESSABLE_ENTITY,
        "Invalid arguments",
        ex.getMessage(),
        "INVALID_ARGUMENTS",
        request,
        ex.getErrors());
  }

  /** Handles malformed JSON request bodies with HTTP 400 and code BAD_REQUEST. */
  @ExceptionHandler(HttpMessageNotReadableException.class)
  public ResponseEntity<ProblemBody> handleUnreadable(
      HttpMessageNotReadableException ex, HttpServletRequest request) {
    return problem(
        HttpStatus.BAD_REQUEST,
        "Malformed request body",
        "Request body is not valid JSON or does not match the expected shape.",
        "BAD_REQUEST",
        request,
        null);
  }

  /** Handles a missing or null {@code inputs} field with HTTP 400 and code BAD_REQUEST. */
  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<ProblemBody> handleValidationFailure(
      MethodArgumentNotValidException ex, HttpServletRequest request) {
    return problem(
        HttpStatus.BAD_REQUEST,
        "Bad request",
        "Request body is missing the required inputs field.",
        "BAD_REQUEST",
        request,
        null);
  }

  /** Handles an unsupported request media type with HTTP 415 and code UNSUPPORTED_MEDIA_TYPE. */
  @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
  public ResponseEntity<ProblemBody> handleMediaTypeNotSupported(
      HttpMediaTypeNotSupportedException ex, HttpServletRequest request) {
    return problem(
        HttpStatus.UNSUPPORTED_MEDIA_TYPE,
        "Unsupported media type",
        "Request Content-Type must be application/json.",
        "UNSUPPORTED_MEDIA_TYPE",
        request,
        null);
  }

  /** Handles internal compute failures with HTTP 503 and code CALCULATION_UNAVAILABLE. */
  @ExceptionHandler(CalculatorUnavailableException.class)
  public ResponseEntity<ProblemBody> handleUnavailable(
      CalculatorUnavailableException ex, HttpServletRequest request) {
    return problem(
        HttpStatus.SERVICE_UNAVAILABLE,
        "Calculation unavailable",
        ex.getMessage(),
        "CALCULATION_UNAVAILABLE",
        request,
        null);
  }

  /**
   * Handles per-IP rate-limit rejections with HTTP 429, code RATE_LIMITED and a {@code Retry-After}
   * header in whole seconds.
   */
  @ExceptionHandler(PublicRateLimitException.class)
  public ResponseEntity<ProblemBody> handleRateLimited(
      PublicRateLimitException ex, HttpServletRequest request) {
    return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
        .header(HttpHeaders.RETRY_AFTER, Long.toString(ex.getRetryAfterSeconds()))
        .contentType(MediaType.APPLICATION_PROBLEM_JSON)
        .body(
            new ProblemBody(
                "about:blank",
                "Rate limit exceeded",
                HttpStatus.TOO_MANY_REQUESTS.value(),
                "Too many requests. Please try again shortly.",
                "RATE_LIMITED",
                request.getRequestURI(),
                null));
  }

  private ResponseEntity<ProblemBody> problem(
      HttpStatus status,
      String title,
      String detail,
      String code,
      HttpServletRequest request,
      List<FieldError> errors) {
    ProblemBody body =
        new ProblemBody(
            "about:blank",
            title,
            status.value(),
            detail,
            code,
            request.getRequestURI(),
            errors);
    return ResponseEntity.status(status).contentType(MediaType.APPLICATION_PROBLEM_JSON).body(body);
  }
}