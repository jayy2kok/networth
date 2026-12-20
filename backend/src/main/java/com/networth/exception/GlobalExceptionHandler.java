package com.networth.exception;

import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** Maps application exceptions to JSON error responses. */
@RestControllerAdvice
public class GlobalExceptionHandler {

  /** Handles missing-resource exceptions with HTTP 404. */
  @ExceptionHandler(ResourceNotFoundException.class)
  public ResponseEntity<Map<String, String>> handleNotFound(ResourceNotFoundException ex) {
    return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", ex.getMessage()));
  }

  /** Handles restricted demo-account actions with HTTP 403. */
  @ExceptionHandler(DemoModeException.class)
  public ResponseEntity<Map<String, String>> handleDemoMode(DemoModeException ex) {
    return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", ex.getMessage()));
  }

  /** Handles bean validation failures with HTTP 400. */
  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ResponseEntity<Map<String, String>> handleValidation(MethodArgumentNotValidException ex) {
    String message =
        ex.getBindingResult().getFieldErrors().stream()
            .map(FieldError::getDefaultMessage)
            .collect(Collectors.joining("; "));
    return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", message));
  }

  /** Handles missing static resources (e.g. disabled Swagger UI) with HTTP 404. */
  @ExceptionHandler(NoResourceFoundException.class)
  public ResponseEntity<Map<String, String>> handleNoResource(NoResourceFoundException ex) {
    return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Not found"));
  }

  /**
   * Handles unsupported HTTP methods. {@code HttpRequestMethodNotSupportedException} is raised
   * during handler mapping, before any controller is selected, so the scoped
   * {@link PublicCalculatorExceptionHandler} cannot see it — this unscoped handler answers with
   * RFC 9457 {@code METHOD_NOT_ALLOWED} problem+json for the public calculator paths and a plain
   * 405 + {@code Allow} response for every other path (instead of falling into the 500 catch-all).
   */
  @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
  public ResponseEntity<?> handleMethodNotAllowed(
      HttpRequestMethodNotSupportedException ex, HttpServletRequest request) {
    if (isPublicCalculatorPath(request)) {
      Map<String, Object> body = new LinkedHashMap<>();
      body.put("type", "about:blank");
      body.put("title", "Method not allowed");
      body.put("status", HttpStatus.METHOD_NOT_ALLOWED.value());
      body.put("detail", "This HTTP method is not supported for this calculator endpoint.");
      body.put("code", "METHOD_NOT_ALLOWED");
      body.put("instance", request.getRequestURI());
      body.put("errors", null);
      return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
          .contentType(MediaType.APPLICATION_PROBLEM_JSON)
          .body(body);
    }
    ResponseEntity.BodyBuilder builder = ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED);
    String[] supported = ex.getSupportedMethods();
    if (supported != null && supported.length > 0) {
      builder.header(HttpHeaders.ALLOW, String.join(", ", supported));
    }
    return builder.build();
  }

  /** True when the request targets the public calculators API (PUB-7, base + versioned aliases). */
  private boolean isPublicCalculatorPath(HttpServletRequest request) {
    String contextPath = request.getContextPath();
    String path = request.getRequestURI().substring(contextPath.length());
    return List.of("/api/v1/calculators", "/api/calculators").stream()
        .anyMatch(base -> path.equals(base) || path.startsWith(base + "/"));
  }

  /**
   * Handles missing multipart parts (e.g. an absent {@code file} or {@code password} on CAS import)
   * with HTTP 400.
   */
  @ExceptionHandler(MissingServletRequestPartException.class)
  public ResponseEntity<Map<String, String>> handleMissingPart(
      MissingServletRequestPartException ex) {
    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
        .body(Map.of("error", "Missing required part: " + ex.getRequestPartName()));
  }

  /** Handles missing request parameters (e.g. an absent required query parameter) with HTTP 400. */
  @ExceptionHandler(MissingServletRequestParameterException.class)
  public ResponseEntity<Map<String, String>> handleMissingParameter(
      MissingServletRequestParameterException ex) {
    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
        .body(Map.of("error", "Missing required parameter: " + ex.getParameterName()));
  }

  /**
   * Handles unreadable request bodies (malformed JSON, wrong types, unparseable dates such as a
   * non-ISO {@code targetDate}) with HTTP 400 instead of falling into the 500 catch-all. The
   * message is deliberately generic — {@link HttpMessageNotReadableException#getMessage()} leaks
   * internal Jackson/Java class names that must not reach clients.
   */
  @ExceptionHandler(HttpMessageNotReadableException.class)
  public ResponseEntity<Map<String, String>> handleUnreadable(HttpMessageNotReadableException ex) {
    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
        .body(Map.of("error", "Malformed request body"));
  }

  /** Handles unexpected exceptions with HTTP 500. */
  @ExceptionHandler(Exception.class)
  public ResponseEntity<Map<String, String>> handleGeneral(Exception ex) {
    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
        .body(Map.of("error", "Internal server error: " + ex.getMessage()));
  }
}
