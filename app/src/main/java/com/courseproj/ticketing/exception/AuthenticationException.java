package com.courseproj.ticketing.exception;

/**
 * Thrown when user login credentials fail, session is missing, or real-name verification fails.
 */
public class AuthenticationException extends TicketingException {
  /**
   * Creates an authentication failure exception.
   *
   * @param message detailed authentication failure reason
   */
  public AuthenticationException(String message) {
    super(message);
  }
}
