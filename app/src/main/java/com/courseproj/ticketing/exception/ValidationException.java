package com.courseproj.ticketing.exception;

/**
 * Thrown when input parameters violate domain invariants, ranges, or required constraints.
 */
public class ValidationException extends TicketingException {
  /**
   * Creates an input validation exception.
   *
   * @param message specific field and constraint violation message
   */
  public ValidationException(String message) {
    super(message);
  }

  /**
   * Creates an input validation exception preserving the underlying parsing or format cause.
   *
   * @param message specific field and constraint violation message
   * @param cause underlying exception
   */
  public ValidationException(String message, Throwable cause) {
    super(message, cause);
  }
}
