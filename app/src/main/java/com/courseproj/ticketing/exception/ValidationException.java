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
}
