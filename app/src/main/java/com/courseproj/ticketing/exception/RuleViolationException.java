package com.courseproj.ticketing.exception;

/**
 * Thrown when an operation violates business policies such as refund window or duplicate booking.
 */
public class RuleViolationException extends TicketingException {
  /**
   * Creates a business rule violation exception.
   *
   * @param message description of the violated domain policy
   */
  public RuleViolationException(String message) {
    super(message);
  }
}
