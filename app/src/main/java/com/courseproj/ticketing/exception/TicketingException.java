package com.courseproj.ticketing.exception;

/**
 * Base runtime exception for all domain and business rule errors in the ticketing system.
 */
public class TicketingException extends RuntimeException {
  /**
   * Constructs a ticketing exception with an explicit error message.
   *
   * @param message human-readable description of the failure
   */
  public TicketingException(String message) {
    super(message);
  }

  /**
   * Constructs a ticketing exception wrapping an underlying cause.
   *
   * @param message human-readable description of the failure
   * @param cause underlying root cause
   */
  public TicketingException(String message, Throwable cause) {
    super(message, cause);
  }
}
