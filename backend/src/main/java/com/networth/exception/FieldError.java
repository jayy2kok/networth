package com.networth.exception;

/**
 * One field validation problem for the RFC 9457 {@code errors} array (PUB-8).
 *
 * @param field the offending input field name
 * @param message a human-readable explanation of the problem with that field
 */
public record FieldError(String field, String message) {}