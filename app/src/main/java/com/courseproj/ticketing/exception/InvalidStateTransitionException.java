package com.courseproj.ticketing.exception;

/**
 * Thrown when an entity lifecycle transition is illegal or reverse-directed (REQ-006 / REQ-021).
 */
public class InvalidStateTransitionException extends TicketingException {
  /**
   * Creates an illegal state transition exception.
   *
   * @param message description of current state and rejected target state
   */
  public InvalidStateTransitionException(String message) {
    super(message);
  }
}
