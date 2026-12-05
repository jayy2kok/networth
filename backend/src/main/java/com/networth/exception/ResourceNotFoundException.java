package com.networth.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Signals that a requested resource does not exist. */
@ResponseStatus(HttpStatus.NOT_FOUND)
public class ResourceNotFoundException extends RuntimeException {
  /** Creates the exception with a human-readable message. */
  public ResourceNotFoundException(String message) {
    super(message);
  }
}
